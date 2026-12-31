# HarmonyOS 7 状态栏、通知中心与控制中心移植计划

2026-12-31 · 目标机 PTP-AN10 · 当前阶段：已完成系统原件采集和离线校验，尚未开始开发、构建或设备测试。

## 1. 完成标准与范围

目标是把鸿蒙手机分支的显示决策、测量布局、图标合成、面板行为和交互反馈迁到 MagicOS。使用同一组可比输入时，要能解释每个元素为何出现、摆在哪里、如何随状态变化、何时触发动作以及失败后如何恢复。单张截图相似不能作为完成依据。

建议后续建立独立的 `HarmonySystemUI_LSPosed`，本次未创建。以荣耀 SystemUI 作为系统窗口和权限宿主，接入现有电话、网络、通知、开关、媒体和安全服务。鸿蒙逻辑产生界面状态、布局与动画；Android 侧负责把它们绘制出来，并执行系统允许的操作。渲染后端待核对荣耀当前 View/Compose 路径后确定。原始 HAP、HSP、SO 用于离线分析，不直接装载到 Android。

**完整范围**：常态及锁屏状态栏、左右下拉、通知与控制面板切换、快捷开关及编辑、媒体与亮度音量、通知列表及分组、横幅与实况窗在上述区域的交接、隐私和无障碍、横竖屏与多窗口、材质和动效。桌面、AOD、锁屏主界面、音量面板等只处理交接及与这三块界面共用的行为。外部服务如超级终端要逐项确认能否在荣耀实际执行，缺能力时保留差异记录，不显示虚假成功。

## 2. 本次采集与证据边界

### 2.1 可离线复核的材料

