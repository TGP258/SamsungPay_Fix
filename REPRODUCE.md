# SpayRegionFix 复现指南（2026-11-22 备份版）

> 目标：在任意符合条件的Samsung 手机上，复现"国行三星钱包交通卡"功能。
> 本文档汇总全部思路、方法、配置与已知问题。技术细节见 `README.md`（2.1–2.15 节）。

---

## 0. 当前成果（2026-11-22 实测）

| 功能 | 状态 | 说明 |
| --- | --- | --- |
| 国行钱包界面（交通卡入口等） | ✅ | TransitUtils.L 重建入口 |
| **琴岛通（青岛）下卡** | ✅ **成功** | 正常下卡、正常模拟刷卡 |
| 上海公共交通卡下卡 | ⚠️ 有问题 | 仍无法正常下载（待排查，错误点未见） |
| 泉城通（济南）下卡 | ❌ | `SPTSM3N2005 session generate failed`，见 README 2.15 |
| 旧卡迁移（3010） | ✅ 已修 | "Can't find useable device type" 彻底消失 |
| 智能门卡入口 | ✅ 已修 | 入口出现；NFC 模式检查待实测 |
| 银行卡银联实名认证 | ⚠️ 待修 | 人脸识别"不通过"但**不弹人脸界面**（后续修复点） |

---

## 1. 原理概述（为什么能成 / 卡在哪）

三星钱包按 **四条通道** 识别设备身份，缺一不可：

1. **系统属性** `ro.product.model` 系列 → 模块用 `SystemProperties` hook 覆盖；
2. **`ril.product_code`** → 请求头 `x-smps-model-detail-id`，覆盖为 `SM-S9110ZKDCHC`；
3. **`android.os.Build.MODEL` 静态字段** → URL 查询参数 `modelName=`（wallet-enabler /
   managers / initialization）与 `x-smps-model-id`。⚠️ 此通道必须用
   `Instrumentation.callApplicationOnCreate` 的 before 钩子尽早改（`CommonSdkUtils.d()`
   首次调用即缓存，晚了就无效——这是此前所有实验"无效"的真正原因）；
4. **SKMS 进程的 `Build.MODEL`** → SKMS 后端按 `deviceModel` 决定是否下发 eSE 访问
   白名单 `encryptedAllowList`。机型不被认 → 无白名单 → `90202009`（芯片其实打得开）。

四条通道全部一致后：3010 消失、eSE 会话真实打通、**交通卡可下卡**。
剩余失败（泉城通）在服务端-SE 密钥层（`[R-SDK] session generate failed`），客户端无解。

---

## 2. 环境要求

- 设备：三星 Galaxy（本项目用 SM-S911B / OneUI / Android 13+），**国行机型码伪装目标
  为 SM-S9110**（S911B 的国行对应）；其他机型需改 `TARGET_MODEL`
  （`SpayRegionHook.java` 约 130 行）与 `DEFAULT_PRODUCT_CODE`（约 28 行）。
- Root：KernelSU/Magisk 任一（用于装 LSPosed）。
- LSPosed（Zygisk 版）。
- 三星钱包 5.5.95（实测版本；其他版本需重验 hook 点）。
- Samsung 账号已登录，地区/网络正常。
- **勿重启手机**：若用临时 root，重启后 LSPosed 失效需要重新授权。

---

## 3. 构建

```powershell
# Windows PowerShell（需要 JDK17 + Android SDK）
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
.\build.ps1
# 产物: dist\SpayRegionFix-1.9.0.apk
```

- 依赖：Xposed API 82（Gradle 缓存自动取）、build-tools 36.0.0。
- 签名：`.signing/debug.keystore`（备份包里已含，保持跨版本签名一致）。

## 4. 安装与激活

1. `adb install -r dist\SpayRegionFix-1.9.0.apk`
2. LSPosed → 模块 → 启用 SpayRegionFix，**作用域勾 4 个包**（缺一不可）：
   - `com.samsung.android.spay`（钱包）
   - `com.samsung.android.spayfw`（钱包框架）
   - `com.skms.android.agent`（SKMS，白名单关键）
   - `com.samsung.android.ese`（SamsungSEAgent，可选，仅探测用）
3. **force-stop 钱包与 SKMS 后重开**（`am force-stop` 即可，不要重启手机）：
   ```
   adb shell am force-stop com.samsung.android.spay
   adb shell am force-stop com.skms.android.agent
   ```

## 5. 开关配置（模块设置页）

设置入口：启动 `com.ealina.spayregionfix/.SettingsActivity`。

