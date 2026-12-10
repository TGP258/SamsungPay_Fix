# SamsungPayFix

SamsungPayFix 是一个 LSPosed 模块，用于将外版 `SM-S911B`（埃及销售代码 `EGY`）伪装为国行 `SM-S9110`，使 Samsung Wallet 完成中国区初始化，并在客户端层面尽可能满足交通卡链路的设备准入条件。

模块分两层：

1. **地区层（始终生效，无开关）**：把 `EG/EGY` 与中国区不一致的服务区域判断修正为 `CN`，解除钱包初始化阻塞。这一层已在实体机验证。
2. **设备身份层（默认关闭，逐个开关）**：把设备型号伪装成 `SM-S9110`、改写 RTSM 请求头、把 SKMS 的 eSE 错误码改写成成功码。这一层用于攻交通卡下载链，服务端是否放行仍取决于真实设备登记。

## 实体机环境

- 设备：Samsung `SM-S911B`（`dm1q`，板 `kalama`）
- Android：17（API 37）
- Samsung Wallet：`5.5.95`
- Samsung Pay Framework：`16.5.79`
- 原始 CSC / 国家 ISO：`EGY` / `EG`
- 目标：国行 `SM-S9110` / 服务区域 `CN`

## 一、地区问题与修复

修复前，Samsung Wallet 把服务类型识别为 `CN`，但国家选择器把 `EG` 对应的服务区域算成了 `US`，两者不一致导致 GLD 服务地址请求失败，初始化界面点击无响应：

```text
[CountryISOSelector] current country iso = EG
[SpayCommonUtils] current Service Type is CN
[SpayCommonUtils] current Device's region is US
[SpayCommonUtils] serviceType is not the same with device
resultString is empty.
requestGldGetServerUrl error
```

调用链：

```text
ServiceTypeManager.b() -> CN
CountryISOSelector.d(context) -> EG
ServiceTypeTable.b("EG") -> US
CN != US
```

因此只改系统设置里的 CSC，或只 hook 一个 Java 层国家方法，不一定能覆盖 Wallet 动态加载 DEX 中的实际判断。

### 修复方式

在 `com.samsung.android.spay`、`com.samsung.android.spayfw`、`com.samsung.android.samsungpay.gear` 三个进程内：

**1. 覆盖进程内系统属性**（hook `android.os.SystemProperties.get` / `android.os.SemSystemProperties.get` 中返回 `String` 的重载）

| 属性 | 返回 |
| --- | --- |
| `ro.csc.sales_code` | `CHC` |
| `ril.sales_code` | `CHC` |
| `ro.csc.omcnw_code` | `CHC` |
| `ro.csc.official_csc` | `CHC` |
| `ro.csc.csc_code` | `CHC` |
| `ro.csc.country_code` | `CN` |
| `ro.csc.countryiso_code` | `CN` |
| `gsm.sim.operator.iso-country` | `cn` |
| `gsm.operator.iso-country` | `cn` |

**2. 覆盖 SIM 与网络国家 ISO**

hook `TelephonyManager.getSimCountryIso()` 与 `getNetworkCountryIso()`，均返回 `cn`。

**3. 覆盖动态 DEX 中的国家选择逻辑**

Wallet 的部分业务类不是启动时就加载，所以同时 hook `ClassLoader.loadClass(...)` 与 `BaseDexClassLoader.findClass(...)`，类加载完成后立即给以下类安装业务 hook：

- `com.samsung.android.spay.common.util.CountryISOSelector`
- `com.samsung.android.spay.vas.transportcard.utils.TransitUtils`
- `com.samsung.rtsm.iface.RTsmIfaceManager`
- `com.samsung.rtsm.net.HttpUtil`
- `com.skms.android.agent.SKMSAgent$Stub$Proxy`

**4. `ServiceTypeTable.b(String)` 兜底**

输入为 `EG` 或 `EGY` 时直接返回 `CN`。即使动态类 hook 因版本差异没命中，服务区域仍会被修正。

实体机实测结果：

```text
[SystemProperties] SIM country iso value = CN
[SpayCommonUtils] current Service Type is CN
[SpayCommonUtils] current Device's region is CN
```

## 二、交通卡的几道关卡

### 第 1 层：中国交通卡总门禁 `TransitUtils.L()`

Wallet 日志里的 `isTransitSupportedCHN()` 在 `5.5.95` 中没有保留可读方法名，实际总门禁是：

```text
com.samsung.android.spay.vas.transportcard.utils.TransitUtils.L(): boolean
```

开关 `Restore China transit entry` 打开后，该方法执行前返回 `true`，恢复交通卡菜单、Deep Link 和部分 Activity 入口。不影响服务端的发卡资格判定。已在实体机验证：

```text
SpayRegionFix: TransitUtils.L -> true (experimental setting)
```

### 第 2 层：旧卡迁移掩码 `TransitUtils.K(4/0x40, ...)`

交通卡页面列出的是账号中可迁移的旧卡。点击某张卡时，`TransitSupportCardsActivity.G()` 的 `TRANSIFER` 分支依次调用 `K(4, instanceId)` 与 `K(0x40, instanceId)`。

`K()` 要求 `TransitUtils.t() == 1`、检查 `ro.boot.carrierid`、再读取 `instanceIdCommon` 对应的整数位掩码，只有 `requestedMask & storedMask != 0` 才返回 `true`。本机这两个存储位均为 `0`，所以必然失败并弹 `transfer_not_support_dialog_descr`。

开关 `Fake transfer eligibility` 打开后，仅当第一个参数为 `4` 或 `0x40` 时返回 `true`，其他 `K()` 调用不受影响。

### 第 3 层：RTSM 设备准入

绕过前两层后，点击琴岛通、上海交通卡或泉城通都会进入真实下载链，服务端按型号拒绝：

```text
[RTsmIface] startScript, cmd: createAMSD
[HttpUtil] apdu_code=SPTSM3N2009
[HttpUtil] apdu_msg="[R-SDK] access control failed:SM-S911B"
[KeweiManager] create AMSD result:[30000005]
```

同一条链上 eSE 本身是通的：

```text
[EseController] isSPayESEServiceEnabled() : true
[SKMSUtils] ***** SEService is connected
ESEFramework: eseLoad() SCP03 SUPPORT
```

所以主因不是 eSE 不可用，而是服务端不认 `SM-S911B`。开关 `Spoof device model as SM-S9110` 打开后，模块在设备身份这条链上做全覆盖：

| 位置 | 行为 |
| --- | --- |
| `RTsmIfaceManager.init(Context, String, ...)` | 第 2 个参数（型号）改为 `SM-S9110` |
| `HttpUtil.a(...)` 返回的请求头 Map | `x-sptsm-model` 改为 `SM-S9110` |
| `Build.MODEL`（进程内静态字段） | 改为 `SM-S9110` |
| `ro.product.model` / `ro.product.model_for_attestation` / `ro.product.odm.model` / `ro.product.vendor.model` / `ro.product.vendor_dlkm.model` / `ro.product.system.model` / `ro.product.system_dlkm.model` / `ro.product.system_ext.model` / `ro.product.product.model` / `ro.product.bootimage.model` | 改为 `SM-S9110` |
| `ro.boot.sales_code` / `persist.audio.sales_code` | 改为 `CHC` |

`ro.product.board` 是 `kalama`（SM8550 平台），国行与外版一致，因此**不覆盖**。

### 第 4 层：eSE / SKMS 返回码

开关 `Spoof eSE result code` 打开后，模块 hook SKMS 客户端代理：

```text
com.skms.android.agent.SKMSAgent$Stub$Proxy.jobExecutorManager(...): String
```

凡是返回值里包含 eSE 错误码 `90202009` 的，替换成成功码 `00000001`。这是**只改 Wallet 进程内看到的返回值**，真实 eSE 不会被修改，也不会伪造 CPLC、SE 证书或 TSM 成功结果。

注意：实体机上观测到的 `jobExecutorManager()` 返回值并不总是错误码，例如：

```text
SpayRegionFix: SKMS jobExecutorManager raw result: true
```

