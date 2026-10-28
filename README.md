# Spay CN Region Fix

一个最小化的 LSPosed 模块，用于修正 Samsung Wallet 在非国区 CSC 固件上把埃及国家 ISO `EG` 映射成服务区域 `US`，导致服务类型 `CN` 与设备区域不一致并阻断初始化的故障。

本模块修正国家、CSC 和服务区域判断，并提供两个默认关闭的实验开关：一个用于 Wallet 的中国交通卡总门禁 `TransitUtils.L()`，另一个只覆盖旧卡迁移资格 `TransitUtils.K(4/0x40, ...)` 的返回结果。实验开关只能解除对应的客户端判断，不伪造支付 Token、TSM 返回码、银行卡证书、eSE 状态、设备资格或交通卡开通结果。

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

类加载完成后，如果类名为以下任意一个，则立即给该类安装业务 hook：

```text
com.samsung.android.spay.common.util.CountryISOSelector
com.samsung.android.spay.vas.transportcard.utils.TransitUtils
```

已经 hook 的 `Class` 会记录在集合中，避免重复安装。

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
| `spay` | `vas.transportcard.utils.TransitUtils.L()` | before | 实验开关开启时返回 `true` |
| `spay` | `vas.transportcard.utils.TransitUtils.K(int, String)` | before | 仅旧卡迁移开关开启且 mask 为 `4` 或 `0x40` 时返回 `true` |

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

### 实验性交通卡覆盖

设置页提供两个互相独立的开关，默认都关闭。关闭时 Hook 不改变原方法结果。

#### 1. 总门禁 `L()`

Wallet 日志中的 `isTransitSupportedCHN()` 在当前 `5.5.95` 中没有保留可读方法名。实际总门禁是：

```text
com.samsung.android.spay.vas.transportcard.utils.TransitUtils.L(): boolean
```

`L()` 会检查演示功能开关、网络/旧机型条件、TSM 初始化状态和交通卡管理器状态。开关 `Fake isTransitSupportedCHN()` 打开后，模块在该方法执行前返回 `true`。

这一层只负责恢复中国交通卡菜单、Deep Link 和部分 Activity 的入口。它不会让钱包凭空拥有新卡资格。

#### 2. 旧卡迁移掩码 `K()`

实体机上的交通卡页面目前展示的是账号中可迁移的三张旧卡，而不是无卡用户的新开卡资格页。点击琴岛通时，`TransitSupportCardsActivity.G()` 的 `TRANSIFER` 分支依次调用：

```text
TransitUtils.K(4, instanceId)
TransitUtils.K(0x40, instanceId)
```

`K()` 要求 `TransitUtils.t() == 1`，检查 `ro.boot.carrierid`，之后读取该卡 `instanceIdCommon` 对应的整数位掩码。只有 `requestedMask & storedMask != 0` 才返回 `true`。实体机这两个掩码对应的存储位均为 `0`，所以两次调用都返回 `false`，UI 立即进入 `UNABLE_ADD_CARD` 并显示 `transfer_not_support_dialog_descr`。

开关 `Fake transfer eligibility (K masks)` 打开后，`TransitUtils.K(int, String)` 仅在第一个参数为 `4` 或 `0x40` 时返回 `true`。其他 `K()` 调用、网络检测、维护期、eSE、TSM、服务端资格和真实迁移流程都不会被替换。

这里没有直接 hook `isEseChnRegion` 或 `card ext flag`。前者位于 `TransitSupportCardsActivity.onLoadFinished()`，根据 CPLC 后有选择地过滤部分迁移卡；后者只是日志中的扩展卡信息为空，二者都不是点击琴岛通后进入不支持弹窗的直接分支。

开关开启且命中时输出：

```text
SpayRegionFix: TransitUtils.K mask=0x4 -> true (experimental setting)
SpayRegionFix: TransitUtils.K mask=0x40 -> true (experimental setting)
```

#### 设置传递

设置使用只读的本地通道：

```text
SettingsActivity
  -> SharedPreferences(spay_region_fix_settings)
ModuleSettingsProvider(exported, read-only)
  -> 只允许 com.samsung.android.spay / com.samsung.android.spayfw 对应 UID
SpayRegionHook
  -> ContentResolver.call() 读取 fake_transit_supported
  -> ContentResolver.call() 读取 fake_transfer_eligibility
```

