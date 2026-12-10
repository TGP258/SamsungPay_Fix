# SamsungPayFix 复现指南

> 目标：在符合条件的 Samsung 设备上复现国行三星钱包的交通卡功能，并记录各发行渠道
> 的可下卡边界与已知限制。完整技术细节见 `README.md`。

---

## 0. 当前成果（2026-11-22 实测）

| 功能 | 状态 | 说明 |
| --- | --- | --- |
| 国行钱包界面（交通卡入口等） | 已实现 | `TransitUtils.L` 重建入口 |
| 琴岛通（青岛）下卡 | 成功 | 正常下卡、模拟刷卡可用 |
| 上海公共交通卡下卡 | 失败 | 无法下载，`putKeyARACIns` 会话生成失败 |
| 泉城通（济南）下卡 | 失败 | `SPTSM3N2005 session generate failed`，见 README 2.15 |
| 旧卡迁移（3010） | 已修复 | `Can't find useable device type` 不再出现 |
| 智能门卡 | 未通过 | 入口已恢复，无法完成卡片复制；写卡流程未验证通过 |
| 银行卡银联实名认证 | 未解决 | 返回实名认证失败，人脸界面未拉起（见 README 2.17） |

---

## 1. 原理概述

三星钱包通过四条通道识别设备身份，四条必须一致：

1. **系统属性** `ro.product.model` 系列：由 `SystemProperties` hook 覆盖；
2. **`ril.product_code`**：即请求头 `x-smps-model-detail-id`，覆盖为 `SM-S9110ZKDCHC`；
3. **`android.os.Build.MODEL` 静态字段**：影响 URL 查询参数 `modelName=`
   （wallet-enabler / managers / initialization）与 `x-smps-model-id`。
   该通道必须在 `Instrumentation.callApplicationOnCreate` 的 before 阶段尽早覆盖，
   因 `CommonSdkUtils.d()` 首次调用即缓存结果，覆盖过晚无效；
4. **SKMS 进程的 `Build.MODEL`**：SKMS 后端依据 `deviceModel` 决定是否下发 eSE
   访问白名单 `encryptedAllowList`。机型不被识别则无白名单，返回 `90202009`。

四条通道一致后，3010 错误消失、eSE 会话真实建立、交通卡可下卡。剩余失败（泉城通、
上海通）位于服务端与 SE 的会话密钥层，客户端无法解决。

---

## 2. 环境要求

- 设备：Samsung Galaxy（本项目以 SM-S911B / OneUI / Android 13+ 为准），
  国行机型码伪装目标为 SM-S9110（S911B 的国行对应）。
- Root：KernelSU 或 Magisk（用于安装 LSPosed）。
- 框架：LSPosed（Zygisk 版）。
- Samsung Wallet 5.5.95（实测版本；其他版本需重新验证 hook 点）。
- Samsung 账号已登录，网络与地区正常。
- 使用临时 root 时不要重启设备，否则 LSPosed 失效需重新授权。

---

## 3. 构建

```powershell
# Windows PowerShell（需要 JDK17 + Android SDK）
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
.\build.ps1
# 产物: dist\SamsungPayFix-2.2.0.apk
```

- 依赖：Xposed API 82（由 Gradle 缓存自动获取）、build-tools 36.0.0。
- 签名：`.signing/debug.keystore`（保持跨版本签名一致）。

## 4. 安装与激活

1. `adb install -r dist\SamsungPayFix-2.2.0.apk`
2. LSPosed → 模块 → 启用 SamsungPayFix，作用域勾选以下包：
   - `com.samsung.android.spay`（钱包）
   - `com.samsung.android.spayfw`（钱包框架）
   - `com.samsung.android.samsungpay.gear`
   - `com.skms.android.agent`（SKMS，eSE 白名单关键）
   - `com.samsung.android.ese`（SamsungSEAgent，可选，仅探测用）
3. 强制停止钱包与 SKMS 后重新打开（使用 `am force-stop`，无需重启设备）：
   ```
   adb shell am force-stop com.samsung.android.spay
   adb shell am force-stop com.skms.android.agent
   ```

## 5. 开关配置（模块设置页）