模块会在开关打开时把首次拿到的原始返回值打印出来，用来确认匹配方式是否正确。若真实返回值是 JSON 之类的复合结构，代码用 `contains` + `replace` 处理，不是全等比较。

## 三、可观测性：服务端请求与响应捕获

伪装要命中，前提是知道请求里到底有什么。开关 `Log RTSM request details` 打开后，模块会打印：

```text
SpayRegionFix: RTSM HttpUtil.a args: [0]=... [1]=... [2]=... [3]=...
SpayRegionFix: RTSM headers: x-sptsm-model=SM-S911B, x-sptsm-cplc=..., x-sptsm-instance-id=..., x-sptsm-imei=...
```

设置页另外提供三个可选覆盖输入框，留空表示保持真实值：

- `x-sptsm-cplc`
- `x-sptsm-instance-id`
- `x-sptsm-imei`

**CPLC 与 IMEI 为绑定真实硬件的标识，模块无法生成合法值。** 这三个输入框的作用是：如果你手上有希望呈现给服务端的值，可以在这里填；否则保持为空，让服务端看到真实值。随意填写通常只会把错误从一种变成另一种。`x-sptsm-imei` 只改写 Wallet 发给服务端的请求头，不会改动设备本身的 IMEI。

## 四、Hook 总表

| 作用域 | 类与方法 | 时机 | 是否默认开启 |
| --- | --- | --- | --- |
| `spay`, `spayfw`, `gear` | `SystemProperties.get(String...)`（仅 `String` 返回） | before | 地区覆盖：是 |
| `spay`, `spayfw`, `gear` | `SemSystemProperties.get(String...)`（仅 `String` 返回） | before | 地区覆盖：是 |
| `spay`, `spayfw`, `gear` | `TelephonyManager.getSimCountryIso()` | before | 是 |
| `spay`, `spayfw`, `gear` | `TelephonyManager.getNetworkCountryIso()` | before | 是 |
| `spay`, `spayfw`, `gear` | `CountryISOSelector.d(...)`（仅 `String` 返回） | before | 是 |
| `spay`, `spayfw`, `gear` | `CountryISOSelector.b(...)`（仅返回 `Country`） | before | 是 |
| `spay` | `ServiceTypeTable.b(String)` | before | 是（仅 `EG`/`EGY` 命中） |
| `spay` | `TransitUtils.L()` | before | 否 |
| `spay` | `TransitUtils.K(int, String)` | before | 否（仅 `4` / `0x40`） |
| `spay`, `spayfw`, `gear` | `RTsmIfaceManager.init(Context, String, String, Env, String)` | before | 否 |
| `spay`, `spayfw`, `gear` | `HttpUtil.a(String, String, String, String)` → Map | before/after | 否 |
| `spay`, `spayfw`, `gear` | `SKMSAgent$Stub$Proxy.jobExecutorManager(...)` → String | after | 否 |
| `spay` | `DummyKeyInterfaceImpl.isDummyKeySupportedCHN()` → boolean | before | 否 |
| `spay` | `CNCommonPref.F()` → boolean（门卡特性位） | before | 否 |
| `spay` | `NfcController.i()` → boolean（NFC 读写模式门禁） | before | 否 |
| `spay` | `ze1.y(String, String, boolean)`（日志助手，只读探针） | after | 仅 `probe_doorkey` |
| `skms` | `SemServiceManager.open()` → int（eSE 会话准入） | before/after | 否（`fake_ese_open`） |
| `skms` | `SemServiceManager.send(byte[])` → byte[]（唯一明文 APDU 位置） | after | 仅 `probe_ese` |
| `spay` | `CommonRequester.a/b(int, ApiRequesterCallback, ...)`（交通卡 API 层） | before/after | 仅 `probe_http_body`（只看 45xx） |
| `spay` | `ApiRequesterSH.v(...)` / `g(...)`（建单入口） | before/after | 仅 `probe_http_body` |
| `spay` | `wl1.x(CommonRequester, JSONObject, int, callback, String)`（实际发送） | before/after | 仅 `probe_http_body` |
| `spay` | `CommonRequester$1.handleMessage(Message)`（CIF 响应 → 错误码） | before | 仅 `probe_http_body` |
| `spay` | `ApiRequesterCallback.onSuccess/onFail`（匿名回调，运行时挂载） | before | 仅 `probe_http_body` |
| `spay` | `CommonCIFRequest.setBody(...)`（加密请求体） | before | 仅 `probe_http_body` |

所有 `hookAllMethods` / 反射匹配的重载都按**返回类型**过滤，避免把 `Country` 对象塞进返回 `boolean` 的重载、或把 `String` 塞进返回 `int` 的 `SystemProperties.get` 重载。

## 五、设置传递

```text
SettingsActivity
  -> SharedPreferences(spay_region_fix_settings)
ModuleSettingsProvider(exported, read-only)
  -> 只允许 com.samsung.android.spay / com.samsung.android.spayfw 对应 UID
  -> 同时允许 com.samsung.android.samsungpay.gear 对应 UID
SpayRegionHook
  -> ContentResolver.call("get_settings") 一次性读取全部设置
  -> 进程内缓存 10 秒；读取失败不缓存，下次调用继续重试
```

没有用 `XSharedPreferences`，因为高版本 Android 上跨 UID 读取模块私有偏好并不可靠。Provider 不提供写入接口。

## 项目结构

```text
spay-region-fix/
├── AndroidManifest.xml
├── assets/
│   └── xposed_init
├── res/
│   ├── mipmap-anydpi-v26/       自适应图标（前景/背景分层）
│   ├── mipmap-*dpi/             各密度启动图标
│   └── values/
│       ├── arrays.xml
│       └── colors.xml
├── src/
│   └── com/ealina/spayregionfix/
│       ├── ModuleSettings.java
│       ├── ModuleSettingsProvider.java
│       ├── ThemedActivity.java      主题基类
│       ├── SettingsActivity.java    主配置页
│       ├── DeveloperActivity.java   开发者选项页
│       └── SpayRegionHook.java      Hook 入口
├── build.ps1
└── README.md
```

LSPosed 作用域：

```text
com.samsung.android.spay
com.samsung.android.spayfw
com.samsung.android.samsungpay.gear
com.skms.android.agent      # 可选：仅在需要观测/放行 SKMS 进程 eSE 时加入
```

`com.skms.android.agent` 在 LSPosed 里显示为 `SKMSAgentService`，是系统应用，需要在列表里打开「显示系统应用」才找得到。加进作用域不会影响它的地区/型号判断（模块对 SKMS 只装 eSE 相关 hook）。

入口类：

```text
com.ealina.spayregionfix.SpayRegionHook
```

## 构建

需要 JDK 17、Android SDK build-tools、platform `android.jar`、Xposed API `api-82.jar`。脚本默认从本机 SDK 与 Gradle 缓存查找依赖：

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

