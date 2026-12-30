# 小窗：Hook、系统适配边界与决策／执行现状

## 0.10.0 / code147 · 斜滑面板和扇区打开 TIM

146 在 TIM 已经全屏显示时可以采样当前页面，从通知进入时也有专门处理。斜滑面板和扇区经 [SystemUiHost](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/SystemUiHost.java>) 调用 `Wire.openApp`，应用未在前台时走普通包启动。旧逻辑遗漏了这一路。在 1080 × 2340、450 dpi 的测试配置下，旧版冷启动和后台唤回均得到 1080 × 1920 的画布。此差异已复现，进程退出原因还需真机日志确认。

- [WindowEngine](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowEngine.java>) 在系统启动调用返回后记录已分发。仅在包名、目标任务号和顶层 TIM 页面匹配时保留布局。前台直接转换、通知、快捷建议和已有小窗复用保留各自入口。
- [FullscreenLayout](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/FullscreenLayout.java>) 优先使用可用的页面配置和窗口系统栏。首窗尚未绘制时从当前显示器取值。横屏下的竖屏页面沿用通知路径的竖屏配置和系统栏模拟，保留实时输入法。尺寸由系统提供。
- 采样失败时在保存恢复记录之前，沿用最长 1.8 秒的任务等待时间，只重试转换。若顶层页面在写入期间变化，则再次采样。仍无有效布局就停止转换，避免短暂切到默认画布。
- [配置测试](<../../app/src/test/java/dev/local/sunwindowdemo/ClientViewportTest.java>) 涵盖 Android 15 和 16、首次启动、后台页面、左右横屏、键盘、非目标页面与未分发请求。[启动测试](<../../app/src/test/java/dev/local/sunwindowdemo/AndroidWindowAdmissionTest.java>) 验证页面迟迟未出现时只启动一次，无残留小窗。见[设备验收](<../../DEVICE_ACCEPTANCE.md>)。

## 0.10.0 / code146 · 拖动普通窗和直接还原全屏

- [WindowControls](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowControls.java>) 在普通窗上沿外增加独立短条。按下后移动超过触摸阈值时开始拖动，按显示帧合并位移。顶条和底条分别计入触区、迷你窗遮挡和手势保护。多指、遮挡和布局切换会取消未完成的拖动。
- [WindowEngine](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowEngine.java>) 核对任务、令牌和布局序号。拖动只改显示坐标。松手后，在当前任务内保存可移动空间的相对位置，旋转或重新展开时按新的安全区换算。保留上下操作区和移动空间，较高的窗口会相应缩小。还原全屏或关闭后不跨任务记忆位置。
- [DirectLaunch](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/DirectLaunch.java>) 只处理 Android 已选中的原任务。普通桌面图标入口需匹配 MAIN、LAUNCHER、应用、用户和前台启动条件。原生启动许可检查完成后，对没有附加内容或授权的普通图标复用保留当前页面栈。显式清栈、文档、多任务、PendingIntent 和小窗内关联启动按原路径处理。最近任务只接收成功前置已有任务的结果，排除指定根任务或其他窗口模式。
- 系统报告成功后再次核对任务对象、任务号、用户、挂载状态和父层。还原只处理该关联组，清除关闭时结束应用的标志。系统选择其他任务时不按包名强制合并。应用或 Android 仍可能因配置变化重建页面。详见[真机验收](<../../DEVICE_ACCEPTANCE.md>)。

## 0.10.0 / code145 · 横屏与多个迷你窗

用户确认 144 的 TIM 竖屏通知小窗可用，横屏仍会退出。旧日志中的 SIGKILL 无法确定发送方。此次改动针对横屏窗口切换期间的配置差异，待在一加 6T 上复测。

- TIM 仍使用原通知的 PendingIntent。仅在通知已分发且目标任务和顶层应用都匹配时保留全屏布局。横屏下对没有明确要求横屏的 TIM 页面，在配置副本上调用 `DisplayContent.computeScreenConfiguration(Configuration, int)`，用独立的 `DisplayFrames` 模拟自然竖屏系统栏。只向该任务的客户端投影竖屏尺寸、方向和系统栏，保留实时键盘与 Insets 序号。屏幕密度或尺寸不再匹配时释放投影。系统前台应用不跟随旋转。
- 横放时给窗口底部留出手势空间。原生绘制和 SystemUI 触控都使用底边水平白条。旋转中丢弃旧尺寸触区，重算布局并中止过期拖动。旋转超时恢复和系统转场结束时一起提交位置、缩放、裁剪和透明度。下层全屏应用取得焦点时，只检查仍由模块管理的窗口置顶和透明标记。
- 稳定普通窗不添加窗外关闭触区。开启「双击空白处关闭」后，[OutsideDoubleTap](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/OutsideDoubleTap.java>) 借用 SystemUI 原生输入监听，在同一任务、令牌和有效区域内识别两次短触。排除普通窗、白条、迷你窗、系统栏和键盘。两次点击均传给下层应用，识别成功还会关闭普通窗。原生监听不可用时保留单击透传。
- 以任务和令牌区分多个迷你窗。每个关联任务组只展示一个页面，其他页面继续保留恢复记录。所有窗口共用原有的 8 条任务上限。新增任务先检查容量，避免写出无法恢复的记录。同包复用现有任务。展开迷你窗或新开普通窗时，按「新开小窗时自动最小化」处理原普通窗，其他迷你窗保留。
- 消息继续携带首个 `pinnedFrame`，更多迷你窗放在 `additionalMinis` 中。SystemUI 按同一帧序号核对任务和令牌，移除过期触区。长侧滑、通知前台判断和「当前应用转小窗」按 `managedTaskIds` 跳过迷你窗及其关联任务，系统端再次核验手势目标是否仍然获得焦点。新迷你窗优先停在空位，同侧隐藏把手也会避让，空间不足时可能重叠。普通窗盖住迷你窗的部分优先交给普通窗。

## 0.10.0 / code144 · 通知打开 TIM 和 Gemini 长侧滑

用户确认 143 从全屏长侧滑转换 TIM 后可正常保持小窗，从通知打开仍会退出。通知沿用原始 PendingIntent，系统按发送方令牌和实际启动任务识别接收方。143 只在转换已显示页面时采样布局，通知走淡入路径，遗漏了这一步。

