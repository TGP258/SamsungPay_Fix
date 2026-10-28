# Spay CN Region Fix

一个最小化的 LSPosed 模块，用于修正 Samsung Wallet 在非国区 CSC 固件上把埃及国家 ISO `EG` 映射成服务区域 `US`，导致服务类型 `CN` 与设备区域不一致并阻断初始化的故障。

本模块只修正国家、CSC 和服务区域判断，不伪造支付 Token、TSM 返回码、银行卡证书或交通卡开通结果。

## 问题背景

实体机环境：

- 设备：Samsung `SM-S911B`
- Android：17
- Samsung Wallet：`5.5.95`
- Samsung Pay Framework：`16.5.79`
- 原始 CSC：`EGY`
- 原始国家 ISO：`EG`
- 目标服务区域：`CN`

修复前，系统属性仍指向埃及：

```text
ro.csc.sales_code=EGY
ro.csc.countryiso_code=EG
ro.csc.country_code=Egypt
```

Samsung Wallet 虽然把服务类型识别为 `CN`，但国家选择器把 `EG` 对应的服务区域计算成了 `US`。两者不一致后，GLD 服务地址请求失败，初始化界面点击加载没有有效结果：

```text
[CountryISOSelector] current country iso = EG
[SpayCommonUtils] current Service Type is CN
[SpayCommonUtils] current Device's region is US
[SpayCommonUtils] serviceType is not the same with device
resultString is empty.
requestGldGetServerUrl error
```

调用链可以概括为：

```text
ServiceTypeManager.b() -> CN
CountryISOSelector.d(context) -> EG
ServiceTypeTable.b("EG") -> US
CN != US
```

因此，只修改系统设置中的 CSC，或者只 hook 一个 Java 层国家方法，不一定能覆盖 Wallet 动态加载 DEX 中的实际判断。

## 修复思路

修复分三层完成。

### 1. 覆盖进程内系统属性

模块在 `com.samsung.android.spay` 和 `com.samsung.android.spayfw` 进程内 hook：

- `android.os.SystemProperties.get(...)`
- `android.os.SemSystemProperties.get(...)`

命中以下属性时返回目标值：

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

这些覆盖只作用于已勾选作用域的目标进程，不修改系统全局属性。

### 2. 覆盖 SIM 与网络国家 ISO

模块 hook `android.telephony.TelephonyManager`：

- `getSimCountryIso()`
- `getNetworkCountryIso()`

两者均返回 `cn`，避免 Wallet 通过 Telephony API 再次读回原 SIM 或网络国家。

### 3. 覆盖动态 DEX 中的国家选择逻辑

Samsung Wallet 的部分业务类不是启动时立即加载，所以仅在 `handleLoadPackage` 中 `findClass` 可能过早。

模块同时 hook：

- `java.lang.ClassLoader.loadClass(...)`
- `dalvik.system.BaseDexClassLoader.findClass(...)`

类加载完成后，如果类名为：

```text
com.samsung.android.spay.common.util.CountryISOSelector
```

则立即给该类安装业务 hook。已经 hook 的 `Class` 会记录在集合中，避免重复安装。

## Hook 方法

### 主 hook 表

| 作用域 | 类与方法 | 时机 | 行为 |
| --- | --- | --- | --- |
| `spay`, `spayfw` | `android.os.SystemProperties.get(...)` | before | 命中属性表时返回覆盖值 |
| `spay`, `spayfw` | `android.os.SemSystemProperties.get(...)` | before | 命中属性表时返回覆盖值 |
| `spay`, `spayfw` | `TelephonyManager.getSimCountryIso()` | before | 返回 `cn` |
| `spay`, `spayfw` | `TelephonyManager.getNetworkCountryIso()` | before | 返回 `cn` |
| `spay`, `spayfw` | `CountryISOSelector.d(...)` | before | 返回 `CN` |
| `spay`, `spayfw` | `CountryISOSelector.b(...)` | before | 返回 `Country.CN` |
| `spay` | `ServiceTypeTable.b(String)` | before | 输入为 `EG` 或 `EGY` 时返回 `CN` |

`CountryISOSelector` 与 `ServiceTypeTable` 均使用 `hookAllMethods` 或指定参数类型的方式处理 Oracle JDK 编译时不可见的运行时类。

### 动态类加载 hook

处理流程：

```text
ClassLoader.loadClass / BaseDexClassLoader.findClass
  -> 等待类加载完成
  -> 判断类名是否为 CountryISOSelector
  -> hook d() 返回 "CN"
  -> 读取 Country.CN 静态对象
  -> hook b() 返回 Country.CN
  -> 记录已处理的 Class，避免重复 hook
```