.\build.ps1
```

输出：

```text
dist/SamsungPayFix-2.2.0.apk
```

构建脚本会在 `.signing/` 中生成并复用本地调试签名，避免每次构建签名变化。`.signing/`、`build/`、`dist/` 不提交到 Git。

## 安装与启用

```powershell
adb install -r .\dist\SamsungPayFix-2.2.0.apk
```

在 LSPosed 中：

1. 启用 `SamsungPayFix`。
2. 同时勾选 `com.samsung.android.spay`、`com.samsung.android.spayfw`、`com.samsung.android.samsungpay.gear`。
3. 建议关闭 CSC Changer 对这三个包的作用域，避免多个模块同时改写相同属性。
4. 强制停止三个应用或重启手机。

```powershell
adb shell am force-stop com.samsung.android.spay
adb shell am force-stop com.samsung.android.spayfw
adb shell am force-stop com.samsung.android.samsungpay.gear
```

进入交通卡前建议打开：`Restore China transit entry`、`Fake transfer eligibility`、`Spoof device model as SM-S9110`、`Log RTSM request details`。`Spoof eSE result code` 与三个请求头覆盖按需开启。改完开关要重启 Wallet。

## 日志验证

```powershell
adb logcat -c
adb logcat -v time | Select-String "SpayRegionFix|CountryISOSelector|SpayCommonUtils|TransitUtils"
```

排查设备准入时同时观察：

```powershell
adb logcat -v time | Select-String "SpayRegionFix|RTsmIface|HttpUtil|access control failed|create AMSD result|SKMS"
```

模块加载后应出现：

```text
SpayRegionFix: property hook installed: android.os.SystemProperties (2 overloads)
SpayRegionFix: property hook installed: android.os.SemSystemProperties (2 overloads)
SpayRegionFix: telephony country ISO hook installed
SpayRegionFix: dynamic class loader hooks installed
SpayRegionFix: CountryISOSelector.d -> CN hook installed (1 methods)
SpayRegionFix: CountryISOSelector.b -> Country.CN hook installed (1 methods)
SpayRegionFix: ServiceTypeTable.b EG/EGY -> CN fallback installed
SpayRegionFix: TransitUtils.L hook installed (disabled by default)
SpayRegionFix: TransitUtils.K(int, String) hook installed (disabled by default)
SpayRegionFix: RTSM init hook installed (disabled by default)
SpayRegionFix: RTSM header hook installed (disabled by default)
SpayRegionFix: SKMS proxy hook installed (1 methods)
```

如果某项显示 `... hook NOT installed`，说明当前 Wallet 版本里没找到对应签名，需要重新定位方法。

生效后：

```text
[SpayCommonUtils] current Service Type is CN
[SpayCommonUtils] current Device's region is CN
SpayRegionFix: TransitUtils.L -> true (experimental setting)
```

点交通卡下载后：

```text
SpayRegionFix: RTSM HttpUtil.a args: ...
SpayRegionFix: RTSM headers: x-sptsm-model=SM-S911B, ...
SpayRegionFix: Build.MODEL -> SM-S9110
SpayRegionFix: RTSM init model SM-S911B -> SM-S9110
SpayRegionFix: RTSM header x-sptsm-model -> SM-S9110
```

若服务端仍拒绝，错误文本应从 `access control failed:SM-S911B` 变成包含 `SM-S9110` 的新结果。若仍显示 `SM-S911B`，说明实际请求没走到已 hook 的 Map 构造点，或请求由尚未纳入作用域的进程发出。

## 实体机结果

- Samsung Wallet 可以进入地区初始化后的主界面，基础钱包服务可用。
- 地区判断不再是初始化阻塞点（已验证）。
- 交通卡入口可被 `TransitUtils.L` 覆盖恢复（已验证）。
- eSE 在本机是通的（`isSPayESEServiceEnabled() : true`），SKMS 能连上 `SEService`。
- 交通卡下载链当前被服务端按 `SM-S911B` 拒绝（`SPTSM3N2009` / `create AMSD result:[30000005]`）。
- 型号伪装已从请求头扩展到 `Build.MODEL` 与 `ro.product.*`，服务端是否放行待实测。
- eSE 返回码改写尚未在真实失败链上命中（本机未出现 `90202009`）。
- 本次没有执行真实开卡、付款或迁移，也没有修改银行卡/交通卡安全数据。

## 仍存在的问题

### 1. `SMP token=()` 提示

Wallet 中 `SMP` 相关代码位于三星推送（`SmpHelper`、`SmpUtils`、`SmpInitStatusLiveData`），`SMP token` 更可能是 Samsung Mobile Push/FCM 的注册 Token，不是支付 Token。相关状态为 `smp_init_status=0`。

它可能表示推送尚未完成注册，与地区 `EG -> US` 不是同一链路，通常不阻止进入钱包或使用不依赖推送的基础功能，但可能影响消息推送和部分服务端通知。要继续排查需单独 hook 推送初始化类并记录异常，不应直接伪造 Token。

### 2. 交通卡能否真正下载 —— 根因已定位到 eSE 侧 `90202009`

这一节是经过多轮实测 + 反编译后收敛的结论，**推翻了此前「卡在 CPLC 硬件密钥登记」的判断**。下面是完整证据链。

#### 2.1 服务端已接受这台设备

型号伪装完全生效，请求打到中国区服务器，服务端能按 `instanceId` 认出设备：

```text
https://api-cn1.mpay.samsung.com.cn/sptsm/v1.0/simple/createSSD
https://api-cn1.mpay.samsung.com.cn/sptsm/v1.0/simple/resultNotification
https://api-cn1.mpay.samsung.com.cn/sptsm/v1.0/ota
```

变量分离实验（改请求体 `seId` / `instanceId`）：

| 改动 | 服务端响应 | 说明 |
| --- | --- | --- |
| 真值 | N2005 | 基线 |
| `seId` 换 36 个 0 | `SPTSM3N3002` eligibility check failed | 只校验芯片格式 |
| `seId` 改最后一位 | 仍通过 eligibility | **CPLC 不校验精确值** |
| `instanceId` 改一位 | `SPTSM3N2001` instance Id is not existed | **服务端按 instanceId 查库，本机有记录** |

结论：CPLC 与 IMEI 都不是卡点，设备在国区 TSM 里是有记录的。

#### 2.2 `deleteAMSD` 实验：服务端确实存在“脏记录”

`startScript` 的第 3 个参数是用 `-` 分隔的脚本串（`createAMSD-putKeyARACIns-init`），SDK 会逐段派发，因此可以直接调用 SDK 自身的 `deleteAMSD`。实测：

```text
删除前 createSSD 响应: {"serviceId":"","functionCallId":"EOF"}     ← 空 serviceId，服务端认为无事可做
执行 deleteAMSD:      {"serviceId":"1450011","functionCallId":"..."} → resultNotification success
删除后 createSSD 响应: {"serviceId":"1450011","functionCallId":"..."} ← 真正走了创建流程
```

即：删除前服务端已有一条“已创建”记录，导致 createSSD 直接 EOF 短路。这一步已由模块的 `delete_ssd_after_failure` 开关实现并验证通过。

但**即使 createSSD 真正走完，`putKeyARACIns` 依然 `session generate failed`**。

#### 2.3 真正的根因：本地 SE 操作返回 `90202009`

关闭 `fake_ese`（不再将 `90202009` 改写为 `00000001`）后，链路实际返回值如下：

```text
SpayRegionFix: startScript → code=30000005 message=90202009
上报服务端: {"action":"SSD_CREATION","result":"90202009"}
```

即 **`createAMSD` 在本地 eSE 上并未成功**。之前的 `session generate failed` 是下游症状：

1. `fake_ese` 把 `90202009` 伪造成 `00000001`；
2. Wallet 据此给服务端回 `SSD_CREATION result=00000001`，服务端记账“安全域已创建”；
3. eSE 内实际不存在 SSD，随后 `putKeyARACIns` 需向该不存在的安全域写入密钥，导致服务端建立会话失败。

SKMS 侧日志完整记录了失败位置：

```text
SKMSAgent: Entering jobExecutorManager → validate → getCPLC → SE Open → transmit   ← 只读操作正常
SKMSAgent: attes init → Start CC → requestHttpPost → Result 00000001              ← 证明通过
SKMSAgent: EA-R Ex org.json.JSONException: No value for encryptedAllowList  ×5     ← 取不到允许列表
SKMSAgent: eSE is opening... SE Open → ERROR : resultCode = 90202009              ← SE 拒绝特权操作
```

SKMS 能正常读取 CPLC（说明 SE 通道本身没问题），但一到需要授权的 SSD 创建操作就被拒绝。

#### 2.4 已排除的因素

SKMSAgent 是独立系统进程（`com.skms.android.agent:remote`，uid `system`），不在模块 hook 范围内，此前一直按真实 `EGY/EG` 发请求。用 KernelSU 的 `resetprop` 在**系统级**把 `ro.csc.sales_code=CHC`、`ro.csc.countryiso_code=CN`，并把 `ro.product.model` 等改成 `SM-S9110`，重启 SKMSAgent 后重试：

```text
EA-R Ex ... No value for encryptedAllowList
eSE is opening... SE Open → ERROR : resultCode = 90202009      ← 完全没变
```

因此**地区（CSC）与型号都不是 `90202009` 的原因**。SKMSAgent 只连一个全局端点 `https://kms.samsung.com`，不区分区域服务器。