- [WindowEngine](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowEngine.java>) 在通知已发送、目标已绑定后，为实际的 TIM 任务保留全屏布局。若落在原前台全屏任务，仍执行原生跳转。转发到同用户、同显示器的另一个 TIM 聊天任务时延续布局，重新核对旋转、尺寸和密度。
- [FullscreenLayout](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/FullscreenLayout.java>) 优先读取页面数据。通知可能在主窗口创建前到达，遇到此情况从同一屏幕取系统栏来源。如页面尚无可用的全屏配置，使用该屏幕的全屏配置。保留即时键盘区域，拒绝其他包或不匹配的屏幕范围。
- Gemini 的任务入口属于 `com.google.android.apps.bard`，前台页面和实际根页面均由 `com.google.android.googlequicksearchbox` 承载。[AndroidWindowAdmission](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/AndroidWindowAdmission.java>) 在系统锁内确认该页同时为顶层和根页面。仅对当前长侧滑绑定入口组件和宿主页。交接、重试及修改任务前再次验证焦点、页面、任务、手势令牌和控制连接。普通跨应用子页面不会获得此例外。
- 恢复记录仍以原任务入口为准。此类宿主窗口不使用关闭时强停、延迟清理或边缘隐藏保活，以免误操作共享宿主。系统助手浮层、桌面及最近任务仍由系统处理。

[通知配置测试](<../../app/src/test/java/dev/local/sunwindowdemo/ClientViewportTest.java>) · [宿主准入与手势测试](<../../app/src/test/java/dev/local/sunwindowdemo/AndroidWindowAdmissionTest.java>) · [设备验收](<../../DEVICE_ACCEPTANCE.md>)

## 0.10.0 / code143 · 保留 TIM 当前页面的全屏布局

一加 6T 上，142 的 `ActivityConfigurationChangeItem` 显示 `viewport=NATIVE` 生效。TIM 收到原生 Freeform 模式和 1080 × 1920 的任务范围，最大范围仍是 1080 × 2340。窗口呈现约 351 ms 后，前台主进程退出，最新退出记录为 `SIGNALED / 9`。此前的 `UNDELIVERED BROADCAST` 属于另一个进程实例。用户确认系统分屏也会退出。两种路径都会切换多窗口配置，现有证据无法确定是谁发送了信号，也无法证明哪项变化导致退出。

[TIM 4.1.0（4050）静态检查](<../../tests/verify_tim_viewport.py>) 确认首页和聊天页均声明处理屏幕尺寸变化。应用进程的配置回调会检查密度。在此前观察到的 450 → 450 条件下，密度检查会直接返回，不能据此认定 TIM 自行结束了进程。

143 只调整模块将现有 TIM 全屏任务转为小窗的路径，系统原生分屏保持原样。

- [WindowEngine](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowEngine.java>) 在切换模式前持有 WM 锁，核对当前任务、顶层 Activity 的包名和主窗口。[FullscreenLayout](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/FullscreenLayout.java>) 只取布局数据和系统栏来源的副本，不保留窗口或进程引用。尺寸从当前屏幕读取，不写入恢复记录。
- [Geometry](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/Geometry.java>) 使用原画布宽高等比缩放。系统管理的任务仍是 Freeform。[ServerViewport](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/ServerViewport.java>) 仅在发送给该任务的 TIM 页面、对应进程和窗口的配置副本上还原全屏模式、可用区域和资源尺寸。保留实时语言、字体、夜间模式及输入法数据。
- 非全屏、取不到主窗口、跨包页面、没有可保留页面的启动都不会套用该布局。屏幕旋转、方向、密度或显示范围不再匹配时放弃旧布局。还原时由系统接手。无需在 TIM 进程注入代码。
- [Android 15/16 测试](<../../app/src/test/java/dev/local/sunwindowdemo/ClientViewportTest.java>) 对照 141 和 142 的配置变化，检查 `ActivityThread.shouldReportChange`、`handleWindowingModeChangeIfNeeded`、`Configuration.diffPublicOnly`、合并配置与键盘区域。模拟转换没有触发多窗口切换回调或额外的公开资源配置变化。通过 Android 的 `ConfigurationController` 验证应用进程仍会收到字体大小变化通知。进程和页面配置日志共用原有 20 秒、100 条的记录上限。真实 TIM 存活仍需[设备验收](<../../DEVICE_ACCEPTANCE.md>)。

## 0.10.0 / code142 · TIM 窗口配置

一加 6T 上，用户已确认 141 可以把当前应用转为小窗。TIM 的一次复现依次到达 `BACK_ADMITTED`、`BACK_HANDOFF`、`ACTIVE` 和 `PRESENTED`，约 418 ms 后主进程以前台状态退出。另一次退出记录为 `SIGNALED / 9`，密度日志也记录过 450 → 450。现有记录无法确定发出 SIGKILL 的进程。

Android 15 的 `ActivityThread` 在配置变化前用新旧窗口模式决定是否派发多窗口回调。141 把 TIM 的 Freeform 配置映射成全屏，还把最大显示范围改成了任务范围。TIM 4.1.0（4050）的首页和聊天页依赖该状态并将回调传给 Fragment。[公开安装包检查](<../../tests/verify_tim_viewport.py>) 和 [ROM 检查](<../../tests/verify_lineage_fajita_target.py>) 可分别复核这两条路径。

- [WindowPolicy](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowPolicy.java>) 仅对 `com.tencent.tim` 保留原生配置。微信继续接收局部 Freeform，其他应用沿用局部全屏映射。
- [WindowEngine](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowEngine.java>) 在窗口锁内按 Activity 令牌或 IWindow 的实际宿主识别接收方。无 Activity 的附属窗口沿用所属会话包名，正在恢复的任务不再映射。
- [ServerViewport](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/ServerViewport.java>) 保留 TIM 的进程配置、Activity 启动及变更、重建、跨显示器移动、窗口缩放与重布局配置，包括未指定的覆盖项。系统继续管理模式、方向、密度和最大显示范围。键盘、安全区及触控仍使用小窗坐标。未在 TIM 进程安装 Hook。
- [Android 15/16 测试](<../../app/src/test/java/dev/local/sunwindowdemo/ClientViewportTest.java>) 驱动框架的 `handleWindowingModeChangeIfNeeded`，检查进入、调整大小、恢复全屏的回调及实际状态。真实登录态、键盘和前台进程存活仍需按[设备验收](<../../DEVICE_ACCEPTANCE.md>)复测。

## 0.10.0 / code141 · 长侧滑交接

2026-11-18，fajita 真机反馈长侧滑提示正常，松手后闪过像启动页的画面并留在原页面，浏览器链接能打开小窗。实际 SystemUI 的 `BackAnimationController` 通过 `mBackTransitionHandler.mTransitions` 持有 Shell 转场。code141 在完成原生返回取消后，通过该对象的 `runOnIdle` 交接，按 API35 原生 finish 事务合并顺序延续遮罩。小窗接管以 Hook 预检和 WMS 连接为入口条件，随后执行原生 Freeform 与任务准入检查。[Shell 接口](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/NativeBackTransitions.java>) · [后端接管](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowEngine.java>)