`ServiceTypeTable.b(String)` 是最后一道兜底。即使动态类 hook 因 Wallet 版本差异没有命中，只要国家输入仍为 `EG` 或 `EGY`，最终服务区域仍会被映射为 `CN`。

## 项目结构

```text
spay-region-fix/
├── AndroidManifest.xml
├── assets/
│   └── xposed_init
├── res/
│   └── values/
│       └── arrays.xml
├── src/
│   └── com/ealina/spayregionfix/
│       └── SpayRegionHook.java
├── build.ps1
└── README.md
```

LSPosed 作用域：

```text
com.samsung.android.spay
com.samsung.android.spayfw
```

入口类：

```text
com.ealina.spayregionfix.SpayRegionHook
```

## 构建

需要：

- JDK 17
- Android SDK build-tools
- Android platform `android.jar`
- Xposed API `api-82.jar`

脚本默认从本机 Android SDK 和 Gradle 缓存查找依赖。也可以显式指定：

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

.\build.ps1 `
  -JdkHome $env:JAVA_HOME `
  -XposedApi 'C:\path\to\api-82.jar'
```

输出：

```text
dist/SpayRegionFix-1.0.0.apk
```

构建脚本会在 `.signing/` 中生成本地调试签名并重复使用，避免每次构建 APK 签名发生变化。`.signing/`、`build/`、`dist/`、APK 和签名材料不会提交到 Git。

## 安装与启用

```powershell
adb install -r .\dist\SpayRegionFix-1.0.0.apk
```

在 LSPosed 中：

1. 启用 `Spay CN Region Fix`。
2. 同时勾选 `com.samsung.android.spay` 和 `com.samsung.android.spayfw`。
3. 建议关闭 CSC Changer 对这两个包的作用域，避免多个模块同时改写相同属性。
4. 强制停止两个应用或重启手机。

```powershell
adb shell am force-stop com.samsung.android.spay
adb shell am force-stop com.samsung.android.spayfw
```

然后重新打开 Samsung Wallet。

## 日志验证

清空日志并过滤模块与地区判断日志：

```powershell
adb logcat -c
adb logcat -v time | Select-String "SpayRegionFix|CountryISOSelector|SpayCommonUtils"
```

模块成功加载时应出现类似日志：

```text
SpayRegionFix: property hook installed: android.os.SystemProperties
SpayRegionFix: telephony country ISO hook installed
SpayRegionFix: dynamic class loader hooks installed
SpayRegionFix: CountryISOSelector.d -> CN hook installed
SpayRegionFix: CountryISOSelector.b -> Country.CN hook installed
SpayRegionFix: ServiceTypeTable.b EG/EGY -> CN fallback installed
```

修复生效后，Wallet 应显示：

```text
[CountryISOSelector] current country iso = CN
[SpayCommonUtils] current Service Type is CN
[SpayCommonUtils] current Device's region is CN
```

如果动态类 hook 没命中，但 `ServiceTypeTable` fallback 命中，主初始化流程仍可继续，因为最终服务区域已经被修正为 `CN`。

## 实体机结果

在上述实体机上安装并启用模块后：

- Samsung Wallet 可以进入地区初始化后的主界面。
- 基础钱包服务可以使用。
- 地区判断不再是初始化无响应的阻塞点。
- 本次修复没有修改银行卡或交通卡的安全数据。

## 仍存在的问题

### 1. `SMP token=()` 提示

目前已确认 Wallet 中与 `SMP` 相关的代码位于三星推送，例如：

```text
com.samsung.android.spay.common.push.SmpHelper
com.samsung.android.spay.common.push.SmpUtils
com.samsung.android.spay.common.push.SmpInitStatusLiveData
```

`SMP token` 更可能是 Samsung Mobile Push/FCM 的推送注册 Token，不是银行卡支付 Token。检查到的相关状态包括：

```text
smp_init_status=0
smp_need_sync_mkt_agree_from_wallet=false
```

现有偏好中未保存有效的 SMP 注册 Token，但也没有抓到一条足以独立定位根因的 SMP 初始化异常日志。因此当前结论是：

- 它可能表示推送服务尚未完成注册，或 Token 尚未异步刷新。
- 它与地区 `EG -> US` 的判断不是同一链路。
- 它不是缺少 `com.unionpay.tsmservice` 的直接证据。
- 它通常不会阻止进入钱包或使用不依赖推送的基础功能。
- 可能影响消息推送、部分服务端通知或辅助注册流程。

这一问题有继续排查和修复的可能，但应单独 hook 推送初始化类并记录异常，不能直接伪造 Token。可检查网络、Google Play Services、FCM 注册状态和 Wallet 数据，再决定是否清除推送注册并重新初始化。

### 2. 没有交通卡入口，琴岛通提示机型不支持

实体机日志显示：

```text
[TransitUtils] isTransitSupportedCHN:false
[TransitCardMenuFrame] removeFrame [wallet.menu.transitframe]
[TransitCnMainActivity] onProcessDeepLink. Not support transit
```

同时存在以下持久化状态：

```text
plain_string_frame_status_for_wallet.menu.transitframe=removed
plain_int_dashboard_item_available_count_for_TRANSIT_CARD=0
plain_int_dashboard_item_total_count_for_TRANSIT_CARD=0
```

Wallet APK 实际已经包含中国交通卡模块，例如 `TransitCnMainActivity`、`TransitRegistrationActivity`、`TransitProvider` 和 CN 交通卡资源。直接启动中国交通卡 Activity 仍会立即退出，说明问题不是按钮渲染丢失，而是能力检测明确返回了不支持。

琴岛通侧日志还显示 Samsung 服务绑定失败：

```text
Transit-SDK: BRAND---samsung
Transit-SDK: MODEL---SM-S911B
Transit-SDK: MANUFACTURER---samsung
Transit-SDK: DEVICE---dm1q
Transit-SDK: Start samsung service
DeviceIdService: bindService failed. e=not supported service
```

服务端侧还出现了设备字段没有被认可的结果，包括 `manufacturer=other`、空 `model`、空 `brand` 和 `tradeSwitchSP=false`。

结论：

- 仅 hook `isTransitSupportedCHN()` 返回 `true`，最多只能强行显示入口。
- 没有匹配的 TSM 服务、设备认证、eSE 配置和服务端白名单时，后续开卡仍会失败。
- 当前 Xposed 模块不能可靠解决真实开卡。
- 真正解决通常需要国区系统组件、正确 OMC/CSC、对应 TSM 服务和厂商侧设备能力，以及交通卡服务方的设备资格。

### 3. 添加银行卡报 `CA_1199 / 7061:tsm内部失败`

实体机日志已经抓到完整触发链：

```text
ActivityManager: Unable to start service Intent {
  act=com.unionpay.tsmservice.UPTsmService
  pkg=com.unionpay.tsmservice
}: not found