#### 2.5 结论

- 型号伪装、地区伪装、instanceId/CPLC 通道都已打通，服务端侧准入不是问题。
- 卡点是 **eSE 的访问控制**：SKMS 服务端没有给这台机器的 SE 下发 `encryptedAllowList`，导致国区 Wallet 的 SSD 创建等特权操作被 SE 拒绝（`90202009`）。
- 这一层由 Samsung SKMS 服务端授权，模块能改写的是“Wallet 看到的返回值”，改不了 SE 实际是否执行。伪造返回值只会让服务端和 eSE 状态进一步错位。

`Log RTSM request details` 与 `HTTP probe` 开关可复现上述全部请求/响应；`delete_ssd_after_failure` 可在任意一次失败后清掉服务端脏记录，避免 createSSD 被 EOF 短路。

#### 2.6 SKMS 侧的代码级佐证

`skms.apk` 就是 `com.skms.android.agent`（`1.0.41-43`），一个独立安装的代理，392 个类，混淆但 AIDL 接口名保留（`SKMSAgent` / `CcmInterface` / `ISkpmService`）。反编译后可以看到 90202009 的完整产生路径：

```text
h0.a.c(...)  发送 SE 指令
  -> JSON 请求（seId / msgCd / sequence / sessionKey / msgTime / aid / serviceId / transmit）
  -> AndroidKeyStore 密钥签名 + KeyMint attestation（skms_attestation_store、samsungDeviceIds）
  -> POST https://kms.samsung.com
  -> 响应 JSON.getString("encryptedAllowList")      ← 缺失即抛 JSONException
  -> 捕获后重试（实测 5 次），最终把含 90202009 的响应交给 Wallet
```

两点结论：

1. `encryptedAllowList` 是**服务端响应字段**，不是本地读不到。缺它说明 KMS 没有给这块 SE 下发授权表，重试也不会变。
2. 请求带的是硬件背书的 attestation，设备身份由 TEE 签名。Java 层改 `ro.product.model` 影响不到这条链，反而会造出「TSM 看到 `SM-S9110`、KMS 看到 `SM-S911B`」的不一致。

这也解释了为什么型号伪装之后错误从 `access control failed:SM-S911B` 变成 eSE 层的 `90202009`：服务端准入被绕过了，但下面还有一层靠硬件身份授权的 SE 准入。

#### 2.7 修正：eSE 通道正常，失败点在 TSM 会话握手

2026-10-30 直接读了 SemService daemon 的日志（`SEC_ESE` / `SEC_ESE_ServiceManager` 标签），eSE 通道完整走通：

```text
SEC_ESE_ServiceAccessControl: com.skms.android.agent uses permitted uid, skip certificate validation
SEC_ESE: end secEseSPI_open_ex callerInfo: SEM_CA ret : 0        ← SE 打开成功
SEC_ESE_ServiceManager: send() Len : 14
SEC_ESE_ServiceManager: baRsp : 6F168409A00000015143525300A5099F08...9000
SEC_ESE_ServiceManager: Select SW : 9000                          ← SCRS applet 选中
SEC_ESE_ServiceManager: SCRS Version : 0240
```

即：访问控制放行、SPI 打开、AID `A00000015143525300`（Samsung SCRS）SELECT 返回 `9000`。**eSE 没有被拒绝**，本地这一段是健康的。

同一次下载尝试里，Wallet 侧给出的最终结果是：

```text
[KeweiManager] create AMSD result:[30999999],
               msg:SPTSM3N2005_[R-SDK] session generate failed,
               session:03c81322-e5cc-4cc1-be0c-30ca4f305035
[EseController] Operation done : TRANSIT_ADD
```

即整条链路上**未出现任何 TSM/城市卡 applet 的 APDU**——SDK 在「向 TSM 申请会话」这一步就失败了，还没走到 SE 前面。因此 2.5 里「卡点是 eSE 访问控制」的说法需要修正为：

- eSE 打开与通信正常；
- 卡点是 **TSM 侧无法为这块 SE 生成会话**（`SPTSM3N2005`），因为 SE 里没有该 TSM 的 ARAC/密钥关系，而建立这个关系本身又要先有会话——闭环死锁；
- 这也是「先装密钥再建会话、先建会话再装密钥」的死循环，不是靠伪造返回值能解的。

`SemServiceManager` 是唯一能看到 eSE 明文 APDU 的位置（`send(byte[])` 的入参/出参），模块 1.8.0 起可在 SKMS 进程里观测它（见第五节）。

#### 2.8 服务端拒绝的直接证据（2026-10-30 晚，实机抓包）

2.7 的推论这次拿到了直接原文。把 `probe_http_body` 打开、`fake_ese` 关掉，点「重新下载」，`HttpUtil` 打印出的**响应体**是：

```json
{"resultCode":null,"resultMsg":null,
 "respData":{"session":null,"next_step":"EOF","commands":[],
             "apdu_code":"SPTSM3N2005",
             "apdu_msg":"[R-SDK] session generate failed,session:6e4fa01f-3cb2-4f4a-99a6-30ba88680704",
             "extra_info":null}}
```

三个要点：

1. `apdu_code` 在 **`respData` 里**，`HttpUtil` 是以 `resultCode: 0`（HTTP 正常）收到它的，说明这是 `api-cn1.mpay.samsung.com.cn` 返回的业务结果，不是本地 SDK 计算出来的；
2. `session` 字段是服务端生成的 UUID 但值为 `null`，`commands` 为空数组——服务端承认这次请求，只是**没能为这块 SE 生成 SCP03 会话**；
3. 消息前缀 `[R-SDK]` 是服务端 TSM 侧的标记，与本地无关。

同一次请求的请求头（模块 verbose 日志）也印证型号伪装一直是生效的：

```text
x-sptsm-model=SM-S9110
x-sptsm-instance-id=A000000632010105535A4B5700000531
x-sptsm-cplc=479009DC4703725206003190001579325238
x-sptsm-imei=350168310515557
```

**结论：N2005 是服务端拒绝，本地没有任何可改的参数能让它变成成功。** 之前 `fake_ese` 能"骗过"这一步，是因为它把 90202009 改写掉后服务端记账成功、而卡内没有 SSD，属于制造状态错位，不是修复。

##### 附：账号内已有两张可迁移卡（新发现，但同样走不通）

「添加交通卡」页面里，账号下有两张标记为"已注册至您的账号，并可以传输至此手机"的卡：

| 卡 | 发卡方实现 | 余额 |
| --- | --- | --- |
| 上海公共交通卡（交通联合） | `FudanManagerV2` | ¥0.00 |
| 琴岛通 | `SnowballTsmManager` | ¥2.60 |

迁移走的是另一条链（`makeorder` → `applyTransfer`，不是 `createAMSD`），本来值得一试。实测两张卡的迁移都在**本地**就失败了：

```text
[CommonRequester] apiCode: 4501 /shpmt/v1/nfcos/biz/makeorder  → REQ_SUCCESS
[WalletAppsUtil] org.json.JSONException: Names must be non-null
[FudanManagerV2]   applyTransfer onFail:999
[SnowballTsmManager] applyTransfer onFail:999
```

`999` 出现在 `FudanManagerV2$25` / `ApiRequesterSH` 的回调上，且**完全没有产生任何 `startScript`**（模块的 RTSM 脚本 hook 一次都没触发），说明流程停在订单应答解析，没到 SE。两家不同发卡方表现完全一致，属于系统性问题；即便把 999 修好，后面仍然是 `transferAMSD` → 同一个 TSM 会话关口。

#### 2.9 `999` 已完全定位：服务端按 `SM-S911B` 拒绝（2026-10-30 深夜）

沿调用链一路加了探针（`CommonRequester` → `wl1.x` → `CommonRequester$1.handleMessage`），`999` 的来历是确定的：

