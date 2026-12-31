# 如何核对验收记录

记录对应 [0.1.0 的交付报告](../交付与验收.md)。全部使用模拟器、合成数据和静态样本，不含荣耀真机结果。新的实验请保留在 `work/reports/`，方便和本次结果对照。

在仓库根目录运行下列命令。只需 Python 3.12 标准库，无需解包固件、连接设备或下载依赖。

```sh
python tools/acceptance.py
python tools/performance.py --summarize reports/verification/performance-standard.json
python tools/performance.py --summarize reports/verification/performance-local.json
```

第一条会核对源文件指纹、源端复核步骤、构建记录、测试所用包、显示变更与恢复，并从逐帧记录重算性能摘要。它能发现记录之间的不一致。它不会重新执行原件分析、验签、重新生成 APK 或在手机上测试。实际重跑见[接手指南](../接手指南.md)。

| 记录 | 如何读取 |
|---|---|
| [verified-snapshot.json](verified-snapshot.json) 与 [verified-build.json](verified-build.json) | 新目录中的完整原件复核与离线构建。列明参与指纹的文件数、指纹、命令和耗时。命令省略了 `python tools/` 和脚本后缀 `.py`。 |
| [verified-first-build.json](verified-first-build.json) | 空缓存工作目录的首次联网构建，不需固件，只构建标准主包和通知样例。 |
| [control-ports.tsv](control-ports.tsv) | 快捷开关及卡片的 27 项源端与宿主对应关系。现场能否使用取决于设备能力和权限。 |
| [audit.json](audit.json) 与 [audit-rebuild.json](audit-rebuild.json) | 本机三份直接构建与干净目录独立签名的三份重建。对比 `dex`、`assets`、`scope` 和权限。不同签名的 `signerSha256`、`sha256` 不同。 |
| [标准](audit-standard-gradle.json)、[私用图形](audit-local-gradle.json)、[样例](audit-samples-gradle.json)的 Gradle 审核 | Gradle debug 版本的包边界与签名。模拟器验收使用直接构建。 |
| [Android 13 预览补测](preview-api33.json) | 专用模拟器以实际点击、拖动和输入操作两个应用。保存各步界面中核对过的标签及禁用状态。测试前后核对这两个应用包，不使用注入框架或测试 APK。此项为补充记录，未纳入自动复算。 |
| [通知样例](lab-samples.json) | 拒绝与授权两次实测、测试结束时的残留数及权限恢复。 |
| 常规 [标准](lab-standard-standard.json) / [私用](lab-standard-local.json)，模板 [标准](lab-templates-standard.json) / [私用](lab-templates-local.json)，时钟 [标准](lab-clock-standard.json) / [私用](lab-clock-local.json) | 仪器测试输出中的 `checks` 是断言次数。`elapsed_ms` 是 15 分钟实测及退出检查总耗时。`idle_updates` 是超时后观察到的秒钟更新。 |
| 显示 [标准](ui-matrix-standard.json) / [私用](ui-matrix-local.json) | `cases` 逐配置保存输入和观测，`transitions` 记录对比度、旋转和分屏，`restored` 记录测试环境恢复。 |
| 窗口性能 [标准](performance-standard.json) / [私用](performance-local.json) | `metrics` 按顺序定义帧数组各列，单位为纳秒。`samples` 保存每轮输入、帧记录和资源状态。`summary` 是重算可得的汇总。A 为合成基线，B 为同窗口启用视图适配。 |

`installedPairVerified` 记录测试前后在机的应用和测试包都与本地预期的 SHA-256 匹配。仅提供指纹与结果，不提供密钥。涉及安全、权限与可达性的[设备核对与撤回](../接手指南.md#设备核对与撤回)仍需由作者完成。