SAMSUNGWALLET[CN]: PackageManager$NameNotFoundException:
com.unionpay.tsmservice

TokenV2ApiRequester apiCode: 6001
resultCode: CA_1199
resultMessage: 7061:tsm内部失败
```

检查结果：

- 系统中没有 `com.unionpay.tsmservice`。
- `pm list packages` 中没有这个包。
- 常见系统分区中也没有找到对应服务 APK。
- `spayfw` 内部虽然包含 `CUPTsmHandler`、`UPTsmAddon` 以及银联 TSM 客户端资源，但这些代码不等于系统中已经安装并运行了具有正确签名和权限的 `UPTsmService`。

所以 `CA_1199` 不是地区 hook 再次失效，而是 Wallet 在请求银联 TSM 时找不到必需的 Binder 服务。没有该服务后，后续 TSM 初始化失败并返回 `7061`。

结论：

- 当前模块不能安全解决银行卡添加。
- Hook 并伪造 `CA_1199`、TSM 回调或成功界面没有实际意义，因为后续证书申请、设备认证、SE/eSE 操作和卡片个性化仍无法完成。
- Xposed 无法凭空创建符合银联要求的 Binder Service、厂商签名权限、设备证书或服务端资格。
- 真正解决需要完整的国区三星支付框架、合法签名的银联 TSM 系统组件、对应 CSC/OMC、设备密钥和银联/三星服务端资格。
- 即使刷入部分国区组件，也可能受到设备型号、固件签名、KNOX、eSE 状态和服务端风控限制，不能保证成功。

## 解决状态总结

| 问题 | 当前状态 | 能否由本 Xposed 模块解决 |
| --- | --- | --- |
| 地区 `EG -> US` 导致初始化无响应 | 已修复 | 可以，已在实体机验证 |
| `SMP token=()` 推送状态提示 | 未完全定位 | 可能可以独立修复，但不是地区问题 |
| 中国交通卡入口消失 | 根因已定位 | 不能可靠解决，强行显示入口也无法保证开卡 |
| 琴岛通提示机型不支持 | 设备/TSM 资格不匹配 | 不能仅靠 Java hook 解决 |
| 银行卡 `CA_1199 / 7061` | 缺少 `com.unionpay.tsmservice` | 不能安全解决，需要真实国区 TSM 组件和服务资格 |

本项目的边界是修正错误的地区初始化。支付卡和交通卡的真实开通依赖安全组件、设备证书、TSM、eSE、厂商签名及服务端授权，不应通过伪造返回码或安全状态绕过。