```text
ApiRequesterSH.v(callback, instanceId, 5, cardNo, TransitAction{...}, "61", 0)
 → wl1.x(requester, json, apiCode=4501, callback, "shpmt/v1/nfcos/biz/makeorder")
 → CommonRequester.b(4501, callback, body, path)      ← 发送成功，未抛异常
 → CommonRequester$1.handleMessage(what=0, arg1=4501) ← 同步回调，响应已到
      resultCode 3010，detail 字段为空 → ETransitErrorCode.ERROR_UNKNOWN(=999)
```

两个关键事实：

1. `999` **不是**网络错误，也不是解析异常，而是 `ETransitErrorCode.ERROR_UNKNOWN`
   （枚举 index 27 / code 999）。`handleMessage` 里 `what==0` 是"成功到达"，
   `what==200` 直通，其余走错误分支；错误分支在详情串为空时回落到 `ERROR_UNKNOWN`。
2. 服务端返回的原文（`obj` / `extra_result`）是：

```json
{"resultCode":"3010",
 "resultMessage":"Can't find useable device type with extral device model [SM-S911B]",
 "respData":null}
```

即：**迁移订单按 `SM-S911B` 机型被拒绝**。而同一台机器在 RTSM 链路上
（`x-sptsm-model` 已被模块改写）报的是 `SM-S9110`，两条链路用的是两套设备标识。

完整请求体（模块 `transit send` 探针）：

```json
{"tsmId":"438","instanceId":"A0000000035350415930315348540002","orderType":5,
 "cardNo":"EC74692BF7DC06A8","paymentAmount":0,"enrollmentPrice":0,
 "topUpPrice":0,"topUpResult":0,"paymentChannel":"61","env":0}
```

##### 为什么改不掉这个机型

- 系统级 `resetprop ro.product.model=SM-S9110`（连同 `ro.product.vendor.model`）后重启钱包再试，
  服务端**仍然**回 `SM-S911B` → 这个值不是客户端实时从属性读的；
- 钱包 `shared_prefs` / `databases` 里也搜不到 `SM-S911B` → 不是本地缓存；
- CIF 请求体是 AES 加密的（`setBody` 的第 2 参是密文、第 3 参是 16 字节随机密钥），
  机型要么在密文里、要么由 CIF 公共头拼接，均无法在 Java 层直接改。

结论：`SM-S911B` 是**服务端按这块 SE / 这个账号登记下来的设备类型**。
`tsmId=438`（上海卡那家 TSM）没有为 `SM-S911B` 配设备类型表，所以订单在建单阶段就被拒，
连 `transferAMSD` 都到不了。这与 `createAMSD` 的 `SPTSM3N2005` 是同一性质的两个不同表现：
**本地伪装再干净，服务端登记的机型改不了。**

##### 已经试到最后一层：连请求体都改不动它

CIF 请求体由 `CommonBodyParams.a(String,String)` 逐项拼装（同一套方法被
`BodyJsonString` / `BodyEncryptionContentJsonString` / `CommonBodyRawString` 继承），
探针实测这一层只有四个公共字段 + 一个机型字段：

```text
osType=A  appVersion=5.5.95  appStatus=01  cpk=<base64>  modelName=SM-S911B
```

于是做了判定性实验：把 `modelName` 在**加密之前**改写成完全不存在的 `SM-S9999`。

```text
I/SpayRegionFix: CIF modelName: SM-S911B -> SM-S9999
I/SpayRegionFix: CIF msg what=0 arg1=4501 obj={"resultCode":"3010",
   "resultMessage":"Can't find useable device type with extral device model [SM-S911B]",
   "respData":null}
```

服务端回的还是 `SM-S911B`。三条实验合在一起可以定性：

| 实验 | 结果 | 推论 |
| --- | --- | --- |
| 系统级 `resetprop` 改 `ro.product.model` | 服务端仍收到 SM-S911B | 不是读属性 |
| 改 `shared_prefs` / `databases` | 里面根本没有 SM-S911B | 不是本地缓存 |
| 加密前改写请求体 `modelName` | 服务端仍收到 SM-S911B | **不是请求体字段** |

#### 2.10 请求头这一层也试过了：`x-smps-model-detail-id` 同样无效

在 `RequestQueue.add(Request)` 上做的探针（Volley 的最终出口，能看到真实 URL 与全部请求头）暴露了第三条携带机型的通道：

```text
HTTPS://api-cn1.mpay.samsung.com.cn:443/common/v2.0/app/wallet-enabler?modelName=SM-S911B&versionName=ZIF
HTTPS://api-cn1.mpay.samsung.com.cn:443/common/v3.0/app/managers?...&modelName=SM-S911B&...
HTTPS://api-cn1.mpay.samsung.com.cn:443/app/initialization?...&modelName=SM-S9110&...   ← 伪装生效的那个
headers={..., x-smps-sales-cd=CHC, x-smps-model-detail-id=SM-S911B LIE EGY, ...}
```

`x-smps-model-detail-id` 的来源（`CIFRequest` 里反汇编得到）是：

```text
x-smps-model-detail-id  ←  APIFactory.a().V("ril.product_code")
x-smps-model-id         ←  CommonSdkUtils.d()
```

而 `getprop ril.product_code = SM-S911BLIEEGY` —— **机型和销售码被焊在这个 RIL 属性里**，
这就是 3010 里那个 `SM-S911B` 的来源（它是完整产品码的前缀）。

模块 1.9.0 起把它也纳入伪装（`product_code` 设置项，默认 `SM-S9110ZKDCHC`），实测请求头确实变了：

```text
x-smps-model-detail-id=SM-S9110ZKDCHC     ← 7 次请求全部生效
```

但服务端仍然是：

```json
{"resultCode":"3010",
 "resultMessage":"Can't find useable device type with extral device model [SM-S911B]"}
```

泉城通那条主线也一样，产品码改了之后 `createSSD` 照旧 `90202009`。

**至此三条客户侧通道全部证实无效：属性、请求体、请求头。** 那个机型只可能是服务端按这块 SE / 这个账号登记下来的，
客户端没有任何办法影响它。伪装到这个程度已经不能再往前了。

> 产品码伪装仍然保留：它让"客户端侧的国行一致性"更完整（销售码 CHC + 机型 SM-S9110 + 产品码 CHC），
> 本身无害，若将来换成国行整机或者服务端记录被重置，它才是有效的一环。

所以这个机型是服务端在设备/账号注册时记下的，客户端无从影响。
迁移这条路到此为止，与 `createAMSD` 的 `SPTSM3N2005` 是同一堵墙的两种表现。

> 附：`getunfinishedorder`(4502) 正常返回 `{"resultCode":"0000","resultMessage":"OK","respData":{}}`；
> `getcardtemplatemulticity`(5022) 返回了这台 SE 名下的完整实例表（十余个 instanceId），
> 说明这块 SE 在 CN TSM 里是"已登记"的，只是机型不被认可。

### 3. 添加银行卡报 `CA_1199 / 7061:tsm内部失败`

历史日志里，`com.unionpay.tsmservice` 未安装时 Wallet 找不到 Binder 服务。当前实体机已安装该包（版本 `01.01.34`），但安装 APK 不等于银联 TSM 已完成设备注册、签名校验、权限授权和服务端开通。若包安装后仍出现 `7061`，需继续检查服务绑定、签名、设备注册和 TSM 初始化状态。

结论：本模块不能安全解决银行卡添加。Hook 并伪造 `CA_1199`、TSM 回调或成功界面没有实际意义，后续证书申请、设备认证、SE/eSE 操作和卡片个性化仍无法完成。

### 4. 智能门卡：入口为什么消失，现在卡在哪

门卡模块在 Wallet 里的包名是 `com.samsung.android.spay.vas.dummykey`（199 个类），不是 `digitalkeycn`（那是数字车钥匙）。它整体被一个布尔判断拦住：

```text
DummyKeyInterfaceImpl.isDummyKeySupportedCHN()
  ├─ SpayFeature.d("FEATURE_NO_ESE")  -> false 时直接返回 false
  ├─ CommonNetworkUtil.f == 4         -> true  （预置环境短路）
  └─ CNCommonPref.F()                 -> 布尔偏好，默认 false   ← 本机真正的失败点
```

