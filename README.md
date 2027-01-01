# HarmonySystemUI_LSPosed

将 HarmonyOS 7 的状态栏、通知中心和控制中心逻辑移植到 MagicOS 11。正常启用时，移植层统一负责可见界面、状态决策、布局、手势与反馈。荣耀提供系统数据、窗口、授权与动作执行。

**验收标准（2027-01-01 修订）**：以[移植计划](reports/HarmonyOS7状态栏与通控中心移植计划.md)为准。分支交付报告记录测试结果，不能替代验收条件。

### 版本说明（原件归档于 2026-12-31）

**当前阶段：资料归档与移植计划。** 尚未开始 LSPosed 模块开发，没有可安装的模块 APK。Release 中的系统文件仅用于静态分析，请勿刷入设备或覆盖系统应用。

- [详细移植计划及验收矩阵](reports/HarmonyOS7状态栏与通控中心移植计划.md)
- [验收用例与记录表](reports/验收用例与记录表.md) · 以移植计划的七项共同要求、P0–P6 阶段条件和四项联合回归为准。单项混用荣耀原控件、仅预览通过或缺少实机证据均不能判定完整移植通过。
- [SceneBoard 与状态栏研究记录](reports/研究记录.md) · [前期资料检查](reports/状态栏与通控中心移植资料.md)
- [系统原件 Release](https://github.com/ChaosZ-1702/HarmonySystemUI_LSPosed/releases/tag/snapshot-20261231) · [完整清单](snapshot/inventory.tsv) · [未找到的候选路径](snapshot/unavailable.tsv)
- [ABC 记录](reports/ark-records.tsv) · [资源表](reports/resources.tsv) · [Symbol 字形映射](reports/symbols.tsv) · [方法引用](reports/references.tsv)

## 在另一台设备继续

需要 Git、Python 3.9 或更高版本和约 2 GiB 可用空间。恢复步骤只使用 Python 标准库，无需 ADB、原手机或 Git LFS。GitHub 的 Source code 压缩包只包含 Git 文件。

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

以下流程使用 Python 3.12 验证，依赖见 [requirements.txt](requirements.txt)。先恢复 `ohos` 原件，再在仓库根目录依次运行：

```sh
python3.12 -m venv .venv
.venv/bin/python -m pip install -r requirements.txt
.venv/bin/python tools/packages.py
.venv/bin/python tools/ark.py
.venv/bin/python tools/evidence.py
.venv/bin/python tools/icons.py
```

结果位于 `work/reports/`、`work/extracted/`、`work/decompiled/`、`work/assets/statusbar/`。`ark.py` 按组件和资源引用筛选方法，输出的 `.asm` 仅覆盖部分指令。查不到某项时请回查原包 `ets/modules.abc`。索引、指令、运行分支和实机验证分别记录。预览使用示意色，未代表实机渲染。

## 接续工作

从计划 **P0** 开始，先复核双卡堆叠、下拉取消和通知组数量边界。荣耀端候选接入点已在 DEX 中定位，仍需确认实际运行路径。原生安全与隐私策略必须保留。未经明确授权不在手机安装、重启或进行故障测试。

`tools/isa.yaml` 保留原始版权声明，适用 [Apache License 2.0](Apache-2.0.txt)。第三方系统文件、字体、图形及商标的权利归各自权利人所有。仓库未对这些原件另行授予许可。
