# SamsungPayFix

![platform](https://img.shields.io/badge/LSPosed-API%2093-1428A0)
![android](https://img.shields.io/badge/Android-16%2B-3DDC84)
![oneui](https://img.shields.io/badge/One%20UI-8%2B-1428A0)
![license](https://img.shields.io/badge/license-MIT-green)

通过 LSPosed 修正 Samsung Wallet 的服务区域判定，并在客户端层面补齐交通卡链路的
设备身份信息，使外版 Galaxy 设备能够完成中国区初始化。

> **适用性声明**
>
> 本模块面向 **One UI 8 及以上**的外版 Galaxy 设备，不针对单一机型或单一销售区域。
> 它依赖运行期反射定位混淆后的方法，因此**不保证在任意固件、任意 Wallet 版本上可用**；
> Wallet 升级后方法名变化会导致部分或全部 hook 失效。请先阅读[兼容性](#兼容性)与
> [已知限制](#已知限制)后再安装。

## 功能

| 能力 | 说明 | 默认 |
| --- | --- | --- |
| 服务区域修正 | 将地区判定统一为 `CN`，解除 Wallet 初始化阻塞 | 启用 |
| 交通卡入口恢复 | 覆盖 `TransitUtils.L()`，恢复交通卡菜单与 Deep Link | 启用 |
| 旧卡迁移放行 | 覆盖 `K(4 / 0x40)` 迁移掩码检查 | 启用 |
| 设备型号码伪装 | 四条通道：RTSM 初始化参数、请求头、`Build.MODEL`、`ro.product.*` | 启用 |
| 门卡入口 | `isDummyKeySupportedCHN()` 置真 | 启用 |
| eSE 返回码改写 | 将 SKMS 的 `90202009` 改写为成功码（仅供诊断） | 启用 |
| SKMS 身份伪装 | 在 SKMS 进程内同步设备型号/属性 | 关闭 |
| 失败卡片清理 | 下载失败后自动 `deleteAMSD`，并取消未完成订单 | 关闭 |
| 请求观测 | 打印 RTSM 请求头、请求体与 CIF 响应 | 关闭 |

## 兼容性

| 维度 | 状态 |
| --- | --- |
| 系统 | One UI 8 / Android 16 及以上 |
| 设备 | 外版 Galaxy，需已 root 并启用 LSPosed |
| Wallet | 已在 `5.5.95`（Framework `16.5.79`）验证；其他版本未验证 |
| 作用域 | `com.samsung.android.spay`、`com.samsung.android.spayfw`、`com.samsung.android.samsungpay.gear`，可选 `com.skms.android.agent` |

模块加载时会逐项打印 `hook installed` / `hook NOT installed`。出现 `NOT installed`
表示该版本的方法签名已变化，对应功能不可用——这属于预期内的版本差异，不是安装失败。

## 工作原理

模块只做两件事：

1. **修正地区判定**。Wallet 的服务区域由 `CountryISOSelector`、`ServiceTypeTable`、
   运营商 ISO 与系统属性共同决定，外版固件常出现「服务类型 `CN`、地区 `US`」的冲突，
   导致 GLD 服务地址请求返回空。模块把这些判定统一到 `CN`。
2. **补齐设备身份**。交通卡的 RTSM 准入会校验型号。模块在四条通道上同步覆盖，
   使服务端看到的是所选国行型号。

模块不修改 eSE、不伪造证书、不生成服务端资格。交通卡能否真正下发，最终由发卡方
与三星 SPTSM 服务端决定；相关链路的完整分析见
[OneUI_Wallet_Reverse](https://github.com/TGP258/OneUI_Wallet_Reverse)。

## 安装

前置条件：已 root、已安装并启用 LSPosed、已安装 Samsung Wallet。

```bash
# 1. 安装
adb install -r SamsungPayFix-2.3.1.apk

# 2. 在 LSPosed 中启用模块，勾选作用域：
#    com.samsung.android.spay
#    com.samsung.android.spayfw
#    com.samsung.android.samsungpay.gear

# 3. 强制停止钱包后重新打开
adb shell am force-stop com.samsung.android.spay
```

首次启动会在 LSPosed 日志中出现下列条目：

```text
SpayRegionFix: property hook installed: android.os.SystemProperties (2 overloads)
SpayRegionFix: CountryISOSelector.d -> CN hook installed (1 methods)
SpayRegionFix: TransitUtils.L hook installed
SpayRegionFix: RTSM header hook installed
```

## 使用

### 型号选择

首页提供国行型号预设（S23 / S23+ / S23 Ultra / S24 系列 / S25 系列），产品码按
`型号 + ZKDCHC` 自动派生，也可手动指定。选择与实体设备代际接近的型号即可，
无需与真实机型一致。

### 开关

| 开关 | 设置键 | 用途 |
| --- | --- | --- |
| 交通卡入口 | `fake_transit_supported` | 覆盖总门禁 |
| 旧卡迁移 | `fake_transfer_eligibility` | 覆盖迁移掩码 |
| 设备型号伪装 | `fake_transit_device_identity` | 四条身份通道 |
| 门卡入口 | `fake_doorkey` | 门卡特性位 |
| eSE 返回码 | `fake_ese` | 改写 `90202009` |
| SKMS 身份伪装 | `fake_skms_identity` | SKMS 进程内同步属性 |
| 失败卡片清理 | `purge_failed_cards` | 自动 `deleteAMSD` + 取消订单 |
| 请求观测 | `probe_http_body` | 打印请求体与响应 |

修改后需强制停止并重启 Wallet 生效。日志标签为 `SpayRegionFix`：

```bash
adb logcat -c && adb logcat -v time | grep SpayRegionFix
```

## 实机测试

测试设备：`SM-S911B`（`dm1q`，埃及销售代码 `EGY`），Android 17 / One UI 8，
Wallet `5.5.95`，Framework `16.5.79`。

### 结果

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| Wallet 初始化 | 通过 | 地区冲突解除，可进入主界面 |
| 地区判定 | 通过 | `current Device's region is CN` |
| 交通卡入口 | 通过 | `TransitUtils.L -> true` |
| 琴岛通（青岛） | 下卡成功 | 模拟刷卡可用；清除钱包数据后余额与卡状态自动找回 |
| 北京市政一卡通 | 下卡成功 | 由手表端备份迁移 |
| 上海公共交通卡 | 失败 | `putKeyARACIns` → `SPTSM3N2005 session generate failed` |
| 泉城通（济南） | 失败 | 同上，服务端 `SPTSM3N2005` |
| 银行卡实名认证 | 失败 | 银联 TSM `1000111207`（安全载体型号不支持） |
| 智能门卡 | 未通过 | 仅入口可显示，无法完成卡片复制；写卡流程未验证通过 |

### 下卡结果差异的来源

在相同设备与相同账号条件下，各交通卡的最终表现并不一致。比对 dex 中的发卡方实现后，
差异集中在「下卡流程是否需要服务端为当前 eSE 生成会话密钥」这一环节：

- 琴岛通、北京市政一卡通：卡片与 eSE 的密钥关系已建立，或经 app2app 预发卡完成下发，
  流程中不涉及安全域重建；本机实测下卡成功、模拟刷卡可用。
- 上海公共交通卡、泉城通：由发卡方经三星 SPTSM 下发，流程包含
  `createAMSD` 与 `putKeyARACIns` 两步。执行至密钥注入时，服务端返回
  `SPTSM3N2005`（`session generate failed`），且该次响应未携带任何 APDU 指令，
  表明会话在服务端侧即未建立，客户端尚未触及芯片。

据此，当前可判断客户端侧的入口、迁移与身份四通道已不构成阻塞；剩余限制位于服务端
的密钥材料覆盖范围，不再由客户端行为决定。

完整证据链与代码级对照见逆向库的
[eSE 链路](https://github.com/TGP258/OneUI_Wallet_Reverse/blob/main/docs/04-ese-chain.md)
与[架构](https://github.com/TGP258/OneUI_Wallet_Reverse/blob/main/docs/01-architecture.md)。

## 故障排查

| 现象 | 排查方向 |
| --- | --- |
| 初始化页面点击无响应 | 检查地区相关 hook 是否 `installed`；查看 `SpayCommonUtils` 日志 |
| 交通卡菜单消失 | `fake_transit_supported` 未启用或 hook 未命中 |
| 点击卡片提示不支持迁移 | `fake_transfer_eligibility` 未启用 |
| 仍报 `access control failed:SM-S911B` | 请求未走到已 hook 的请求头构造点，或由未纳入作用域的进程发出 |
| 卡面图片加载失败 | 网络/DNS 问题，非模块行为 |
| 修改设置后无变化 | 未强制停止 Wallet |

详细复现步骤见 [REPRODUCE.md](REPRODUCE.md)。

## 项目结构

```text
.
├── AndroidManifest.xml
├── LICENSE                      MIT
├── assets/xposed_init
├── res/
│   ├── mipmap-anydpi-v26/        自适应图标（前景/背景分层）
│   ├── mipmap-*dpi/              各密度图标
│   └── values/{arrays,colors}.xml
├── src/com/ealina/spayregionfix/
│   ├── SpayRegionHook.java       hook 入口
│   ├── ModuleSettings.java       设置读写与默认值
│   ├── ModuleSettingsProvider.java  跨进程设置读取
│   ├── ThemedActivity.java       主题基类
│   ├── SettingsActivity.java     主界面
│   └── DeveloperActivity.java    开发者选项
└── build.ps1
```

设置通过 `content://com.ealina.spayregionfix.settings` 传递给各进程，Provider 仅允许
Wallet 相关 UID 读取。

## 构建

需要 JDK 17（`d8` 要求 class 55）与 Android SDK Build-Tools。

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
.\build.ps1
```

产物：`dist/SamsungPayFix-<version>.apk`。签名使用 `.signing/` 下的调试密钥，
覆盖安装需保持一致，否则请先卸载旧版本。

## 已知限制

- 依赖混淆方法名，Wallet 升级后可能失效，需要重新定位签名。
- 无法让服务端为外版 eSE 生成会话密钥，因此经 SPTSM 下发的卡种仍然无法开通。
- 无法绕过银联 TSM 的安全载体型号白名单。
- 服务端订单删除后，钱包本地卡片条目仍会显示，需重新同步才会刷新。
- 仅供个人设备使用，不构成任何支付或发卡保证。

## 相关项目

- [OneUI_Wallet_Reverse](https://github.com/TGP258/OneUI_Wallet_Reverse)：三星钱包
  逆向分析记录，包含本模块所依据的全部结论、端点表与工具。

## 免责声明

本项目仅用于自有设备的互操作性与故障诊断。不得用于伪造支付凭证、规避发卡方风控
或侵犯他人账户。因使用本模块导致的设备异常、卡片状态变化或服务受限，由使用者自行承担。

## 许可

本项目以 MIT License 发布，完整条款见 [LICENSE](LICENSE)。可自由使用、修改、合并、
分发与再许可，仅需保留版权声明与许可声明；软件按「现状」提供，不含任何担保。

```text
Copyright (c) 2026 TGP258

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, subject to inclusion of the above copyright notice
and this permission notice in all copies or substantial portions of the
Software.
```