`CNCommonPref.F()` 只是一个 `PropertyUtil.getBoolean(..., false)`，所以门卡不是被服务端拒绝，而是本地特性位没开。

开关 `Enable smart door card support`（`fake_doorkey`）同时接管 `isDummyKeySupportedCHN()` 与 `CNCommonPref.F()`。实体机结果：

```text
SpayRegionFix: isDummyKeySupportedCHN() -> true (door key support gate)
我的钱包 -> 您可以添加更多内容 -> 智能门卡        ← 入口出现
智能门卡 -> 添加智能门卡（条款页） -> 勾选 -> 开始 -> 使用 NFC 添加
```

下一道坎是 NFC 模式检查：`ReadFragment.onResume()` 要求 `NfcController.i()` 为 true，而该方法在 Android 15+ 上等于 `NfcController.h() && NfcController.f() == 3`。本机 `f()` 不返回 3，所以停在「请将 NFC 设置为【读取/写入 NFC 标签】模式」。模块已加入 `NfcController.i()` 的放行（跟随同一开关）与 `f()/h()` 探针，**尚未实测**。注意开关打开时 `i()` 被直接短路，`f()` 不会再被调用，日志里只会看到 `h() = true`；要看真实模式值需要先关掉 `fake_doorkey` 重启 Wallet。

`probe_doorkey` 打开后会打印判定输入、加密常量的明文和 `isSupportDummyKey` 的调用栈，用来在新的 Wallet 版本上重新定位。

## 2.11 SamsungSEAgent（`com.samsung.android.ese`）

系统里还有第二个 eSE 入口：`/system/priv-app/SamsungSeAgent/SamsungSeAgent.apk`
（包名 `com.samsung.android.ese`，版本 2.0.14，应用名 **SamsungSEAgent**）。它跟 SKMS
不是同一个东西，而且**三星钱包并没有引用它**（在钱包全部 dex 里搜不到该包名），所以平时是沉睡的。

### 它是什么

- 导出服务 `com.samsung.android.ese.SamsungSEAgentService`（`exported=true`，跑在 `:remote`
  进程，action 同名），AIDL 描述符 `com.samsung.android.ese.ISseAgentApi`：
  - 事务 **1** = 同步 `c(int type, String param, ese.e payload) -> d0/v`
  - 事务 **2** = 异步 `b(int type, String param, ese.e payload, callback) -> boolean`
- 用到 `samsungkeystoreutils` 库并声明 `usesNonSdkApi=true`。
- 内部是完整一套 eSE SDK（830 个类）：
  - `ContentManager`：`getSEId` / `getSEData` / `getSEAvailableMemorySize` /
    `getCasdCertificate` / `deleteCardContent` / `syncLatestSeState`
  - `ConfigurationManager`：`setEnvironment` / `updateAccessPolicy` / `getVersionCode` /
    `getVersionName` / `controlContactlessEntry` / `deactivateContactlessStatus`
  - `JobExecutor`：`executeScript(byte[])` / `checkEligibility` /
    `executeAttestationRemoteJob` / `retrieveRemoteData`
  - `CardManager`：`onNfcCosUpdate`
- 返回值 `d0/v` = `(boolean ok, Object value, Class type, JSONObject extra)`。

### 调用方式（模块已实现，设置页有按钮）

`type` 选管理器、`param` 是**方法名**、`payload` 是 `com.samsung.android.ese.e`
（`int 参数个数` + 每个参数的 `(RequestParameters$Type 序号, 值)`）：

```text
type=1 → ConfigurationManager
type=2 → ContentManager
```

### 实测结果

| 调用 | 返回 |
| --- | --- |
| `type=1 updateAccessPolicy` | `{"resultCode":"90200003"}` |
| `type=2 getSEId / getSEData / getSEAvailableMemorySize / getCasdCertificate` | `{"resultCode":"10000013"}` = `ERROR_PERMISSION` |
| `type=3 / 4` 任意方法名 | `10000008` = `ERROR_NOT_SUPPORTED` |

调用方过滤在 `x0.b.d(int, String, ese.e)`：先用 `Binder.getCallingPid()` 反查包名与签名，
再交给 `com.samsung.android.ese.base.security.e.e("AGENT", pkg, sigHash, method)` 判定。
模块可以强制这两处返回 true（`fake_se_agent`），但 `ContentManager` 仍被拒——说明它在更深层
还有一次校验。而且即便放开，也绕不开服务端：`updateAccessPolicy` 返回的是 `90200003`，
不是一份策略。

### 结论

这是条**独立于 SKMS 的第二条 eSE 通道**，值得记录，但对当前问题没有帮助：

1. 三星钱包不调用它，款项/交通卡那条链走的是 SKMS；
2. 它能读到的只是 SE 身份（`getSEId`），装不了 SSD、建不了 TSM 会话；
3. 它的 `updateAccessPolicy` 自己也拿不到策略（90200003）。

> 模块里的 SE Agent 探测按钮与 `fake_se_agent` 开关默认是关的，仅用于继续研究。

## 2.12 为什么 HCE 发不出交通卡（证据在 APK 里）

钱包的 NFC 路由分两个声明文件，一对比就清楚了：

`res/xml/offhostapduservice.xml` —— `secureElementName="eSE1"`，category=payment：

```text
A000000632010105            ← 交通联合 / 城市交通卡 AID 前缀
A00000063201010510009156000014A1
A000000632010106
A0000000032300869807010000000000   ← 交通部/银联系列
A0000000033000869807010000000000
A0000000033610869807010000000000
A0000000031500869807010000000000
325041592E5359532E4444463031       ← 2PAY.SYS.DDF01 (PPSE)
```

`res/xml/apduservice.xml` —— `host-apdu-service`（真正的 HCE），只有三个 AID：

```text
D41000003453504159
4F53452E5641532E3031   ← "OSE.VAS.01"，VAS 会员/权益类
A000000870FC000000000034
```

**所有交通卡 AID 都声明在 off-host 那一侧，主机侧一个都没有。**
即三星未将交通卡实现为 HCE，其必须运行于 eSE 中。

原因不是"没实现"，而是协议本身不允许：

- 交通联合 / PBOC 卡在读卡器侧要做**双向认证**（外部认证/内部认证），卡片密钥按卡号分散，
  读头里的 SAM 模块用发卡方主密钥验证；
- 每张卡的唯一密钥在个人化时就写进 SE，**不可导出**。拿不到密钥就无法给出正确应答；
- 就算实现出协议，卡号、余额、黑名单都在发卡方系统里（我们看到的 `EC74692BF7DC06A8`
  就是服务端记的卡号），本地仿出来的卡会被拒付/拉黑；
- 用他人卡片数据做模拟属于伪造支付工具，自己这张也克隆不了（密钥根本不出来）。

HCE 真正能做的是**不需要密钥的那类卡**：门禁卡、部分校园卡、会员/权益卡（就是上面
`OSE.VAS.01` 那条）。这也是模块里"智能门卡"那条线能成立的原因。

## 2.13 身份伪装补全：Build.MODEL 是被漏掉的第四条通道（2026-11-22）

之前三条通道（属性 / 请求体 / 请求头）都被证实"无效"，真正原因这次挖清了：
**`x-smps-model-id` 和 URL 查询参数 `modelName` 读的是 `android.os.Build.MODEL` 静态字段**，
`CommonSdkUtils.d()` 首次调用时把它缓存进静态字段 `c`，此后所有请求都用缓存值：

```java
// CommonSdkUtils.d()
if (TextUtils.isEmpty(CommonSdkUtils.c)) { CommonSdkUtils.c = Build.MODEL; }
```

resetprop 改不动它（进程启动时已缓存），Xposed 的静态字段覆盖则可以。但模块原有的
`spoofBuildModel()` 只挂在 RTSM init 钩子里——**触发太晚**，`CommonSdkUtils.c` 早已缓存。