实际 SystemUI 检查覆盖 116 个成员及关键调用顺序。完整版 403 项、小窗版 398 项单元测试全部通过，包含两种 Shell 对象布局下的空闲交接和 API35 手势命令进入任务准入。两个版本均使用与 code140 相同的 Android Debug 证书。用户随后确认普通应用长侧滑可用。[SystemUI 检查](<../../tests/verify_systemui15_target.py>)

2026-11-17 用户提供完整 fajita LineageOS 22.2 ROM 后，本轮按实际 framework/services、Trebuchet 与 Telecom 补充接口适配；详见[指定 ROM 证据与打包说明](<system-features.md>)。当前 [full scope](<../../app/src/full/resources/META-INF/xposed/scope.list>) 为 system/SystemUI/Pixel/AOSP Launcher/Telecom 共5项，[window scope](<../../app/src/window/resources/META-INF/xposed/scope.list>) 为前4项；下方早期提交的三 scope 记录按历史阶段阅读。未新增设备效果保证，原解耦剩余任务不变。

`3afdb01` 已 push 纯 [WindowPresentation](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowPresentation.java>) 与 [AndroidWindowPresentation](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/AndroidWindowPresentation.java>) 原生执行边界；`58f39f9` 已 push 真实 Freeform correlated STATUS gate（不改设置）和 single Properties owner 隔离；`bd3aafb` 已 push 独立 LauncherThemeReporter。C1 [WindowAdmission](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowAdmission.java>) / [AndroidWindowAdmission](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/AndroidWindowAdmission.java>) 与 full/window flavor 已在 `a6da12a` commit 并 push main（receipt：`bd3aafb..a6da12a`），两产品仍共用同一 Engine。window [注册表](<../../app/src/window/resources/META-INF/xposed/java_init.list>) 为 3 个小窗入口 + LauncherThemeModule，main 三系统 scope 保留；该提交已通过 HostExtras / 产品源集隔离非小窗实现。

`a6da12a` 阶段完整双单测 full 353 / window 348 均 0 失败，双 release/R8、原签名/身份/scope/入口/快捷方式及禁止非小窗 Hook 的 DEX 核验通过；345 pass 为更早证据。仍为阶段产物，未做设备回归。

`004aa43` 已 commit 并 push 的 C2 [WindowControl](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowControl.java>)（6组测试）、C3a [LongBackGesture](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/LongBackGesture.java>)（5组）及 [OpenWaitState](<../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/OpenWaitState.java>)（4组）完整双单测 full 368 / window 363 零失败，基线/全部主机规则及归档接口检查通过；此阶段未重新发布 APK。

**仍剩5闭环**：导航 native ticket / pure WindowNavigation 与 Policy Object 签名改 facts、recovery boot/retry、tick lease/screen schedule、Host 不同入口 admission、BackBridge C3b handoff generation/idle/timeout。已有 Geometry/Rules/CornerGesture/GestureGate/History/LaunchCoverFlow 不重复重写；native AtomicFile/Parcel/WM/Binder 留适配侧不算业务未解耦。不是全链已解耦、独立版可用或 LOS 已兼容。 LOS 贡献需等我们 refactor 完成再 fork / adapt / test PR，经我们 review + 现设备回归后决定 merge；详见 [当前总览](<README.md>)。

## 1. 138 历史审计范围与读法

以下保留 `930a22c` / 138 的历史审计（含当时“未增加抽象/未拆分”等结论），不是当前实现状态。源码链接是现路径参考；旧函数内容已有变化，不是旧 snapshot 的精确内容，已移除不可靠源码行锚。

本页为 `main` 提交 `930a22c`（versionCode 138，0.9.48-fixes-test2）的**现状审计**，不新增功能、不表示其他 Android 发行版已经兼容。入口清单见 [java_init.list] 与 [scope.list]：小窗在 system_server、SystemUI、Pixel Launcher 三处协作，不在普通应用内安装 Hook，不依赖无障碍。Java 包仍为 `dev.local.sunwindowdemo`。

- 下文 `wm.*` 指 `com.android.server.wm.*`，`Tx` 指 `android.view.SurfaceControl.Transaction`，`AR` 指 `wm.ActivityRecord`，`WC` 指 `wm.WindowContainer`；未写返回值的条目以链接源码的实际成员为准。
- **核心**：位于 [SunWindowModule] 外层安装链，签名／安装失败会卸载其 `handles` 并记录 `DISABLED signature-preflight`。不是“所有子功能统一原子安装”。
- **局部可选**：自己的 try/catch／回滚链；缺失后保留其他路径。可选只描述代码故障边界，不等于缺少后体验／安全行为完全等价。
- **调用依赖**不是 Hook。[FrameworkAccess] 的 `method/field/call` 是精确参数反射与缓存，并不等于这些成员全部被拦截。完整反射成员以该类构造器和各功能安装器为准；本页按行为链列 Hook inventory、关键调用／字段及降级，不把少数成员冒充全部 ABI。
- 本页作者仅做源码审计及文档链接／格式检查；归档校验执行结果由 Lead 汇总。本页不报告新的构建、安装或实机验证结果，历史用户反馈不替代跨版本验证。

## 2. “应该怎样”与“怎样做到”：目前没有完全解耦

[Geometry]、[Rules]、[WindowPolicy]、[GestureGate]、[CornerGesture]、[RotationGate]、[MiniMagnet] 等已有无 Android framework 依赖的几何／布尔规则／手势状态判断；[verify_runtime.py] 会把其中一组直接交给 JDK 编译并运行 host checks。这是可复用逻辑的真实边界。

但 [WindowEngine] 同时保存 native task／activity 对象、Session 状态、WMS 锁、Handler、SurfaceControl 事务、恢复日志和平台反射；有些决策依赖当前对象身份而非稳定快照。[WindowPolicy] 虽不引用 framework 类型，仍接收 `Object` 身份，并有微信客户端 mode=5、其他 mode=1 的现存兼容规则。**不能把 FrameworkAccess 称作已实现的完整平台接口，也不能声称换一个反射类即可移植。**