设置入口：启动 `com.ealina.spayregionfix/.SettingsActivity`。

| 开关 / 输入项 | 推荐值 | 作用 |
| --- | --- | --- |
| 交通卡入口重建 | 开 | 重建交通卡菜单与入口 |
| 设备型号伪装 | 开 | 覆盖系统属性、Build.MODEL 与 RTSM 请求头 |
| 旧卡迁移资格 | 开 | 放行迁移列表的 K 掩码资格 |
| 智能门卡入口 | 开 | 重建门卡入口 |
| eSE 会话穿透 | 开 | 将 90202009 改写为成功，穿透 SKMS 层 |
| 失败卡片清理 | 关 | 下载失败时执行 deleteAMSD 并取消未完成订单 |
| 设备型号输入框 | 留空 | 默认 SM-S9110 |
| 产品码输入框 | 留空 | 默认 SM-S9110ZKDCHC |

开发者选项页包含 eSE APDU 探针、请求头覆盖、SamsungSEAgent 枚举等调试项，默认关闭。

## 6. 验证清单

打开 HTTP 探针开关 → 重启钱包 → 通过 logcat 抓 `SpayRegionFix` 标签，应出现：

```
queue url=...wallet-enabler?modelName=SM-S9110...
headers={x-smps-model-detail-id=SM-S9110ZKDCHC, x-smps-sales-cd=CHC, ...}
Build.MODEL -> SM-S9110
```

再确认 SKMS 不再返回 90202009：

```
adb logcat -d | grep SKMSAgent | grep -E "90202009|encryptedAllowList"
# 无输出表示 eSE 层健康
```

## 7. 已知问题

1. 琴岛通（青岛）：完全可用，下卡与模拟刷卡均正常。
2. 上海公共交通卡：无法下载，`putKeyARACIns` 会话生成失败。
3. 泉城通（济南）：`createSSD` 通过，但 `putKeyARACIns` 返回
   `SPTSM3N2005 session generate failed`（commands 为空、0 APDU）。
   定性为服务端缺少该 eSE 的会话密钥材料，客户端无解。
   琴岛通可下卡说明链路整体可用；上海与泉城通经三星 SPTSM 下发，需现场生成会话
   密钥，而外版 eSE 不在其密钥覆盖范围。
4. 银行卡银联实名认证：返回实名认证失败且人脸界面未拉起，根因为银联 TSM 安全载体
   型号白名单拒绝（见 README 2.17）。
5. SamsungSEAgent：独立 eSE 服务，钱包不直接使用，枚举按钮仅用于研究。

## 8. 排障方法论

自外向内的五层探针链，每层均可独立验证：

```
① Volley RequestQueue.add()   最终 URL 与请求头（身份四通道出口验证）
② RTSM 请求体/响应            TSM 会话步骤（createSSD/putKey/删除）
③ SKMSAgent jobExecutor       eSE 会话与白名单（90202009 定位点）
④ SEC_ESE SPI open/close      芯片物理通道（区分芯片拒绝与 agent 拒绝）
⑤ RTsmIface APDU 明文         SE 指令级交互
```

排查要点：
- 客户端修改不生效时，优先排查缓存（如 Build.MODEL 静态字段）与覆盖时机；
- 服务端报错需区分是拒绝身份，还是服务端自身无法完成（如 session generate）；
- 探针开关默认关闭、按需开启，避免高频日志拖慢钱包。

## 9. 文件索引

| 文件 | 内容 |
| --- | --- |
| `src/com/ealina/spayregionfix/SpayRegionHook.java` | 全部 hook 逻辑（身份/RTSM/SKMS/门卡/探针） |
| `src/com/ealina/spayregionfix/SettingsActivity.java` | 主配置页 |
| `src/com/ealina/spayregionfix/DeveloperActivity.java` | 开发者选项页 |
| `src/com/ealina/spayregionfix/ThemedActivity.java` | 主题基类 |
| `src/com/ealina/spayregionfix/ModuleSettings.java` | 设置项 key 与默认值 |
| `README.md` | 完整技术记录 |
| `.workbuddy/memory/` | 按日工作日志 |