修复：新增 `installEarlyBuildModelHook()`，挂在 `Instrumentation.callApplicationOnCreate`
的 before（此时 Application Context 已就绪、ContentProvider 已安装、而 Wallet 业务代码
一行未跑），开关开启时第一时间把 `Build.MODEL` 改为 SM-S9110。新增设置项 `build_model`
（留空 = SM-S9110）。

**实测生效**（Volley 出口探针）：

| 通道 | 之前 | 之后 |
| --- | --- | --- |
| `wallet-enabler?modelName=` | SM-S911B | **SM-S9110** |
| `managers?...&modelName=` | SM-S911B | **SM-S9110** |
| `initialization?...modelName=` | SM-S911B | **SM-S9110** |
| `x-smps-model-detail-id` | SM-S911BLIEEGY | **SM-S9110ZKDCHC** |
| `x-smps-sales-cd` | — | **CHC** |

效果立竿见影：**3010 "Can't find useable device type" 彻底消失**，
`init RTsmIfaceManager Result: resultCode: 0 (init success!)`，流程第一次推进到
`createSSD → putKeyARACIns`。

## 2.14 90202009 的真正根因：SKMS 后端扣发 `encryptedAllowList`（2026-11-22）

开了 eSE 会话探针后，抓到 90202009 的真实死法——**不是芯片拒绝**：

```
SKMSAgent: EA-R Ex JSONException: No value for encryptedAllowList   ← 重试 4 次全败
SKMSAgent: eSE is opening...
SEC_ESE: spiOpen, SPI open is success        ← 芯片物理通道打开成功
SKMSAgent: ERROR : resultCode = 90202009     ← agent 自己在 open 之后返回失败
```

SKMS agent 向其后端请求 eSE 访问控制白名单（`encryptedAllowList`），请求参数含
`deviceModel`（SKMS 进程此前**故意未伪装**，发的是真实 SM-S911B）。后端不认识这个机型
→ 响应里没有 `encryptedAllowList` → 会话链路失败 → 90202009。

修复：新增开关 `fake_skms_identity`（Spoof device identity in SKMS process），把
Build.MODEL 早期覆盖同样应用到 `com.skms.android.agent` 进程。实测：SKMS 会话通过
（`jobexecutorManager result : true`、`get_Status Result : 00`），**eSE 层彻底修好**，
真实 open 成功（不再依赖 `fake_ese` 伪造）。

## 2.15 现在的墙：SPTSM3N2005 "[R-SDK] session generate failed"

流程推进到 TSM 脚本 `createAMSD-putKeyARACIns-init` 后：

1. `createSSD` → 服务端接受（`createAMSD result: resultCode: 0`）
2. `putKeyARACIns` → 服务端回 `SPTSM3N2005 "[R-SDK] session generate failed"`，
   `commands:[]`、`existsRecord:false`、`channelType:0` ✗
3. 清理脚本 `deleteAMSD`（SSD_DELETION）→ 同样返回 `30999999/90202009`
4. 全程 **0 条 APDU**——客户端根本没机会碰芯片，`sessionKey` 纯客户端生成（32B）。

服务端在"与这块 eSE 建立加密会话"这一步、生成任何命令之前就拒绝，连删除都一样。
最合理的解释：**中国 SPTSM 没有这块国际版 eSE 的密钥材料**（ISD 密钥集在个人化时
按销售地区分发，国行 eSE 的密钥卡在三星中国 TSM 的 HSM 里有档，国际版没有）。
这与 2.10 的结论（机型/SE 按服务端登记）互相印证，但层级更深：现在挡路的是
SE 密钥材料，而不是设备型号记录。

结论不变但更精确：客户端身份伪装已 100% 一致，剩余失败点在服务端-SE 密钥层，
客户端无可改之处。交通卡的完整打通需要国行 SE（或三星侧为该 eSE 补录密钥）。

## 2.16 修复收尾：Provider 权限、钱包重注册实验、三墙合一（2026-11-22 晚）

### 修复 1：Provider 拒绝 SKMS 查询（90202009 间歇性出现的成因）

`ModuleSettingsProvider.enforceTrustedCaller()` 只放行 spay/spayfw/gear，
**SKMS 进程（system uid）查询设置被 SecurityException 拒绝** → `fakeSkmsIdentity`
在 SKMS 进程里永远读到 false。之前 18:05 的"成功"是 SKMS 后端恰好没走白名单校验
所致；在正常路径下会被拒绝。修复：放行 `com.skms.android.agent` 包名与 `Process.SYSTEM_UID`。
同时把 `spoofBuildModel()` 改成带 gate 的可重试版本（SKMS 进程每次
`SemService.open()` 前重试），避免 provider 未就绪时整个进程不被伪装。

### 修复 2：SKMS HTTP 探针（新开关复用 probe_http）

hook `h0.a`（SKMS agent 的 HTTP 层），抓到上海通 90202009 的真身：

```
STARTATTESTATION    → resultCode 00000001（第一步成功）
CONTINUEATTESTATION → resultCode 90202009（服务端拒绝认证第二步，重试 5 次均失败）
```

即 SKMS 后端在设备认证（attestation）第二步拒绝这块 eSE，`encryptedAllowList`
缺失只是错误响应的连带表现。

### 钱包重注册实验（用户确认后执行）

`pm clear com.samsung.android.spay`（不动 SKMS/spayfw）→ 重新激活：
- **琴岛通自动找回**（余额 ¥2.60 完好，成为默认卡）✓ —— eSE 卡不随钱包数据清除；
- 全新注册走 `users/signup`，身份全通道 SM-S9110；
- **`x-smps-did` 不变**（`AHHWP13k...`）——did 由硬件派生，服务端按 did/SE 记的
  状态不随重置消失。

### 智能门卡失败根因

流程：识别卡 → `getvcstatus` → `createvc` 均通过 → **写卡请求被服务端拒绝：
`PMT3N7116 [-][Remote server] Mobile-NFC service is not activated 460 01`**。
重注册后依旧 —— PMT 后端按 did（硬件派生）记录 NFC 服务激活状态，而激活
（spayfw 的 CNVR enrollment：getnewservercertification → sendclientcertification）
从未成功运行。属服务端设备开通层。

### 三墙合一（fake_ese 开启后对照确认）

打开"伪造 eSE 结果码"后流程穿过 SKMS 层，上海通与泉城通**汇合到同一堵墙**：

```
createAMSD 通过（结果被伪造）→ putKeyARACIns → SPTSM3N2005
"[R-SDK] session generate failed"，commands:[]、existsRecord:false
```

| 卡种 | TSM 体系 | 失败层 |
| --- | --- | --- |
| 琴岛通（青岛） | Snowball | **无**（完全可用） |
| 泉城通（济南） | Kewei → SPTSM | putKeyARACIns session generate |
| 上海通 | Fudan → SPTSM | `putKeyARACIns` 会话生成失败（SKMS attestation 之外的第二层） |
| 智能门卡 | PMT | Mobile-NFC 服务未激活 |

三个失败点同源：**三星中国后端没有这块埃及市场 eSE 的密钥材料/开通记录**
（SPTSM 会话密钥、PMT 服务激活、SKMS attestation 注册）。客户端穷举完毕。

### 其它

- 卡面加载失败：用户手机 Clash 的 `DomainKeyword(amazon)` 把
  `*.s3.cn-north-1.amazonaws.com.cn`（亚马逊中国区 S3）分流到海外节点所致，
  加 `DOMAIN-SUFFIX,s3.cn-north-1.amazonaws.com.cn,DIRECT` 即可修复（与模块无关）。
- 当前推荐开关：`fake_transit_device_identity` ON、`fake_ese` ON（穿过 SKMS 层）、
  `fake_skms_identity` OFF（attestation 一致性优先）、探针按需。
- Volley 探针上限 8 → 40。

## 2.17 银行卡实名认证失败根因：银联 TSM 明确拒绝 eSE 型号（2026-11-22 晚）

复现路径（用户手动到人脸同意页，模块自动点击"开始面部验证"）：