| 事件输入（现状） | 状态／规则决策（现状） | 平台执行（现状） |
| --- | --- | --- |
| SystemUI 命令、长侧滑／角落流、通知正文 PendingIntent、分享原生 start | Wire 校验、Session／关联返回链、WindowPolicy 与入口候选判断；大部分编排仍在 WindowEngine | 原生 ActivityOptions／Task 配置、move/focus、事务遮罩、结果回报 |
| Task.prepareSurfaces、配置变化、窗口 finishDrawing、Shell collect/ready/finish | placement、RotationGate、LaunchCoverFlow、cover 可揭开条件 | task scale/crop/radius/alpha、TaskVisibilityGuard、TaskCover 与装饰层 |
| 锁屏／熄屏、安全窗口原生集合、宿主 lease 死亡 | screenSuspended、prioritySuspended、恢复／停放状态 | hide task 和自有 controls、临时焦点更改、journal 恢复；不提高安全窗口层级 |
| Insets／客户端配置出站、WindowState 输入资格 | owned task/token/IWindow 身份映射、逻辑视口 | 深拷贝出站配置与 Insets、控制窗口触区；不改无关应用或 WMS 缓存 |
| 边侧隐藏、应用睡眠／内部清理请求 | 显式设置、可见性、UID、lease、五分钟宽限 | 定向 lifecycle 谓词、临时电源白名单／有期限 wakelock、延期原始强停重放 |

若后续拆分，合理方向是先为单条链固定“事件快照 → 状态转移／效果意图 → 原生执行与结果”及失败恢复契约，保留纯规则测试，再隔离 platform 适配；**本次没有增加任何抽象、接口或替代执行器**。不能只按 ROM 名堆 if：Android API／framework 与 SystemUI、Launcher 各自的版本、精确 ABI、ART 内联和实际能力需分别验证。

## 3. system_server 核心安装链

安装来源：[SunWindowModule] 的 `onSystemServerStarting`。仅 `isSystemServer()` 且首次尝试安装；先独立安装熄屏建议、边缘过滤、传感器入口，然后创建 FrameworkAccess／WindowEngine，并先安装清理宽限与 continuation。后两者及前述独立功能不都在核心 `handles` 中，核心回滚不是模块全量动态卸载。

### 3.1 主 Hook inventory

| 精确目标（或受约束匹配） | 读／改与用途 | 失败边界 |
| --- | --- | --- |
| `wm.WindowManagerService.systemReady()` | after 原生，attach WMS、取 root／ATM／global lock，启动宿主通信与恢复 | 核心；attach 内另捕获 `ATTACH_FAILED` |
| `wm.Task.prepareSurfaces()`；`onConfigurationChanged(Configuration)` | after 原生，重新应用已接管 Session 展示／配置 | 核心 |
| `wm.Task.computeFreeformBounds(Rect,Configuration)` | 仅 owned task 填逻辑 bounds 并跳过原生；其他任务 proceed | 核心 |
| `wm.RecentTasks.isVisibleRecentTask(Task)` | 仅需要隐藏的已管理历史任务返回 false | 核心；Launcher 另有卡片过滤 |
| `wm.InsetsPolicy.updateSystemBars(WindowState,int,int,boolean)` | 保留原生调用；符合 owned immersive 保护条件时将第四参改 false | 核心；不是全局小白条沉浸 Hook |
| `wm.Task.moveTaskToBack(Task)` | owned 根返回映射为关闭／关联返回时返回 true，否则原生 | 核心 |
| `wm.WindowState.canReceiveTouchInput()` | owned 内容／普通窗入场背后触摸门控返回 false，否则原生 | 核心 |
| `wm.WindowState.canAffectSystemUiFlags()` | 有 Session 且 owned task 返回 false，避免迷你窗改变系统栏状态 | 核心 |
| `wm.TaskFragment.canBeResumed(ActivityRecord)` | `nativeResult OR keepVisibleResumed`，仅活的可见 owned 顶层 Activity | 核心；焦点与 lifecycle 不等同 |
| `wm.Transition.onTransactionReady(int,Tx)` | 原生之前观察／遮罩转场 | 核心 |
| `wm.Transition.buildFinishTransaction(Tx,TransitionInfo,DisplayContent[])` | 原生之后补 owned 呈现／mask 的 finish 事务 | 核心 |
| `wm.Transition.collect(WindowContainer)` | 原生前记录显示变换，原生后跟踪容器／mask | 核心 |
| `wm.Task.moveTaskToBackInner(Task,Transition)` | before/after 维护真正返回后台与关联状态 | 核心 |
| `wm.TransitionController.requestStartTransition(Transition,Task,RemoteTransition,List)` | 原生前记录 owned 转场请求，保留原生返回 | 核心 |
| `wm.ActivityStarter.handleStartResult(ActivityRecord,ActivityOptions,int,boolean,RemoteTransition,Transition,int)`，缺失时仅试末尾追加 `ActivityCallerState.CallerInfo` 的八参版本 | 原生前后识别真实 source/start/result，安排关联任务及快捷项归属；不重写 Intent flags | 核心；`mSourceRecord/mLastStartActivityRecord/mRealCallingUid` 也必须存在 |
| [ServerViewport] 出站全链（下一节） | owned 客户端一致视口 | 核心；安装异常向外传播 |

### 3.2 局部可选观察／改写 inventory

来源仍为 [SunWindowModule]，不意味着可以在任意 ABI 静默启用：

| 目标 | 行为与降级 |
| --- | --- |
| `WindowManagerService.updateNonSystemOverlayWindowsVisibilityIfNeeded(WindowState,boolean):void` + `mHidingNonSystemOverlayWindows:List` | after 不改变原生结果，只合并排队更新安全暂停。字段／方法任一不符则二者设 null，缺少**本次安全优先级适配**；并非已实现另一套同等安全检测 |
| `WindowState.finishDrawing(Tx,int):boolean` | after 通知真实绘制序号供 cover 稳定判断；失败 `TASK_COVER_DRAW_HOOK_UNAVAILABLE` |
| `WindowState.canReceiveKeys(boolean):boolean`；预检 `TaskFragment.resumeTopActivity(AR,ActivityOptions,boolean):boolean` | owned 被阻断窗口不可接键；预检成功置 visibleResumeReady。发生恢复调用异常会关闭该可选能力，不因此恢复整个 task |
| `ActivityRecordInputSink.getInputWindowHandleWrapper(boolean)`，字段 `mActivityRecord`，返回 wrapper 的 `setInputConfigMasked(int,int)` | 先原生计算，再对 blocked owned sink 写 NOT_TOUCHABLE=8；失败原生 sink 保留，不能声称 mini 非焦点本身即可阻断全部输入 |
| `ActivityRecord.shouldBeResumed(AR):boolean`、`shouldPauseActivity(AR):boolean` | 仅可见 owned mini 在原生判断基础上加 resume／抑制 pause；还检查 shouldMakeActive／canResumeByCompat；不全局强改任务 focusability |
| 上述 lifecycle 的 `makeActiveIfNeeded(AR)`、`shouldResumeActivity(AR)`、`relaunchActivityLocked(boolean,int)` | **deopt 调用点而非额外 Hook**；记录结果；局部安装抛错则卸载 paired lifecycle hooks |
| `android.window.BackAnimationAdapter.isAnimatable(int)` | owned 关联根 Back 抑制远端预测预览，内部 app 回调保留；缺失只失去此预览门控 |
| `Task.isResizeable(boolean)`，缺失仅试无参；`ActivityRecord.isResizeable():boolean` | 只对 owned 或 ThreadLocal 预检候选返回 true，不改 app manifest／系统开发者开关；paired 局部回滚 |
| `DisplayContent.onRequestedOverrideConfigurationChanged(Configuration)` | 原生前观察显示几何，尽早遮住旋转快照；缺失保留其他旋转观察路径 |
| `ActivityRecord.setRequestedOrientation(int)` | after 观察应用请求；失败不禁小窗 |
| `ActivityRecord.finishRelaunching()`；`activityResumedLocked(IBinder,boolean)` | after 布局诊断／恢复观察；独立失败不禁小窗 |
| `ActivityStarter.mRequest` → `Request.originatingPendingIntent`；`PendingIntent.getTarget()` | 不是 Hook；显式 PendingIntent 归属识别能力，失败只关闭该归属路径，不猜发起者 |