- [来源和本地路径总表](../snapshot/inventory.tsv) · [SHA-256 校验文件](../snapshot/SHA256SUMS) · [未找到或链接失效的路径](../snapshot/unavailable.tsv) · [完整原件下载](https://github.com/ChaosZ-1702/HarmonySystemUI_LSPosed/releases/tag/snapshot-20261231)
- [此前的移植资料检查](状态栏与通控中心移植资料.md) · [原始研究记录](研究记录.md) · [包表](packages.tsv) · [ABC 记录](ark-records.tsv) · [资源索引](resources.tsv) · [Symbol 映射](symbols.tsv) · [方法引用](references.tsv) · [原生接口](native.tsv)。

| 来源 | 已核验来源路径 | 新增原件 | 引用既有文件 | 同内容其他路径 | 新增体积 |
|---|---:|---:|---:|---:|---:|
| HarmonyOS 镜像 | 423 | 264 | 147 | 12 | 181.49 MiB |
| 荣耀宿主 | 81 | 38 | 38 | 5 | 182.25 MiB |
| 合计 | 504 | 302 | 185 | 17 | 363.74 MiB |

总计 487 份不同内容。全部与设备端 SHA-256 一致，14 HAP、48 HSP、17 APK、24 JAR 通过 ZIP 成员 CRC 校验。清单的 `new`、`reuse`、`alias` 分别表示采集时新增、本地已有、与其他路径相同的内容。发布归档已按两个系统的逻辑路径收齐这三类文件，含所有别名。用 `python3 tools/restore.py --crc` 在仓库根目录恢复至 `firmware/ohos/` 和 `firmware/honor/`，再按 `workspace_path` 打开。`snapshot/SHA256SUMS` 以仓库根目录为基准，共 504 条。

### 2.2 样本及操作边界

- 鸿蒙：Droidmony 展开树 `files/d1/root` 内的 Pura 70 Pro，HBN-LGRP1-CHN 7.0.0.107(SP8)。安装随机路径已改变，以产品参数、SceneBoard、SystemResources 三份内容摘要重新核对，分别以 `3d7cd37c`、`53c72859`、`fd488c9c` 开头。镜像与华为实机运行结果需分开记录。
- 荣耀：PTP-AN10 11.0.0.125(C00E125R102P1)，SDK 37，SystemUI 17.0.0.1，物理 1280×2800、560 dpi。`SystemUI.apk`、`framework-res.apk` 和机型 `SystemUIResOverlay.apk` 摘要与原快照相符。当前静态覆盖还包括 `frameworkResOverlay.apk`、`frameworkResHnextOverlay.apk` 和 `NavBarHideOverlay.apk`。系统列出的动态色彩覆盖无独立静态 APK；不采集用户主题或壁纸数据。
- 通过已授权 ADB 只读查询系统包、覆盖、构建和显示参数；按源端哈希去重后流式读取原件。荣耀更新版系统桌面只取经包管理器确认的 `HnLauncher6.apk` 主包，清单使用稳定别名 `updates/com.hihonor.android.launcher/HnLauncher6.apk`。未读取通知内容、快捷开关个人排序、账户、配对记录或应用数据库。未改设置、安装、重启或上传。
- 采集范围是这三块界面及当前可识别的直接依赖、配置、相关实现和宿主适配证据。未做全盘镜像；代码动态选择的实现、云端配置、当前生效的运行时参数以及实际帧输出仍需后续验证。后续先查清单及已有包，只有出现影响目标行为且无法离线解析的具体引用时才登记补件。

### 2.3 新发现及其影响

| 证据 | 计划中的用法 |
|---|---|
| `system/variant/phone/base/etc/systemui/notification_config.json` 声明 `maxGroupShowCount: 24`。`systemuicommon.hsp` 的 ABC 在 `0xa447b`、`0xa44e1` 引用路径和键，`SceneBoard.hap` 在 `0x81df60` 有该键。 | 追踪读取、覆盖、默认值及实际比较点。用 23/24/25 条测试组内、组间、展开与折叠，不能直接当作全局通知数上限。另有 `etc/notification/notification_config.json`，应分开分析。 |
| `system/variant/phone/base/etc/lock_screen/ntf_app_lock_config.json` 含 bundle、实况类型和类型码。 | 追踪应用锁与实况通知的显示限制，荣耀隐私规则始终有效；避免照抄包名作为业务条件。 |
| `sys_prod/etc/controlcenter/control_center_toggle_config.json` 确认缺失；`control_center_toggles_name_map_table.json` 存在。 | 从 `getDefaultQuickToggleData`、能力过滤与首次初始化恢复缺省排序；名称迁移表仅供升级场景。 |
| `etc/systemui/liveview_config.json` 未在镜像系统层找到；`external.json` 指向的 `downloadTemplate.js` 也未找到。 | 核实包内模板、缺省、错误分支与产品选择。若仍缺逻辑，明确标注受限项。 |
| 荣耀 `display_layout_configuration.xml` 指向不存在的 ODM 文件。实际有 `hn_display_layout_configuration.xml` 和多份 `display_id_*.xml`。 | 追踪框架选择规则，后续按有效显示和安全边界校准；不能按文件名猜测当前面板。 |
| 新增 HDS 三个共享 HSP、ArkUI ABC、`platformsdk/libace_compatible.z.so`、绘图、资源、渲染、窗口、通知和媒体库。 | 用于核对默认测量、布局舍入、动画、字体、模糊和服务语义。库存在或被链接只能证明候选依赖。 |

## 3. 证据和追踪规则

每项行为维护一行记录：编号、场景、源包及哈希、ABC 记录/方法/指令地址、输入、条件及优先级、状态变化、绘制或系统动作、失败与撤销、荣耀对应接口、测试编号、证据等级、未决差异。区分 ABC 记录偏移、方法偏移、字符串偏移、ELF 虚拟地址、DEX 类定义；禁止混用。旧 `decompiled/` 有筛选，缺少的方法回到原包 `ets/modules.abc`。

证据分别记录为 **原件命中 → 分支已追通 → 离线回放通过 → 荣耀实机验证**。没有华为实机时，屏幕视觉和触感只标注静态依据与荣耀端结果。无源端实测对照的画面保留差异风险，不宣称逐像素一致。

### 3.1 鸿蒙入口索引

以下数值无特殊说明为 `ark-records.tsv` 的 ABC 记录偏移，便于从完整原包展开。默认包为 `SceneBoard.hap`。

| 工作项 | 首查位置 |
|---|---|
| 状态栏初始化与视图 | `PhoneStatusBarInitiator 0x43f95f`、`StatusBarView 0x441ca4`、`StatusBarIconListVm 0x444c96`、`StatusBarIconVm 0x445041`、`StatusBarLayoutVm 0x445df0` |
| 公共配置与动效 | `systemuicommon.hsp`：`StatusBarController 0x383ce`、`StatusBarManager 0x39962`、`StatusBarIconConfig 0x48f36`、`StatusBarAnim 0x49d58` |
| 信号特殊布局 | `signalIcon.doSignalStack`、`doSignalForceStack` 方法偏移 `0x433ff0`、`0x434787`；结合 `stackSignalIcon` 和资源层表 |
| 面板归属和手势 | `StatusBarPanelController 0x43d491`、`ControlCenterPanelDropdownEvent 0x17828f`；`systemuicommon.hsp` 的 `ScenePanelAdapter 0x13d22`、`DropDownPanelManager 0x2aaba`；`windowscene.hsp` 的 `SCBBaseScenePanelAnimator 0x25d8e` |
| 控制中心 | `ControlCenterLayoutController 0x175acc`、`QuickToggleController 0x176d04`、`ControlCenterComponent 0x17933e`、`DragHelper 0x18c0cd`。方法偏移：`initLayout 0x175cd3`、`getDefaultQuickToggleData 0x177954`、`initialRender 0x17b530`、显示/隐藏 `0x17c196 / 0x17c10f` |
| 通知中心 | `NotificationConfig 0x2c1640`、`PhoneNotificationListVm 0x2cd99f`、`NotificationPanelView 0x2db1d2`、`NotificationPanelVm 0x2e47d6`、`NotificationListView 0x2d6fca`、`NotificationListLimiter 0x2c80a0`、`NotificationSwipeVm 0x2e72cf`、`NotificationGroupExpandedAnimation 0x2c0869` |
| 材质与附属组件 | `BackgroundBlurView 0x45d9c6`；`controlcentercommon.hsp` 的 `ScrollBlurController 0xdd99`、`StaticBlurController 0x121d3`；`extendedtoggles`、`mediacontrolcomponent[expand]`、`volumepanelcomponent`、`notificationcomponentext`、`liveviewext` 各自 HSP |

### 3.2 荣耀端接入点

本次已核对 `SystemUI.apk` 的 DEX 类定义。下列均为候选，需继续确认构建开关、实例创建、实际活跃分支、挂载顺序、销毁及恢复：

- `classes.dex`：`com.android.systemui.controllercenter.HnControlCenterContainer`。注意实际包名为 `controllercenter`。
- `classes2.dex`：`statusbar.phone.fragment.CollapsedStatusBarFragment`、`statusbar.phone.PhoneStatusBarView`、`statusbar.pipeline.shared.ui.composable.HnStatusBarOverlayRootKt`、`statusbar.layout.StatusBarContentInsetsProvider`、`statusbar.window.StatusBarWindowController`。
- `classes2.dex`：`scene.controlcenter.ControlCenterScene`、`qs.ui.composable.QuickSettingsScene`、`qs.tileimpl.QSTileImpl`；查明 `Content` 的实际签名和 Compose 重组边界。`DeviceControlCenter.apk` 独立核对联动接口，不预判其拥有整个面板。
- `classes2.dex`：`statusbar.phone.NotificationShadeWindowViewController`、`NotificationShadeWindowControllerImpl`、`statusbar.notification.collection.NotifPipeline`、`statusbar.notification.stack.NotificationStackScrollLayout`。核对锁屏、远程输入、通知点击和收起行为。
- 交叉核对 `HnSystemUISharedLib.jar`、`framework[-magic/-graphics].jar`、`services[-magic].jar`、`framework-res[-hnext].apk`、机型覆盖、`system_ext/etc/permissions/com.android.systemui.xml`、AndroidX 窗口扩展、桌面和 AOD 交接。类有定义与被实际调用分别记录。

## 4. 实施顺序及阶段验收

以下均为后续工作。优先验证最影响可行性的宿主入口、触摸所有权、安全回退和鸿蒙规则可还原性。每阶段留可独立复查的产物。

### P0 · 离线还原行为，暂不接管界面

1. 按 phone 分支展开 ABC，从初始化、订阅、数据转换到 `initialRender`、状态更新、销毁建立调用链。标明锁屏、折叠、平板、PC 等分支的选择条件。
2. 解析系统资源、模块资源、产品覆盖、语言、深浅色、字体缩放、`vp/fp/px` 与取整顺序。将图标、配色、间距、动效参数关联到使用点；核实库默认值。
3. 从荣耀 DEX 的实际创建者追踪到窗口、容器、业务控制器和数据订阅。逐项核对 `View`、Compose、厂商自定义层共存时谁消费事件、谁保留引用。
4. 建立功能对照表、参数表、原生系统动作表和未决清单。先选双卡堆叠、下拉取消、通知组边界三个样例完整走通。

**通过条件**：三个样例都有明确的输入、控制分支、输出和宿主映射；未知处有可验证问题。没有可恢复的宿主边界时，不进入界面替换。

### P1 · 宿主生命周期、状态输入和回退

1. 优先限定作用域到已核对的 SystemUI 进程。按版本、类签名、容器及依赖完整性检查；不修改系统分区，不替换系统签名。
2. 先做只观察的状态映射，记录匿名枚举、尺寸、时序和错误码。确认首帧、服务重连、用户切换、旋转、休眠恢复时能重新取得当前状态；解除旧监听，防止过期回调覆盖新状态。
3. 采用组件独立开关及总开关。保存宿主可见性、布局参数、触摸和无障碍属性，只有新界面完成首帧且具备输入路径后才交接。失败时解除接管并恢复原路径。
4. 为初始化失败、重复挂载、连续崩溃和版本升级设计保护。进程内异常处理无法覆盖所有崩溃，须另有进程外禁用和恢复途径。先验证纯离线故障模拟，任何实机安装、重启或故障测试另行获得授权。

**通过条件**：系统操作只有一个执行者，输入焦点唯一，原界面可恢复；不允许因模块异常导致锁屏、通知或快捷开关不可访问。

### P2 · 状态栏完整绘制

1. 独立生成左右槽位、可用宽度、挖孔避让、时钟和运营商区域、通知图标预算。追踪排序、合并、优先隐藏、溢出提示和空间回收的真实顺序。
2. 还原 `资源 ID → 字符码 → HMSymbolVF 字形 → hm_symbol_config_next.json 分层 → 颜色、蒙版、动画`，并保留原生 `Image`、`Text` 路径。核对基线、字重、镜像、空占位、角标锚点和字形进位宽度。
3. 按分支还原单卡、双卡、无卡、无服务、数据卡变化、漫游、VoLTE、制式、飞行模式、Wi‑Fi 代际与加号、上下行箭头、蓝牙设备、电量与充电、时间、隐私及通知图标。没有可靠输入的制式或能力不伪造。
4. 建立合成事件回放：双卡换主卡时并发 Wi‑Fi 断连，长运营商名遇到挖孔，电量 9/10/99/100，充电与低电模式切换，锁屏和沉浸式切换。

**通过条件**：相同输入可输出逐项坐标、图层、显示原因、间距、隐藏原因；无双重绘制、越界、时钟跳位或隐私提示丢失。先验证状态栏单独运行和回退。

### P3 · 共用下拉面板和手势

1. 追踪左右分区依据、可配置手势、触摸起点、方向锁定、越过挖孔、触摸阈值、位移速度、阻尼、松手目标、快速反向、多指、取消、动画中再次按下。数值来自分支或框架默认值。
2. 建立收起、跟手、展开、切换、详情、编辑、回弹和中断的转换表。处理通知纵滚与横滑、滑块、卡片横滑、系统返回、桌面下拉、横幅、锁屏和输入法的事件交接。
3. 对照窗口层级、遮罩、状态栏颜色、背景模糊、触摸区域、焦点及系统禁用标志。面板收起、中断、灭屏时释放资源。

**通过条件**：相同触摸轨迹有确定的目标页面和收起方式；取消后不误触开关，屏幕无残留透明拦截层，横竖屏中断可恢复。

### P4 · 控制中心

1. 从默认列表、设备能力、地区、权限、功能开关、用户编辑和迁移逻辑重建有效项目及排序。逐个记录点击、长按、二级面板、禁用理由、进行中、失败及恢复。
2. 重建大卡、小开关、媒体、亮度、音量、编辑页的网格、留白和文字折行。拖动交换、跨行挤占、取消和恢复默认值均按源端规则。未来编辑数据独立版本化，避免损坏荣耀原有排序。
3. `QSTile` 或可靠宿主接口负责执行。Wi‑Fi、蓝牙、移动数据、热点、飞行模式、手电筒、旋转、免打扰、录屏、投屏等逐项核对授权与真实反馈。收到系统结果后确认最终状态，防止双发或误报。
4. 媒体会话切换、输出设备、无媒体、进度、亮度自动/手动、音量安全提示和不可用设备分别验证。保留安全确认界面。设备协同先明确荣耀可执行的行为，再决定入口。

**通过条件**：每一项都有源端依据、能力及回执映射，缺能力可解释，编辑与撤销稳定；拒绝授权、锁屏和异步失败均不显示错误成功状态。

### P5 · 通知中心、横幅和实况信息

1. 将 Android 通知键、分组、排序、渠道、用户、可见性、常驻及可清除性映射到鸿蒙展示状态。保留系统过滤与权限边界，追踪鸿蒙二次排序、分组、数量限制、优先级和折叠规则。
2. 实现普通、长文本、图片、消息、进度、媒体、来电、常驻、分组摘要、实况卡片。对第三方自定义 `RemoteViews` 和直接回复保留兼容承载及原生动作，验证更新时的输入焦点和生命周期。
3. 还原横滑、撤销、长按菜单、分组展开、一键清理、空态、横幅过渡、胶囊与状态栏空间竞争。清理仅提交系统准许的目标；禁止自行重发通知或绕过 `PendingIntent`、解锁及工作资料策略。
4. 测试锁屏脱敏、应用锁、工作资料锁定、切换用户、用户清除与应用更新并发、通知在动画中消失。测试样本采用合成内容，不采集真实通知。

**通过条件**：系统中仍有效的通知可按权限访问；摘要与子项更新一致，点击和回复不重复，锁定时无内容泄露，异常可恢复到荣耀通知路径。

### P6 · 材质、反馈、性能和交付

1. 逐项比对模糊半径、采样区域、色彩、圆角、遮罩、背景渐变、亮暗模式。分别记录鸿蒙源参数、Android 换算和不可精确匹配的差异。性能不足或宿主限制时使用可说明的降级方案。
2. 从 Lottie、动画控制器和窗口实现提取时长、曲线、弹簧、延迟、反向及取消条件。核对触觉和声音触发点，尊重系统设置，不重复反馈。测试大字号、RTL、读屏顺序、减弱动效与高对比度。
3. 按机型实际刷新率分别测基线和移植后首帧、展开、滑动、重组、内存、空闲唤醒和热状态。统计帧耗时分位数、掉帧、重复监听和缓存增长。只在可见且变化时重绘；限制模糊、字形及动画缓存，关闭后停止帧回调。
4. 先单项再联调。记录旧信号、间距、字重及图标模块与新界面的冲突；不得自动修改其他模块或用户配置。形成版本兼容表、差异清单、验收报告与撤回说明。

**通过条件**：无阻断性安全、输入或回退问题；性能对照数据可复查。无法通过华为实机比对的项目保持明确标记。出现系统升级、签名或关键入口变更时默认走安全路径，重新核对后再开启。

## 5. 联合验收矩阵

| 维度 | 最低覆盖 | 核查结果 |
|---|---|---|
| 尺寸与方向 | 竖屏、两侧横屏、挖孔、分屏、显示缩放、大字号、中英及 RTL | 安全边界、基线、镜像、溢出和触摸区 |
| 系统场景 | 桌面、普通应用、全屏、锁屏、AOD 退出、输入法、横幅、来电 | 状态栏可见性、背景、手势所有权、隐私 |
| 网络与电源 | 双卡、切卡、制式变更、飞行模式、热点、蓝牙、电池临界与充电 | 图层、间距、状态一致性、反馈顺序 |
| 通控中心 | 快速反向、跨面板、滚动与滑块冲突、编辑中旋转、媒体切换 | 动作唯一、取消恢复、无焦点残留 |
| 通知 | 0/1/多组、23/24/25、连续更新、大图、直接回复、不可清除、工作资料 | 分组边界、动作、脱敏和清除范围 |
| 稳定性 | 生命周期重建、服务失联后恢复、事件乱序、原生回退、版本不匹配 | 无旧状态覆盖、无持续重试、无失去系统入口 |

执行时先做离线指令与输入回放，再进行经授权的荣耀验证。每条用例保存匿名输入、预期依据、实际结果、证据等级及差异；涉及安全策略、可达性、回退的失败均阻止放行。优先用源端规则解释偏差，避免为某张截图写死像素或机型常量。

**当前停止点**：原件、清单与方案齐备，尚无模块源码、安装包、运行时接管或实机效果结论。下一阶段是 P0 离线还原，待明确启动后再执行。