```
VerifyManager.deviceCheckAndEnhanceVerifyUser (YSF_VERIFY)
→ /cup-adapter/v1/auth/user-status → CA_0000 Success ✓
→ startRealNameCheck → CUPTsmHandler.realNameCheck
→ initTsm/bindTsm（银联 TSM 服务绑定）
→ [CUPTsmHandler] TsmCallback: failed: 1000111207,
   银联TSM：安全载体型号不支持该业务
→ RealNameCheckRequest.handleTsmMessage → onFailed
→ Toast "实名认证失败，请重试。"（人脸界面从未被拉起）
```

**银联 TSM 服务端按安全载体（eSE）型号白名单直接拒绝**（错误码 1000111207）。
这不是客户端 bug，也没有客户端伪装空间——eSE 的 CPLC/型号是芯片属性。
探针期间发现 Wallet 的 CUP 插件（01.01.34）动态加载
RealNameCheckRequest/CUPTsmHandler，模块已加动态 hook 覆盖（hookAllLogged），
并在 TokenV2Utils.r/s/q 上挂了运行时探针（见 TokenV2 probe）。

到此，全部失败点收敛为一句话：**三星中国 + 银联的后端都不认这块埃及市场
S911B 的 eSE**（SPTSM 密钥材料、PMT 服务激活、SKMS attestation、银联 TSM
安全载体白名单，四处全缺）。客户端穷举完毕，模块的价值在琴岛通（已可用）
与排障可观测性。

## 2.18 v2.x：SamsungPayFix 配置界面（2026-11-22 起）

模块更名为 SamsungPayFix，设置界面重写为 HeroUI 风格（渐变头部、圆角卡片、
单一首页 + 开发者选项二级页）：

- **首页**：渐变头部（当前型号、服务区域标识）、设备型号选择（下拉预设
  SM-S9110/9160/9180/9210/9260/9280/9310/9380 及自定义，产品码自动派生为
  `型号 + ZKDCHC`）、功能开关组（默认启用已验证配置）、恢复推荐配置按钮、
  开发者选项入口。
- **开发者选项（二级页）**：全部诊断开关、请求头覆盖与 SamsungSEAgent 接口枚举。

hook 侧同步支持多型号：属性覆盖、CIF 请求体、RTSM 请求头、产品码均从
`build_model` 设置动态派生（空值等同 SM-S9110），不再硬编码。Provider 首次读取
时写入推荐配置（默认开关启用、build_model=SM-S9110），并修复
ALL_BOOLEAN_KEYS 误含字符串键导致的 ClassCastException。
构建脚本 d8 改用参数文件，避免类数量增加后命令行超长。

### 2.18.1 双主题与发行渠道调研（2026-11-22）

- 浅色/深色双主题：ThemedActivity 按系统 night mode 切换两套调色板。
- 修复深色模式下拉菜单背景纯白不可读：spinner 选中项与下拉项按主题着色，
  popupBackground 跟随主题。
- 发行渠道对可下卡性的影响（基于公开资料整理）：

  | 卡种 | 发行渠道 | 结论 |
  | --- | --- | --- |
  | 琴岛通（青岛） | 雪球 Snowball TSM | 可下卡 |
  | 北京市政一卡通 | 黑狗科技平台 | 可下卡 |
  | 泉城通（济南） | 科翼 Kewei（经三星 SPTSM） | `putKey` 会话被拒 |
  | 上海公共交通卡 | 复旦微 Fudan（经三星 SPTSM） | `putKey` 会话被拒 |

  雪球与黑狗均为第三方 TSM 平台，走独立发卡通道，不经三星 SPTSM 的
  eSE 白名单校验；科翼与复旦微经三星 SPTSM 下发，需服务端为 eSE 现场生成
  会话密钥，受限于 eSE 密钥材料归属（详见 2.15）。

### 2.18.2 「清除不可下载卡片」功能（2026-11-22 起，2026-11-27 修订）

开关 `purge_failed_cards`（默认关）：开启后对失败卡片自动执行 `deleteAMSD`
（清理 eSE 与 TSM 服务端 SSD，实测 resultCode 0 success），并对未完成订单
发送取消请求。

取消请求通过三条通道分别尝试，实测服务端响应如下：

| 通道 | apiCode | 端点 | 响应 |
| --- | --- | --- | --- |
| PMT transit | 4021 | `payment/v1.0/pmt/transit/cancelorder` | `PMT5N9999` HTTP 500 |
| NFCOS | 4503 | `shpmt/v1/nfcos/biz/cancelorder` | `5902 Order status is illegal` |
| C2S order | 5017 | `transcardcmn/v1/c2s/order/cancel` | `TRANSCARD_CMN_0000 Success` |

C2S（5017）通道返回成功；取消后再次查询 `getunfinishedorder` 返回空对象 `{}`，
服务端订单已移除。前端卡片条目由钱包本地缓存渲染，服务端订单删除后仍显示，
需钱包重启或重新同步后刷新。

同时：Provider 新增 set_switch 方法（SHELL_UID 放行），可 `adb shell content
call` 直接开关调试项，便于远程排障。deliverResponse 钩子沿父类链查找
（deliverResponse 继承自 volley 请求基类，getDeclaredMethods 拿不到）。

## 解决状态总结

### 2026-11-22 实测结果

- 琴岛通（青岛）：正常下卡、模拟刷卡可用。
- 上海公共交通卡：无法下载，`putKeyARACIns` 返回 `session generate failed`（见 2.15）。
- 泉城通（济南）：同上，服务端 `SPTSM3N2005`（见 2.15）。
- 银行卡银联实名认证：返回实名认证失败，人脸界面未拉起，根因为银联 TSM
  安全载体型号白名单拒绝（见 2.17）。

琴岛通可下卡表明四条身份通道、SKMS 白名单与 eSE 会话链路均已打通；上海与
泉城通的差异在于发卡渠道经三星 SPTSM 下发，需服务端为当前 eSE 现场生成会话
密钥，而该外版 eSE 不在其密钥材料覆盖范围内。

### 问题清单

| 问题 | 当前状态 | 能否由本模块解决 |
| --- | --- | --- |
| 地区 `EG -> US` 导致初始化无响应 | 已修复并验证 | 可以 |
| 中国交通卡入口消失 | `TransitUtils.L` 覆盖已验证 | 可以恢复入口 |
| 旧卡迁移点击提示不支持 | `K(4/0x40)` 精确覆盖已加 | 可越过客户端标志，仍需服务端/TSM 放行 |
| 服务端 `3010` device model 检查 | **已修复**（`Build.MODEL` 第四通道补全，2.13） | 可以 |
| RTSM `access control failed:SM-S911B` | 型号伪装已实测生效（`SM-S9110` 被服务端接受） | 型号准入已解决 |
| eSE 本地 `90202009`（SSD 创建被拒） | **已修复**（根因：SKMS 后端扣发 `encryptedAllowList`；SKMS 进程身份伪装后真实打通，2.14） | 可以（`fake_skms_identity`） |
| RTSM `SPTSM3N2005 session generate failed` | 泉城通仍有；定性为服务端-SE 密钥材料缺失（2.15） | 不能（服务端 HSM 层） |
| 服务端 SQL 脏记录导致 createSSD 短路 | 已实现 `delete_ssd_after_failure`，实测 `serviceId` 由空变 `1450011` | 可以 |
| 银行卡实名认证失败 | 银联 TSM 返回 `1000111207`（安全载体型号不支持，见 2.17） | 不能（银联 TSM 服务端白名单） |
| 智能门卡入口消失 / 无法添加 | `isSupportDummyKey` 已强制为 true，入口与注册页已验证可达；NFC 模式放行未实测 | 入口与流程可以，真正写卡需实体门禁卡 |

复现步骤与推荐配置见 `REPRODUCE.md`。

本项目的边界是修正错误的地区初始化，并把设备身份伪装到能让服务端重新做准入判断的程度。交通卡（琴岛通）已实际打通。支付卡与交通卡的真实开通仍依赖安全组件、设备证书、卡种元数据、TSM、eSE、厂商签名及服务端授权。模块提供的是「让服务端看到国行设备」的能力，以及「看清服务端收到什么」的可观测性；模块无法生成真实的服务端资格。