## 4. owned 客户端视口：system_server 出站边界

[ServerViewport] 不 Hook app Activity／ViewRoot；原生 task 仍是 mode 5。客户端配置 mode 通常映射成 1（微信保留 5，见 [WindowPolicy]），不是把系统所有 freeform 都伪装全屏。

| 精确目标／匹配规则 | 读取／改写内容与边界 |
| --- | --- |
| `android.app.servertransaction.{LaunchActivityItem,ActivityRelaunchItem,ActivityConfigurationChangeItem,MoveToDisplayItem,WindowStateResizeItem}` 构造器 | 只匹配首参为 `IBinder`（Activity）或 `IWindow`（resize）的非空构造器；每类必须至少一个。按参数类型映射 Configuration／MergedConfiguration／InsetsState，非仅凭同名任意重载；不是固定单一构造器签名 |
| `wm.WindowProcessController.scheduleClientTransactionItem(IApplicationThread,ClientTransactionItem)` | 只处理 ConfigurationChangeItem 且 `mConfigActivityRecord` 归属 owned task 的进程配置；新建 `ConfigurationChangeItem(Configuration,int)`，不改 display-wide 配置 |
| `wm.WindowManagerService.addWindow(Session,IWindow,WindowManager.LayoutParams,int,int,int,int,InputChannel,WindowRelayoutResult):int` | 唯一九参精确匹配。after 成功只映射 owned IWindow 的初次 Insets；不填它原本空的 mergedConfiguration |
| `wm.WindowManagerService.relayoutWindow(...)` | 在 declared methods 中要求含 IWindow 与 WindowRelayoutResult 且匹配数量恰为一；after 成功映射 owned 出站 mergedConfiguration／Insets。**当前不是完整固定参数签名验证**，移植需补实际 ABI 对照而非宣称任意版本兼容 |
| `android.view.IWindow.Stub.Proxy.insetsControlChanged(InsetsState,InsetsSourceControl.Array)` | direct 通知绕过 relayout，仍只映射 owned Binder 的 InsetsState |

依赖 `ActivityRecord.forTokenLocked(IBinder)`、task `forAllWindows(Consumer,boolean)`、MergedConfiguration 拷贝与 get/set、WindowConfiguration 的 rotation/maxBounds，以及 InsetsState／InsetsSource 复制／frame 操作。WMS 缓存／共享源先复制，只有 Binder out 参数保留 identity 再 set 映射结果。逻辑 display frame／cutout 与 IME 坐标按 owned placement 变换；无关任务保持原生。初次 add、resize、relayout、直接 Insets 缺一都会产生首帧／键盘不一致，因此目前该安装器不是随意可关的附加美化。

## 5. 独立 server 子链

### 5.1 根 Back 与关联返回

[LinkedBack] 局部安装三项：

1. `android.window.BackNavigationInfo.Builder.setOnBackInvokedCallback(IOnBackInvokedCallback)`：对已接管根的 native callback 包 Binder wrapper，依旧转发非本路径事务。
2. `wm.ActivityClientController.onBackPressed(IBinder,IRequestFinishCallback):void`。
3. `wm.ActivityClientController.finishActivity(IBinder,int,Intent,int):boolean`：只消费结果码为 0 且无 result Intent 的对应根返回；返回 false 防止活 Activity 被标记 finished，真实结果／内部页 finish 原生处理。

读取 IOnBackInvokedCallback.Stub 的 start/cancel/invoke transaction 常量、WindowState callback info／可见性、AR token。通过 `DisplayContent.registerPointerEventListener(WindowManagerPolicyConstants.PointerEventListener)` 观察提交的原生流（注册监听，不是 Hook）。Pending 原子引用有期限、UID 与根 token 身份约束，路由时清除／恢复 Binder calling identity。任一安装失败只卸载局部三项并记录 `LINKED_ROOT_BACK_HOOK_UNAVAILABLE`。

### 5.2 分享／原生启动路由

[ShareWindow] 是可选四 Hook 子链：`ActivityStarter.computeLaunchParams(AR,AR,Task)`、`resolveReusableTask(boolean):Task`、`computeTargetTask():Task`、`startActivityUnchecked(...)`。源码注释提到的 `setNewTask` 是返回 null 后继续触发的原生选择行为，不是额外 Hook。

`startActivityUnchecked` 首选 14 参：`(AR,AR,IVoiceInteractionSession,IVoiceInteractor,int,ActivityOptions,Task,TaskFragment,BalVerdict,NeededUriGrants,int,Transition,boolean,int):int`；仅缺失时试在 ActivityOptions 后插入 TaskDisplayArea、末尾追加 CallerInfo 的 16 参版本。通过 ThreadLocal shareLaunch／launchForeground 区分同一次 native start，复制 ActivityOptions，保留真实 Intent、URI grants、result 链及原生 start 判定。只对选定请求阻止复用来源 fullscreen task；安装器失败卸载已装局部 hooks。安装器、权限、系统选择器／文档／拨号等有明确排除，安装确认请求走原生 fullscreen options 而不是拉入小窗。

### 5.3 边侧隐藏继续运行

[WindowContinuation] 在 TaskFragment 与 Task 各解析并去重 `shouldSleepActivities():boolean`、`sleepIfPossible(boolean):boolean`，另 Hook `ActivityRecord.shouldBeVisibleUnchecked():boolean`；deopt `updateAndCheckVisibility(boolean,boolean)`。仅用户开启 keepEdgeAwake、活 lease、非停放／恢复／关闭／全屏转场／安全暂停、边侧隐藏 mini 才改谓词；shutdown 仍原生。不得拿这组 Hook 全局保活。

