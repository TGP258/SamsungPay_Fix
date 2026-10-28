param(
    [string]$JdkHome,
    [string]$XposedApi
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$build = Join-Path $root "build"
$dist = Join-Path $root "dist"
$signing = Join-Path $root ".signing"

if (-not (Test-Path -LiteralPath $build)) {
    New-Item -ItemType Directory -Path $build | Out-Null
}
$resolvedRoot = [System.IO.Path]::GetFullPath($root)
$resolvedBuild = [System.IO.Path]::GetFullPath($build)
if (-not $resolvedBuild.StartsWith($resolvedRoot, [System.StringComparison]::OrdinalIgnoreCase)) {
    throw "Refusing to clean a build directory outside the module workspace: $resolvedBuild"
}
Get-ChildItem -LiteralPath $build -Force | Remove-Item -Recurse -Force
if (-not (Test-Path -LiteralPath $dist)) {
    New-Item -ItemType Directory -Path $dist | Out-Null
}

$sdk = $env:ANDROID_SDK_ROOT
if (-not $sdk) { $sdk = $env:ANDROID_HOME }
if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA "Android\Sdk" }
if (-not (Test-Path -LiteralPath $sdk)) {
    throw "Android SDK not found. Set ANDROID_SDK_ROOT or ANDROID_HOME."
}

$buildTools = Get-ChildItem -LiteralPath (Join-Path $sdk "build-tools") -Directory |
        Sort-Object { [version]$_.Name } -Descending |
        Select-Object -First 1
if (-not $buildTools) {
    throw "Android build-tools not found under $sdk"
}

$androidJar = Get-ChildItem -LiteralPath (Join-Path $sdk "platforms") -Directory |
        Sort-Object { [int]($_.Name.Replace("android-", "")) } -Descending |
        ForEach-Object { Join-Path $_.FullName "android.jar" } |
        Where-Object { Test-Path -LiteralPath $_ } |
        Select-Object -First 1
if (-not $androidJar) {
    throw "android.jar not found under $sdk\platforms"
}

if (-not $XposedApi) {
    $XposedApi = Get-ChildItem -LiteralPath (Join-Path $env:USERPROFILE ".gradle\caches\modules-2\files-2.1\de.robv.android.xposed\api") -Recurse -File -Filter "api-*.jar" -ErrorAction SilentlyContinue |
            Sort-Object LastWriteTime -Descending |
            Select-Object -First 1 -ExpandProperty FullName
}
if (-not $XposedApi -or -not (Test-Path -LiteralPath $XposedApi)) {
    throw "Xposed API jar not found. Pass -XposedApi <path-to-api-82.jar>."
}

$classes = Join-Path $build "classes"
$dex = Join-Path $build "dex"
$generated = Join-Path $build "generated"
New-Item -ItemType Directory -Path $classes, $dex, $generated | Out-Null

$sources = Get-ChildItem -LiteralPath (Join-Path $root "src") -Recurse -File -Filter "*.java" |
        Select-Object -ExpandProperty FullName
if (-not $sources) {
    throw "No Java sources found."
}

& javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options `
    -classpath "$androidJar;$XposedApi" `
    -d $classes $sources
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

$classFiles = Get-ChildItem -LiteralPath $classes -Recurse -File -Filter "*.class" |
        Select-Object -ExpandProperty FullName
& (Join-Path $buildTools.FullName "d8.bat") --lib $androidJar --min-api 31 --output $dex $classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

$compiledResources = Join-Path $build "compiled-resources.zip"
& (Join-Path $buildTools.FullName "aapt2.exe") compile --dir (Join-Path $root "res") -o $compiledResources
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

$unsigned = Join-Path $build "unsigned.apk"
& (Join-Path $buildTools.FullName "aapt2.exe") link `
    -o $unsigned `
    -I $androidJar `
    --manifest (Join-Path $root "AndroidManifest.xml") `
    -A (Join-Path $root "assets") `
    --java $generated `
    --min-sdk-version 31 `
    --target-sdk-version 36 `
    $compiledResources
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

& jar uf $unsigned -C $dex classes.dex
if ($LASTEXITCODE -ne 0) { throw "adding classes.dex failed" }

$aligned = Join-Path $build "aligned.apk"
& (Join-Path $buildTools.FullName "zipalign.exe") -f -p 4 $unsigned $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

if (-not (Test-Path -LiteralPath $signing)) {
    New-Item -ItemType Directory -Path $signing | Out-Null
}
$keystore = Join-Path $signing "debug.keystore"
$alias = "spayregionfix"
if (-not (Test-Path -LiteralPath $keystore)) {
    & keytool -genkeypair -keystore $keystore -storepass android -alias $alias `
        -keypass android -keyalg RSA -keysize 2048 -validity 10000 `
        -dname "CN=SpayRegionFix, OU=Local, O=Local, L=Local, ST=Local, C=CN"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

$output = Join-Path $dist "SpayRegionFix-1.2.0.apk"
& (Join-Path $buildTools.FullName "apksigner.bat") sign `
    --ks $keystore --ks-key-alias $alias `
    --ks-pass pass:android --key-pass pass:android `
    --out $output $aligned
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

& (Join-Path $buildTools.FullName "apksigner.bat") verify --verbose $output
if ($LASTEXITCODE -ne 0) { throw "APK signature verification failed" }

Write-Host "Built: $output"
Write-Host "Android SDK: $sdk"
Write-Host "Build tools: $($buildTools.Name)"
Write-Host "Xposed API: $XposedApi"
Write-Host "Signing key: $keystore"
