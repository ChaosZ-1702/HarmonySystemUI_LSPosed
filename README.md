# HarmonySystemUI_LSPosed

将 HarmonyOS 7 的状态栏、通知中心和控制中心逻辑移植到 MagicOS 11。重点包括图标合成、布局与间距、面板手势、快捷开关、通知分组和交互反馈。

**0.1.0 开发版 · 可构建，待作者真机验收。** 主应用包含可独立体验的示例界面和限定版本的 LSPosed 模块。标准版无需下载系统原件。真实系统中的修改沿用荣耀原有的窗口、权限、控件和动作回执。预览使用合成数据，不能证明模块已在手机中加载。

| 想做什么 | 从哪里开始 |
|---|---|
| 浏览现有结果 | [交付与验收](reports/交付与验收.md) · [设备核对与撤回](reports/接手指南.md#设备核对与撤回) · [作者验收表](reports/接手指南.md#真机验收记录模板) |
| 开发、复现或提交测试结果 | [接手指南](reports/接手指南.md) · [通知样例](reports/通知样例与验证.md) |
| 复查行为依据和取舍 | [接入与回放](reports/接入与回放.md) · [三块界面](reports/界面规则与宿主差异.md) · [材质与动效](reports/材质与动效.md) |
| 阅读独立复审与后续改动 | [独立复审原文](reports/独立复审.md) · [三项改动和保留问题](reports/复审后处理.md) |
| 查具体条件和接口 | [逐项行为表](reports/behavior.tsv) · [宿主签名表](reports/host-contract.tsv) |

## 应用内预览

下图取自标准版应用在 Android API 37 模拟器中的同一次操作。网络、媒体、设备、姓名和通知均为示例数据。实际系统仍需作者在目标机上核查。

| 状态栏和下拉入口 | 左侧下拉 | 右侧下拉 |
|---|---|---|
| <img src="reports/preview/standard-home.png" alt="双卡和无线网络示例" width="260"> | <img src="reports/preview/standard-notices.png" alt="通知中心及分组示例" width="260"> | <img src="reports/preview/standard-controls.png" alt="控制中心及滑块示例" width="260"> |

## 快速开始

使用包含本实现的分支，在仓库根目录执行。复算随代码提供的验收记录只需 Python 3.12 标准库。再安装 JDK 17 即可运行规则测试。

```sh
python tools/acceptance.py
python tools/verify.py
```

构建另需 Android SDK Platform 37 和 Build Tools 36.0.0。设置 `JAVA_HOME`、`ANDROID_HOME`。在 Windows 运行下列命令，macOS 或 Linux 换用 `./gradlew`。

```powershell
.\gradlew.bat :app:assembleDebug :samples:assembleDebug
```

- `app/build/outputs/apk/debug/app-debug.apk` 是主应用。在 Android 13 及以上点「体验界面」，从左、右下拉或使用页面按钮。可切换网络和锁屏样例、调整开关顺序、回复虚构消息。预览不会改变系统开关或发送消息。
- `samples/build/outputs/apk/debug/samples-debug.apk` 供独立验证 Android 通知服务，按需使用。主应用没有发送通知或网络权限。
- 系统接入只面向荣耀 PTP-AN10，MagicOS 11.0.0.125(C00E125R102P1)，SDK 37，SystemUI 17.0.0.1。总开关和四个组件默认关闭。没有匹配版本、作用域或框架能力时保留原界面。

**作者上机前请读[撤回步骤](reports/接手指南.md#设备核对与撤回)。** 真机安装、重启及故障测试须有设备方单独授权。原件 Release 仅供离线研究，请勿刷入或替换系统应用。

## 原始研究材料

- [详细移植计划及验收矩阵](reports/HarmonyOS7状态栏与通控中心移植计划.md)
- [SceneBoard 与状态栏研究记录](reports/研究记录.md) · [前期资料检查](reports/状态栏与通控中心移植资料.md)
- [系统原件 Release](https://github.com/ChaosZ-1702/HarmonySystemUI_LSPosed/releases/tag/snapshot-20261231) · [完整清单](snapshot/inventory.tsv) · [未找到的候选路径](snapshot/unavailable.tsv)
- [ABC 记录](reports/ark-records.tsv) · [资源表](reports/resources.tsv) · [Symbol 字形映射](reports/symbols.tsv) · [方法引用](reports/references.tsv)

## 恢复研究用原件（可选）

需要 Git、Python 3.9 或更高版本和约 2 GiB 可用空间。恢复步骤只使用 Python 标准库，无需 ADB、原手机或 Git LFS。GitHub 的 Source code 压缩包只包含 Git 文件。已有工作副本可直接执行最后一行。

```sh
git clone https://github.com/ChaosZ-1702/HarmonySystemUI_LSPosed.git
cd HarmonySystemUI_LSPosed
python3 tools/restore.py --crc
```

脚本从固定版本 `snapshot-20261231` 下载两份原件包，核对每个归档的 SHA-256，按清单恢复 504 个路径，再核对逐文件 SHA-256 和 103 个 ZIP 类包的 CRC。已有目录仅复核，遇到差异停止，不覆盖本地更改。清单中 17 项是相同内容的其他路径，因此共有 487 份不同内容。两份归档合计约 484 MiB，恢复后约 1 GiB。

| 目录 | 来源 | 主要入口 |
|---|---|---|
| `firmware/ohos/` | Pura 70 Pro 7.0.0.107 SP8，Droidmony 展开镜像 | `system/app/SceneBoard/`、`system/app/SystemResources/`、`system/fonts/`、`sys_prod/` |
| `firmware/honor/` | PTP-AN10 11.0.0.125(C00E125R102P1)，SDK 37 | `system/priv-app/SystemUI/SystemUI.apk`、`system/framework/`、`product_h/` |
| `reports/`、`preview/` | 已生成的研究索引与图层示意 | `ark-records.tsv` 中查找组件，按包名和偏移回到原件 |
| `work/` | 可再生的本地工作目录 | 运行下方工具后生成，不提交 |

只取一端可用 `--side ohos` 或 `--side honor`。若已手动下载 Release 附件，使用 `python3 tools/restore.py --archives /path/to/downloads --crc`。离线复核用 `python3 tools/restore.py --verify --crc`。Windows 可用 `py -3` 替代 `python3`。

## 重建鸿蒙索引与预览（可选）

以下流程使用 Python 3.12 验证，依赖见 [requirements.txt](requirements.txt)。先恢复 `ohos` 原件，再在仓库根目录依次执行下列命令。

```sh
python3.12 -m venv .venv
.venv/bin/python -m pip install -r requirements.txt
.venv/bin/python tools/packages.py
.venv/bin/python tools/ark.py
.venv/bin/python tools/evidence.py
.venv/bin/python tools/icons.py
```

结果位于 `work/reports/`、`work/extracted/`、`work/decompiled/`、`work/assets/statusbar/`。`ark.py` 按组件和资源引用筛选方法，输出的 `.asm` 仅覆盖部分指令。查不到某项时请回查原包 `ets/modules.abc`。索引、指令、运行分支和实机验证分别记录。预览使用示意色，未代表实机渲染。

## 来源与许可

原移植计划保留归档当天的停止点。变更内容和后续验收以本分支的交付报告为准。Gradle Wrapper 使用 [Gradle 9.5.0](https://github.com/gradle/gradle/tree/v9.5.0)。模块编译依赖 [libxposed API](https://github.com/libxposed/api)，运行包包含 [libxposed service 和 interface](https://github.com/libxposed/service) 102.0.0。相关说明见[接手指南](reports/接手指南.md)。

`tools/isa.yaml` 保留原始版权声明，适用 [Apache License 2.0](Apache-2.0.txt)。第三方系统文件、字体、图形及商标的权利归各自权利人所有。仓库未对这些原件另行授予许可。