电源侧调用 `PowerExemptionManager.addToTemporaryAllowList(String,int,String,long)`（60秒）与有期限 PARTIAL_WAKE_LOCK（90秒），至多每30秒续期。能力／服务不可用时记录 unavailable；更新失败释放对应 wakelock，原生省电语义保留。原生睡眠和电源扩展是两个独立前提，不能把“Hook存在”当作后台永久运行保证。

### 5.4 清理宽限

[TaskCleanupGuard] 单独以最高优先级 Hook `com.android.server.am.ActivityManagerService.forceStopPackage(String,int):void`。仅被模块接管过的 package+user、内部异步维护清理适用；外部 Binder 强停、模块显式结束立即原生执行。真实可见页面／边侧隐藏保留，parked 视为不可见，离开保护后五分钟才重放已延期原请求；复核包 UID，ThreadLocal replay 防重入。`states` 有独立同步；检查可见性和执行重放不应拿着该锁嵌套进入 WMS。安装失败原生清理不变，不是免费稳定性保护。

## 6. SystemUI／Pixel Launcher 入口与输入

### 6.1 SystemUI 启动与长侧滑

[BackBridge] 仅 SystemUI 主进程，`Instrumentation.callApplicationOnCreate(Application)` after，主线程启动 [SystemUiHost]；也由 `BackPanelController.onViewAttached()` 补 connect。宿主初始化失败 cleanup/live=null，3秒后重连；不是创建新 Android service。

长侧滑局部核心四项：

- `com.android.systemui.navigationbar.gestural.BackPanelController.onMotionEvent(MotionEvent)`、`onViewAttached()`、`onDestroy()`。
- `...EdgeBackGestureHandler.dispatchToBackAnimation(MotionEvent)`。
- 依赖 `mView/backCallback`、`NavigationEdgeBackPlugin.BackCallback.cancelBack()`、handler 的 `mAllowGesture/mLogGesture/mInRejectedExclusion`。
- `DisplayBackGestureHandlerImpl.onInputEvent` 对应 adapter 的 `invoke(Object)` 必须成功 deopt；接口形状时仅选已知 `EdgeBackGestureHandler$$ExternalSyntheticLambda20`，不是扫描所有 lambda 猜测。

只延长原生已接纳的 Back 流，提交前 cancel 原生 predictive Back，并把匹配 UP 改 CANCEL；失败 proceed／清理，不截断无关流。Hook 安装失败卸载这四项，不等于前面已装的 host、通知等辅助链全部卸载。长侧滑受 `corner.longBackWindow` 独立配置控制。

辅助小窗相关 Hook（其他独立功能入口不在本页重复）：

| 来源 | 目标／用途 | 可选失败 |
| --- | --- | --- |
| [BackBridge] Shell finish | `com.android.wm.shell.transition.Transitions.onFinish(IBinder,WindowContainerTransaction)`，精确核对 mKnownTransitions／mMixpatchAnimations 与 ActiveTransition.mStartT/mFinishT/mMerged/mInfo | 只给匹配 owned Back 的原生最后一份 finish 事务追加 mask；缺失不改 Shell finish；不是强行 finish 所有转场 |
| [BackBridge] 截图观察 | ScreenshotController 唯一 `handleScreenshot` 三参且首参 ScreenshotData；`ScreenshotWindow.removeWindow()` | 只观察截图浮层优先级并隐藏相关自有入口；此处仅验证形状，不宣称全签名跨版本；局部卸载 |
| [NotificationWindow] | StatusBarNotificationActivityStarter synthetic `...Lambda7/6.run():void` 和 `...Lambda10/12.startPendingIntent(RemoteAnimationAdapter):int`，按 f$ 字段类型预检；deopt run | ThreadLocal 真实正文 click 内短暂关闭动画并恢复，只转发原 PendingIntent；排除通话／闹钟／全屏／分组概要／跨用户，缺失回原生通知点击 |
| [WindowTools] | `QSFactoryImpl.createTile(String):QSTile` after 捕获原生 factory；调用 `QSTileImpl.setTileSpec(String)`、`click(Expandable)` 触发录屏 | 无 factory／缺签名快捷操作返回失败，不造替代录屏实现；截图调用 InputManager.injectInputEvent(InputEvent,int)，非 Hook |

### 6.2 SystemUI 控制层不是应用内容窗口

[SystemUiHost] 用显示器0、原生 window context；入口宿主 type 2017（TYPE_STATUS_BAR_SUB_PANEL），[WindowControls] 拖柄／mini hit windows 使用 TYPE_APPLICATION_OVERLAY（2038）。`WindowManager.LayoutParams.setTrustedOverlay()` 必须存在，失败抛初始化异常；**不降级成不受信任覆盖层**，也不是系统告警窗口永远置顶。

控制触区优先单 root：反射 `ViewTreeObserver.OnComputeInternalInsetsListener`、`InternalInsetsInfo.setTouchableInsets(int)`、`touchableRegion`、`TOUCHABLE_INSETS_REGION`、`addOnComputeInternalInsetsListener`。这是 View 回调注册，不是 Xposed Hook。内容区域穿透；普通窗内容／可见拖柄从 mini Region 扣除，保留已捕获触摸流。预检／建窗失败回退到独立的内容触区和白条触区；回退重叠只保留最大未遮挡矩形，全盖禁触，不能表达所有不连通剩余区域。`dispatchTouchEvent=false` 不能把已命中的 WMS 事件重新投给下面的窗口。

### 6.3 Pixel Launcher

[LauncherGuard] 只匹配 `com.google.android.apps.nexuslauncher` 包及其进程，不是任意 Launcher3 ABI：

- `com.android.quickstep.TouchInteractionService.onCreate()/onDestroy()` 和 `TouchInteractionHandler.onInputEvent(InputEvent):void` 三项。仅已授权／lease存活的角落手指流、正确 display/device/downTime 才跳过 launcher 消费；其他输入原生继续。失败卸载三项、disconnect/gate.disable。
- [BackVisual] 可选 `LauncherBackAnimationController.applyTransform(RectF,float)` after 与 `onCancelFinished()`：保存有时效的真实 leash pose，只有 SystemUI UID 能查询／认领，认领后仅隐藏对应预测 leash。失败局部回滚，不猜窗口位置。
- [RecentsFilter] 可选 `RecentsView.applyLoadPlan(List,int)`，依赖 GroupTask.containsTask(int)/getTasks、reloadIfNeeded、mAppliedTaskListChangeId；只过滤单 task 历史组，保留运行 task stub 作为原生 Home/recents 动画身份，不过滤成组分屏。配置来源限 system UID+协议。

## 7. 必需的 native 能力、事务与恢复

### 7.1 接管前置条件与原生小窗冲突