没有使用 `XSharedPreferences`，因为高版本 Android 上跨 UID 读取模块私有偏好并不可靠。Provider 不提供写入接口，其他普通应用也无法通过 UID 校验。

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
│       ├── ModuleSettings.java
│       ├── ModuleSettingsProvider.java
│       ├── SettingsActivity.java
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
dist/SpayRegionFix-1.2.0.apk
```

构建脚本会在 `.signing/` 中生成本地调试签名并重复使用，避免每次构建 APK 签名发生变化。`.signing/`、`build/`、`dist/`、APK 和签名材料不会提交到 Git。

## 安装与启用

```powershell
adb install -r .\dist\SpayRegionFix-1.2.0.apk
```

在 LSPosed 中：

1. 启用 `Spay CN Region Fix`。
2. 同时勾选 `com.samsung.android.spay` 和 `com.samsung.android.spayfw`。
3. 建议关闭 CSC Changer 对这两个包的作用域，避免多个模块同时改写相同属性。
4. 强制停止两个应用或重启手机。

安装后可点击模块图标打开设置页。两个交通卡实验开关默认关闭：

- 打开 `Fake isTransitSupportedCHN()` 可恢复交通卡菜单和 Activity 入口。
- 打开 `Fake transfer eligibility (K masks)` 只绕过旧卡迁移列表中的 `K(4/0x40)` 阻断；它不会新增“开新卡”按钮，也不会保证迁移成功。

修改开关后需要重新启动 Wallet，让相关方法重新执行。

```powershell
adb shell am force-stop com.samsung.android.spay
adb shell am force-stop com.samsung.android.spayfw
```

然后重新打开 Samsung Wallet。

## 日志验证

清空日志并过滤模块与地区判断日志：

```powershell
adb logcat -c
adb logcat -v time | Select-String "SpayRegionFix|CountryISOSelector|SpayCommonUtils|TransitUtils|TransitCardMenuFrame"
```

模块成功加载时应出现类似日志：

```text
SpayRegionFix: property hook installed: android.os.SystemProperties
SpayRegionFix: telephony country ISO hook installed
SpayRegionFix: dynamic class loader hooks installed
SpayRegionFix: CountryISOSelector.d -> CN hook installed
SpayRegionFix: CountryISOSelector.b -> Country.CN hook installed
SpayRegionFix: ServiceTypeTable.b EG/EGY -> CN fallback installed
SpayRegionFix: TransitUtils.L hook installed (disabled by default)
SpayRegionFix: TransitUtils.K(int, String) hook installed (disabled by default)
```

修复生效后，Wallet 应显示：

```text
[CountryISOSelector] current country iso = CN
[SpayCommonUtils] current Service Type is CN
[SpayCommonUtils] current Device's region is CN
```

总门禁开关开启并命中后，应出现：

```text
SpayRegionFix: TransitUtils.L -> true (experimental setting)
[TransitCardMenuFrame] TransitCardMenuFrame()
```

点击旧迁移卡时，第二个开关命中后应出现类似日志：

```text
SpayRegionFix: TransitUtils.K mask=0x4 -> true (experimental setting)
[TransitSupportCardsActivity] card type: TRANSIT_CARD_TYPE_JINAN
```

如果只看到 `K` 命中但随后仍失败，说明页面已经越过旧卡迁移标志，新的失败点位于后续 eSE、TSM、服务端或真实迁移流程。

如果动态类 hook 没命中，但 `ServiceTypeTable` fallback 命中，主初始化流程仍可继续，因为最终服务区域已经被修正为 `CN`。

## 实体机结果

在上述实体机上安装并启用模块后：

- Samsung Wallet 可以进入地区初始化后的主界面。
- 基础钱包服务可以使用。
- 地区判断不再是初始化无响应的阻塞点。
- 本次修复没有修改银行卡或交通卡的安全数据。
- 交通卡实验开关关闭时，Wallet 仍输出 `isTransitSupportedCHN:false` 并移除交通卡菜单。
- 打开总门禁开关并重启 Wallet 后，`TransitUtils.L()` 命中并返回 `true`，交通卡入口可以被重建。
- 可以进入 `TransitSupportCardsActivity`，当前页面列出的是账号中可迁移的上海公共交通卡、琴岛通和泉城通等旧卡。
- 点击泉城通时日志为 `TRANSIT_CARD_TYPE_JINAN`，随后 `K(4)` 与 `K(0x40)` 均返回 `false`，触发“不支持迁移”弹窗。
- `K(4/0x40)` 覆盖开关已加入 `1.2.0`，实体机实际迁移结果待验证。
- 本次分析没有迁移已有交通卡，也没有执行真实开卡或付款。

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

### 2. 交通卡入口与旧卡迁移资格是两层检查

实体机日志显示，总门禁关闭时会移除交通卡入口：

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

第一层是 `TransitUtils.L()` 总门禁。`Fake isTransitSupportedCHN()` 在实体机上已验证可以恢复交通卡菜单和 Activity 入口。

第二层发生在 `TransitSupportCardsActivity` 的旧卡迁移列表。点击泉城通时，实际日志为：

```text
[TransitSupportCardsActivity] onItem click pos: 2
[TransitSupportCardsActivity] card type: TRANSIT_CARD_TYPE_JINAN
[TransitUtils] transit card transfer type: 0
[EseController] checkEligibilityforPay, mNumOfDownloadingOrDeleting = 0
[BinaryCheckerUtil] getNeedFToFN [0]
[TransitUtils] card ext flag is empty
Dialog ... TransitSupportCardsActivity.G:134
```

`G()` 对 `TRANSIFER` 分支先调用 `K(4, instanceId)`，失败后再调用 `K(0x40, instanceId)`。两者都返回 `false` 时直接显示 `UNABLE_ADD_CARD`，消息来自 `transfer_not_support_dialog_descr`。

`K()` 不是普通机型白名单。它要求 `TransitUtils.t() == 1`，检查 `ro.boot.carrierid`，读取 `instanceIdCommon` 对应的整数位掩码，最后执行 `requestedMask & storedMask`。本机存储位为 `0`，因此这两个调用必然失败。

已经排除的旁支：

- `[BinaryCheckerUtil] getNeedFToFN [0]` 和当前版本检查均通过。
- `card ext flag is empty` 只表示扩展卡信息为空，不是本次弹窗的直接分支条件。
- `isEseChnRegion false` 位于 `onLoadFinished()`，按 CPLC 后有选择地过滤部分迁移卡；本次三张旧卡仍能显示，说明它不是点击失败的根因。
- 琴岛通 App 自身还会检查设备、服务绑定和服务端资格；本模块只作用于 `spay/spayfw`，不会改变第三方琴岛通 App 的“不支持此机型”判断。

因此 `1.2.0` 新增 `Fake transfer eligibility (K masks)`，只覆盖 `K(4)` 与 `K(0x40)`。绕过这一层后，代码仍会进入 `TransitUtils.N(card, 5, context)` 及后续迁移流程。

结论：

- 总门禁 Hook 解决“没有交通卡入口”这一层，并已在实体机验证。
- `K` Hook 可以继续越过旧卡迁移标志，但是否能真正迁移成功仍取决于维护期、eSE、TSM、服务端授权、卡片状态和真实写卡。
- 如果 `K` 已命中后仍失败，应继续根据新的日志定位下一层，而不应继续无条件伪造所有资格方法。
- 真正稳定开卡通常需要国区系统组件、正确 OMC/CSC、对应 TSM 服务、eSE 设备能力及交通卡服务方资格。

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
| 中国交通卡入口消失 | 总门禁 hook 已实现并验证 | 可以恢复入口和交通卡 Activity |
| 旧卡迁移点击后提示不支持 | `K(4/0x40)` 位掩码均失败 | `1.2.0` 已增加精确覆盖，待实体机验证后续流程 |
| 银行卡 `CA_1199 / 7061` | 缺少 `com.unionpay.tsmservice` | 不能安全解决，需要真实国区 TSM 组件和服务资格 |

本项目的边界是修正错误的地区初始化，并提供可关闭的交通卡总门禁与旧卡迁移掩码实验覆盖。支付卡和交通卡的真实开通仍依赖安全组件、设备证书、卡种元数据、TSM、eSE、厂商签名及服务端授权，不应通过伪造返回码或安全状态绕过。