| 开关 / 输入项 | 推荐值 | 作用 |
| --- | --- | --- |
| Restore China transit entry | **ON** | 重建交通卡菜单/入口 |
| Fake transfer eligibility | ON | 旧卡迁移资格 K 掩码放行 |
| Log eSE APDU traffic | 按需 | SKMS→SE APDU 明文（排障用） |
| Skip eSE session check | OFF | 保持真实会话（已不需要伪造） |
| Enable smart door card | ON | 门卡入口 |
| Log door card support decision | 按需 | 门卡判定探针 |
| **Spoof device model as SM-S9110** | **ON** | 核心开关（属性+Build.MODEL+RTSM） |
| Spoof eSE result code | **OFF** | 会话已真实打通，不再需要 |
| **Spoof device identity in SKMS process** | **ON** | ⭐ 关键：让 SKMS 后端下发白名单 |
| Probe HTTP requests | 按需 | Volley 出口 URL+头（验证用，限 8 条） |
| Log RTSM request details | 按需 | x-sptsm-* 头与请求体 |
| Delete stale server-side SSD | OFF | 失败后清理服务端 SSD（排障用） |
| `ril.product_code` 输入框 | 留空 | 默认 SM-S9110ZKDCHC |
| `Build.MODEL` 输入框 | 留空 | 默认 SM-S9110 |

## 6. 验证清单（确认伪装生效）

打开 Probe HTTP 开关 → 重启钱包 → logcat 抓 `SpayRegionFix` 标签，应看到：

```
queue url=...wallet-enabler?modelName=SM-S9110...
headers={x-smps-model-detail-id=SM-S9110ZKDCHC, x-smps-sales-cd=CHC, ...}
Build.MODEL -> SM-S9110        ← 早于任何 wallet 业务日志
early Build.MODEL hook installed
```

再确认 SKMS 不再报 90202009：

```
adb logcat -d | grep SKMSAgent | grep -E "90202009|encryptedAllowList"
# 无输出 = eSE 层健康
```

## 7. 已知问题与后续修复点

1. **琴岛通（青岛）**：✅ 完全可用（下卡+刷卡模拟均正常）。
2. **上海公共交通卡**：⚠️ 无法正常下载（具体错误点待抓日志定位）。
3. **泉城通（济南）**：`createSSD` 成功但 `putKeyARACIns` 服务端
   `SPTSM3N2005 session generate failed`（commands 为空、0 APDU）。
   定性：服务端无该 eSE 的会话密钥材料，客户端无解。
   注：琴岛通能成说明链路整体通，上海/济南的失败可能是**发卡方 TSM 差异**
   （不同城市卡走不同 TSM/密钥体系），逐城排查。
4. **银行卡银联实名认证**：提示"人脸识别不通过"，但**不弹人脸识别界面**。
   疑似钱包按机型/渠道跳过了人脸 SDK 拉起，或认证回调被吞。待排查
   （方向：hook 人脸 SDK 的调用入口与结果回调，定位是谁返回了"不通过"）。
5. **SamsungSEAgent**：独立 eSE 服务，钱包不使用；探测按钮仅研究用。

## 8. 方法论（排障思路，供后续同类问题参考）

自外向内的五层探针链，每层都能独立验证：

```
① Volley RequestQueue.add()   → 最终 URL + 请求头（身份四通道的出口验证）
② RTSM 请求体/响应            → TSM 会话步骤（createSSD/putKey/删除）
③ SKMSAgent jobExecutor       → eSE 会话与白名单（90202009 定位点）
④ SEC_ESE SPI open/close      → 芯片物理通道（区分"芯片拒绝"vs"agent 拒绝"）
⑤ RTsmIface APDU 明文         → SE 指令级对话
```

经验法则：
- 客户端"改了没用"先怀疑**缓存**（Build.MODEL 静态字段就是例子），再怀疑改晚了；
- 服务端报错先分清是**拒绝你**（身份）还是**自己做不了**（session generate）；
- 每个探针开关默认关、按需开，避免高频日志拖慢钱包。

## 9. 文件索引

| 文件 | 内容 |
| --- | --- |
| `src/com/ealina/spayregionfix/SpayRegionHook.java` | 全部 hook 逻辑（身份/RTSM/SKMS/门卡/探针） |
| `src/com/ealina/spayregionfix/SettingsActivity.java` | 设置页（开关+输入框+SEAgent 探测按钮） |
| `src/com/ealina/spayregionfix/ModuleSettings.java` | 设置项 key 与默认值 |
| `README.md` | 2.1–2.15 完整技术记录 |
| `.workbuddy/memory/` | 按日工作日志 |
| `backup/SpayRegionFix-backup-20261122.zip` | 本备份（源码+APK+签名+文档） |