[WindowEngine] 的 validate 要求原生 `mSupportsMultiWindow`／`mSupportsFreeformWindowManagement` 都为 true，task root+leaf+attached、parent 为 TaskDisplayArea、display=0、user=0、普通应用 activity type、非 forceOpaque、符合 bounds/mode override 及 freeform/display area 能力、无阻塞转场。scoped resize 只扩大当前候选／已接管任务的可调整资格；**不全局开启或禁用原生 Freeform**。

带原生桌面模式／厂商小窗的系统还可能同时管理 bounds、focus、always-on-top、caption、TaskOrganizer、Shell leash 或 input sink。当前没有通用“另一小窗管理器所有权协议”；ABI 成功不表示双方不会交替覆盖。适配时应验证选中 task 是谁管理、父层级／mode／leash 是否可支持，并对不明所有权保守拒绝或保留原生；不要为了避免冲突全局屏蔽系统 Freeform。多显示器／多用户／非叶根／分屏不在当前 validated 支持范围，不能按 ROM 名绕过条件。

### 7.2 Surface／状态依赖

[FrameworkAccess] 必需簇包括：Task bounds/mode/focus/AOT/config、DisplayContent focus/IME/stable bounds、TransitionController collect/request/no-animation 与 Transition targets/changes/startTx、AppCompatController.SizeCompatModePolicy 浮窗缓存、TaskSnapshotController、SurfaceAnimator leash、SurfaceControl crop/radius/scale/position、TaskDecoration preflight。常量 `TransitionInfo.FLAG_NO_ANIMATION` 明确要求 262144；不是值随意可替换。

`inPlayingTransition(WC)`、SurfaceFreezer.hasLeash 可选；缺失时回到更保守的 animating 判定，可能暂停更多展示。装饰排序调用 native `Transition.assignLayersForFinishTransaction(WC,Tx)`，在 playing/collecting/building transition layers 时不重排；不指定一个跨安全窗口的全局最高 Z。

[TaskVisibilityGuard] 持有确切 task Surface 和借出的 detached activity leashes，WM 锁内调用；mask 转交／释放后旧回调不得再夺所有权。alpha=0 不是禁触，因此 parked／screen／外部安全暂停还 native hide task 并门控 sink／keys。[TaskCover] 是临时 sibling subtree，buffer／真实 Activity 继续，SF 帧时钟驱动；仅完全不透明时复用真实呈现，揭开前刷新。ScreenDecorationsUtils 的所属显示器原生窗口圆角可用则用于 fullscreen 端点；失败记录 unavailable，不猜额外状态栏裁剪。

[TaskDecoration] 的 bar/dim 是 parent 下 sibling，白 backing 是 task 下最低 Z 的自有 ColorLayer：全逻辑 canvas、白色、无输入，随 task crop/corners/scale/alpha/hide；独立于 cover pose、bar/dim hide。安全暂停／parked／screen 显式禁用 backing，surface 更换回收自有 child，不 release task 原句柄。透明到外部的全部像素都将变白，深色仍白；没有 126px 高度或包名特例。

### 7.3 线程、锁、Binder 与失败恢复

- system_server 原生 Hook 可能从 Binder、WMS traversal、动画／显示线程进入；不能假设都在模块 Handler。attach 取 `WMS.mGlobalLock`；native task 遍历／修改、Session 与 native 身份检查、render/transition/mask 需沿现有锁边界。
- 模块 `HandlerThread("SunWindowDemo5",THREAD_PRIORITY_DISPLAY)` 驱动控制合并、恢复、report；其 Looper 上取 `Choreographer.getSfInstance()`，失败 fallback getInstance。renderFrame 在 global lock 内 beginFrame/apply/endFrame；a.transaction 有 frameTx 时共用，否则取 native pendingTx。非线程安全的 frameTx 不能移到并发执行器随意共享。
- 安全窗口 after Hook 只用 AtomicBoolean 合并，投 Handler 后拿 WM 锁；不在安全集合变化调用栈中直接抢全局焦点。判定同 display、可见、不同 UID：外部 task 隐藏自有展示／输入；同 task 权限保留真实 task 并临时允许焦点，仅撤自有遮罩／装饰。缺原生集合时不臆造包名白名单。
- SystemUI View／WindowManager 操作在主线程；Wire Binder 帧收件只验证 uid=1000、descriptor／protocol16并合并 main.post；设置读取在单线程 settingsWorker，成功后主线程套完整快照。Provider 失败可使用已有宿主完整缓存并退避重试，不能当作配置已实时同步。
- Server 控制 Binder 校验实际管理器／SystemUI UID，Back prepare/cancel/finish 仅 SystemUI UID；广播校验 shared identity 的发送 UID。COMMAND receiver 实际 `registerReceiver(...,null,handler,RECEIVER_EXPORTED)`，**没有广播注册权限过滤**；原注释“Permission is enforced”与调用不符，真实边界是接收时 `getSentFromUid()`／controlUid 及后续协议／身份检查，而非仅声明 CONTROL 权限即可自动保护。lease/token/protocol 共同约束会话，不能只凭 action 或包字符串授权。Launcher guard 状态仅接受 SystemUI UID+活 Binder；history 仅 system UID。
- [TaskCleanupGuard] 使用 states 独立锁，LinkedBack 用 AtomicReference／ThreadLocal，不能将它们等同 WMS 全局锁；native 回调／重放不能在持不相关锁时阻塞反向通信。
- `failure(Session,Throwable)` 先置 restoring，Handler 发起 recover，避免向 WM caller 抛出适配异常。恢复记录为 `/data/system/sunwindow-demo5.json`，另有 hidden history；恢复按任务身份逐项复原原 mode/bounds/AOT/config/forceTranslucent、surface 大小／crop／radius／focus并移除自有层。恢复未完成保留 journal，超过当前重试上限记录 RECOVERY_PENDING，不能为“成功”清空证据。
- restoreTask 在恢复 surface crop 前 remove decoration；forget/dispose 也覆盖只存在 backing 的情况。模块卸载 Hook 或宿主死亡不是 native surface 自动复原的替代品。启动健康计数和全量动态卸载仍未实现。

## 8. 证据分层与移植验证清单

### 8.1 已有静态归档与测试入口（不是本轮执行结果）

| 证据 | 实际覆盖／不能证明的内容 |
| --- | --- |
| [new-members.json]、[viewport-members.json] | 归档 framework SHA256 `89faef564a6b48459c5ffa39ff73523801481524b669493b5b054709cc0e734f`；services `3ace355c3bfc525cf0145088dc6bdcad37b0b09c1a163ad09a2276aa653f2de9`，API37成员库存／部分视口边界。存在成员不证明时序／输入／转场行为 |
| [verify_target.py] | 明确检查部分新增 API37 成员、addWindow/安全集合、rotation、Insets、notification、handoff、launch-input、continuation、Back finish 等。不是全量 FrameworkAccess 自动等价审计；其中 app Activity/ViewRoot 成员库存不表示当前有 app Hook |
| [notification-members.json]、[back-finish-members.json]、[edge-input-members.json] | 所用旧归档 SystemUI SHA256 `a4bf853b529f6ec7480409fa4f6ba53044a2e409f84c8f20bd320e928c883972` 的 synthetic lambda／Shell／输入形状。不能外推到别的 SystemUI 编译产物；运行时备选 lambda 编号也不因此已全部实测 |
| [handoff-members.json]、[launch-input-members.json]、[continuation-members.json] | 原生 start／任务选择／电源 API 的补充库存。实际采用哪种 overload 仍由精确预检决定，不能按“Android 17”直接承诺 |
| [verify_runtime.py]、[runtime-changes.json] | 不可变 Demo8.2 摘要来源与现代码变更原因、纯 JVM 几何／规则／visibility 检查；不能证明 ART Hook 生效 |
| [SystemPriorityTest]、[ViewportInsetsTest]、[ControlsOverlapTest]、[TaskBackdropTest] | JVM/Robolectric 的安全分流、复制映射、遮挡触区、child 生命周期回归，不验证设备窗口排序／secure flags 或 SurfaceFlinger 合成 |
| [SurfaceFrameTest]、[LaunchCoverFlowTest]、[TaskCleanupGuardTest]、[OwnedLaunchPolicyTest] | 事务／遮罩／清理与归属规则测试入口；本页不宣称该组全部通过，也不把历史已知失败隐去 |

目标适配应先记录 API level、构建指纹及 framework/services/SystemUI/Launcher 的实际 hash，核对成员参数、返回值、字段类型、常量语义、调用方内联，再做能力预检。Pixel Launcher 当前支持证据不覆盖任意 QPR2 Launcher；其他功能有 QPR2 路径也不能推导小窗 Launcher Hook 已兼容。

### 8.2 一条链一个可恢复验证闭环

1. **仅观察启动**：确认三进程 eligible/安装日志、核心与局部 unavailable、宿主 UID／协议／lease；不因 HOOKS_READY 推定 attach/host 已可用。
2. **接管与退出**：普通主用户主屏任务、native freeform 能力；检查未接管任务完全原生、原生桌面模式／厂商小窗所有权冲突、journal 恢复、失联／进程死亡。
3. **输入与生命周期**：normal/mini/边侧隐藏／parked、普通窗覆盖 mini、已捕获流、sink、键盘与焦点；可选续跑关闭／不可用均测试，不强称所有输入靠 alpha 解决。
4. **配置与转场**：初次 add、relayout、resize、直接 Insets、应用横竖屏、显示旋转、Home/recents、关联跳转和有结果返回；逐项检查 native start/finish 事务交接。
5. **系统优先级**：外部安装／确认、同 task 权限、键盘、锁屏／熄屏、截图浮层；保留原生安全 UI，不用提高自有层或吞安全输入“修复”。
6. **静态与真机结论分开**：归档脚本、host/Robolectric、构建、设备采样各记结果与构建身份。可选能力缺失要描述真实降级，核心能力／身份不明则不接管，不能借测试通过声称其他 ROM／版本全面兼容。

[java_init.list]: <../../app/src/full/resources/META-INF/xposed/java_init.list>
[scope.list]: <../../app/src/full/resources/META-INF/xposed/scope.list>
[SunWindowModule]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/SunWindowModule.java>
[FrameworkAccess]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/FrameworkAccess.java>
[WindowEngine]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowEngine.java>
[Geometry]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/Geometry.java>
[Rules]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/Rules.java>
[WindowPolicy]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowPolicy.java>
[GestureGate]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/GestureGate.java>
[CornerGesture]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/CornerGesture.java>
[RotationGate]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/RotationGate.java>
[MiniMagnet]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/MiniMagnet.java>
[ServerViewport]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/ServerViewport.java>
[LinkedBack]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/LinkedBack.java>
[ShareWindow]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/ShareWindow.java>
[WindowContinuation]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowContinuation.java>
[TaskCleanupGuard]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/TaskCleanupGuard.java>
[BackBridge]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/BackBridge.java>
[SystemUiHost]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/SystemUiHost.java>
[WindowControls]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowControls.java>
[NotificationWindow]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/NotificationWindow.java>
[WindowTools]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/WindowTools.java>
[LauncherGuard]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/LauncherGuard.java>
[BackVisual]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/BackVisual.java>
[RecentsFilter]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/RecentsFilter.java>
[TaskVisibilityGuard]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/TaskVisibilityGuard.java>
[TaskCover]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/TaskCover.java>
[TaskDecoration]: <../../app/src/main/java/dev/local/sunwindowdemo/features/floatingwindow/legacy/TaskDecoration.java>
[verify_target.py]: <../../tests/verify_target.py>
[verify_runtime.py]: <../../tests/verify_runtime.py>
[runtime-changes.json]: <../../tests/runtime-changes.json>
[new-members.json]: <../../tests/target/new-members.json>
[viewport-members.json]: <../../tests/target/viewport-members.json>
[notification-members.json]: <../../tests/target/notification-members.json>
[back-finish-members.json]: <../../tests/target/back-finish-members.json>
[edge-input-members.json]: <../../tests/target/edge-input-members.json>
[handoff-members.json]: <../../tests/target/handoff-members.json>
[launch-input-members.json]: <../../tests/target/launch-input-members.json>
[continuation-members.json]: <../../tests/target/continuation-members.json>
[SystemPriorityTest]: <../../app/src/test/java/dev/local/sunwindowdemo/SystemPriorityTest.java>
[ViewportInsetsTest]: <../../app/src/test/java/dev/local/sunwindowdemo/ViewportInsetsTest.java>
[ControlsOverlapTest]: <../../app/src/test/java/dev/local/sunwindowdemo/ControlsOverlapTest.java>
[TaskBackdropTest]: <../../app/src/test/java/dev/local/sunwindowdemo/TaskBackdropTest.java>
[SurfaceFrameTest]: <../../app/src/test/java/dev/local/sunwindowdemo/SurfaceFrameTest.java>
[LaunchCoverFlowTest]: <../../app/src/test/java/dev/local/sunwindowdemo/LaunchCoverFlowTest.java>
[TaskCleanupGuardTest]: <../../app/src/test/java/dev/local/sunwindowdemo/TaskCleanupGuardTest.java>
[OwnedLaunchPolicyTest]: <../../app/src/test/java/dev/local/sunwindowdemo/OwnedLaunchPolicyTest.java>
