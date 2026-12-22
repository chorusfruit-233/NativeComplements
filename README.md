# 类原生补全计划 · NativeComplements

给类原生 Android 补上一些日常用得上的功能：小窗、弹幕通知、快捷建议、图标适配、来电拦截、防摇一摇、边缘防误触，以及通知与控制中心调整。

使用原生 Android 设置风格，支持系统动态颜色和深色模式。不依赖无障碍服务，不接管默认拨号或桌面，也不需要给普通应用逐个添加作用域。

> **0.10.0（144）** 完整版与独立小窗版共用小窗逻辑。已核对一加 6T（fajita）LineageOS 22.2 / 20261215。用户确认 143 能将 TIM 当前页转为小窗。144 增加 TIM 通知点击和 Gemini 长侧滑适配，待真机复测。[适配证据与范围](<docs/adaptation/system-features.md>)

## 下载与交流

- [下载 APK（蓝奏云）](https://wwbgq.lanzn.com/ig6EA4fq7qrg)，密码：`1sf2`
- [GitHub 源码](https://github.com/AIXINJUELUOAI/NativeComplements)
- QQ 交流群：**1091986001**

## 安装要求

需要已 root、安装兼容现代 libxposed API 101 的 LSPosed 环境。接口证据覆盖已归档的 API37 构建及指定的 fajita LineageOS 22.2 / API35 构建；最低安装版本为 Android 14，但能安装不等于所有功能可用。

1. 安装 APK，在 LSPosed 中启用“类原生补全计划”。
2. 按模块声明启用可用宿主：**系统框架、系统界面、受支持桌面**；完整版另含 **Telecom**。
3. 自行重启手机后，进入模块按需开启功能。

完整版声明 `system`、`com.android.systemui`、`com.google.android.apps.nexuslauncher`、`com.android.launcher3`、`com.android.server.telecom`；小窗版不含 Telecom。这份 LineageOS 的 Trebuchet 实际包名是 `com.android.launcher3`。其他桌面不代表已适配，小窗仍要求系统原生 Freeform 能力，模块不自动改设置。

**安装提示**　144 沿用 142、143 的调试签名，选同类型 APK 可直接覆盖并保留设置。140、141 和原发行版证书不同，无法直接覆盖。先将现有小窗还原为全屏，在 LSPosed 中只启用一版并重启。两版设置独立，新安装需开启小窗和所需的入口。无需勾选 TIM、Gemini 或 Google 应用。

## 功能全览

### 小窗

基于系统 freeform 的真实任务小窗，提供类似 Flyme 的小窗使用体验。

- 从屏幕角落斜向滑动呼出扇形菜单，自选常用应用与快捷功能。
- 普通小窗、迷你窗及贴边隐藏；迷你窗双击回全屏，长按调整大小或单独静音。
- 可按设置将通知点击、链接、分享和跨应用跳转交给小窗处理。
- 普通小窗采用固定位置，支持竖屏底部键盘避让与横屏布局。
- 菜单集成 Wi-Fi、免打扰、截屏、录屏、亮度、音量、媒体控制等快捷操作。

不同应用对多窗口、输入和方向变化的兼容性不同，不保证全部场景一致。

### 弹幕通知

把选定应用的通知以滚动弹幕显示，减少对当前操作的打断。

- 逐应用开关，保留最近 100 条本地弹幕记录。
- 键盘、锁屏和相关系统浮层等场景按规则暂停或隐藏。
- **弹幕成功显示并记录历史后，才取消对应原通知**，不是投递前拦截；不保证消除原生通知到达瞬间的横幅，提示音和震动仍由系统处理。

### 快捷建议

按场景提供手电筒、本次常亮、蓝牙连接、验证码、链接口令、地点与屏幕旋转等建议按钮。

- 支持调整按钮大小、位置和显示时长，长按拖至关闭区域可隐藏本次提示。
- 验证码可逐位输入；链接和地图可按设置使用小窗打开。
- 旋转建议沿用系统原生目标方向、点击及撤销逻辑。

部分建议和应用输入框仍需更多实机测试；纯口令仅打开对应应用，不保证直达内容。

### 图标适配

支持导入本地图标包，或使用算法补全图标前后景。

- 逐应用设置彩色图标、莫奈单色图标及通知小图标。
- 支持约定目录结构的 ZIP、文件夹及部分 MTZ 内层图标包。
- 可刷新适配的桌面图标缓存，无需清除桌面数据。

算法处理不保证每个图标都有理想效果。图标适配思路参考了 Opticon 等项目；具体复用资源与授权说明见 [NOTICE.md](<NOTICE.md>)。第三方图标素材不随本项目提供，请自行前往 [完美图标计划](https://github.com/pzcn/Perfect-Icons-Completion-Project) 获取，并遵守其授权要求。

### 来电拦截

按 SIM 卡槽设置全部来电、号码规则及陌生号码拦截，支持 SIM2 跟随 SIM1。

- 号码规则支持 `*` 通配符，例如 `952*`。
- 可开启三分钟重复来电豁免，仅豁免陌生号码规则，不绕过全部拦截、手动规则或系统原有拒绝。
- 拦截记录保留最近 200 条，不接管默认拨号角色。
- 陌生号码判断需要通讯录权限；权限不足或查询失败时，该规则保守放行。

**已知反馈：**有设备在开启来电拦截、智能 5G 和 Wi-Fi 的条件下出现 SIM 服务反复变化。日志确认智能 5G 策略参与循环；关闭智能 5G 后再切换飞行模式，用户反馈恢复稳定，但尚未证明是模块与智能 5G 的直接冲突，也未完全排除间接影响。若遇到类似问题，建议先关闭相关功能并反馈；切换飞行模式会暂时中断通信，请自行判断操作时机。

### 加速度传感器控制（防摇一摇）

按应用限制加速度传感器，支持允许、进入前台前 7 秒限制和始终限制。

用于减少部分“摇一摇”广告跳转，**不是通用广告拦截，也不会移除所有开屏广告**；限制传感器可能影响应用正常的体感功能。

### 边缘防误触

左右边缘分别调整禁触宽度、覆盖高度及位置，可预览实际区域。

这是固定区域触摸屏蔽，不是智能手掌识别。实际效果和多指兼容性因场景而异，区域内正常点击也可能被屏蔽，建议按需尝试。

### 通知与控制中心

- **横屏双栏**：在已适配的原生面板上调整通知与控制中心横屏布局，不改 DPI。
- **状态栏位置**：在 −32～+32 dp 范围内调整图标垂直位置，不改变状态栏高度或刘海参数。
- **信号显示调整**：按指定分档调整适用的 5G 信号格，**只改变显示，不增强信号，不提高网速，也不修改网络策略**。

## 隐私与反馈

通知、短信、剪贴板及通讯录相关能力仅用于用户开启的对应功能，在本机处理，不上传相关内容。弹幕历史与拦截记录会在本机保存，可在模块内清空；这不等于“完全不读取或存储通知内容”。

“关于 → 诊断日志”支持主动开始记录、复现、停止并导出有限的模块事件，不是完整系统日志，也不会自动上传。反馈时请说明机型、ROM／Android 版本、模块版本和复现步骤，公开日志前注意检查个人信息。

## 最近更新

**0.10.0 / code144**

- 从通知打开 TIM 时保留全屏布局，支持聊天页还没有主窗口的情况。保留通知原有的会话跳转。
- 长侧滑支持 Gemini 这类由宿主应用显示根页面的任务。手势期间若任务或页面已切换，取消接管。[设备复测与 Termux 命令](<DEVICE_ACCEPTANCE.md>)

**0.10.0 / code143**

- 长侧滑转换当前 TIM 时，沿用全屏页面的尺寸和系统栏区域，按原比例缩放。保留实时键盘避让，恢复全屏后停止转换。
- 此调整仅用于模块的小窗功能。系统分屏、其他应用和外部链接的处理方式不变。[TIM 复测步骤与精简日志](<DEVICE_ACCEPTANCE.md>)

**0.10.0 / code142**

- 核对 LineageOS 22.2 的 20261215 系统镜像、SystemUI、Trebuchet 和 Telecom，保留 20261110 与草稿 SystemUI 的检查。
- 让 TIM 收到系统原生多窗口状态和显示尺寸。跨应用跳转时按窗口实际所属的页面处理，保留小窗触摸和键盘避让。[TIM 设备复测](<DEVICE_ACCEPTANCE.md>)

**0.10.0 / code141**

- 长侧滑使用 Android 15 实际持有返回转场的 Shell 对象，等该对象空闲后接管当前任务。手势和直接打开小窗使用后端预检与任务原生 Freeform 检查决定是否接管。

**0.10.0 / code140**

- 按用户提供的 fajita LineageOS 22.2 ROM 核对 framework/services、SystemUI、Trebuchet 与 Telecom，补充旧版原生接口和宿主身份，保留 current/QPR2 路径。
- 同源 full/window 两个 release/R8 安装包采用独立的本地 Android Debug 证书；接口检查、单元测试与真机结果分别记录于[适配说明](<docs/adaptation/system-features.md>)。

**0.9.48-fixes-test2**

- 按用户授权为小窗任务增加低层白色背板，填充透明内容区，继承任务圆角和裁剪，不猜顶部高度或覆盖真实内容。整个任务透到外部的透明区都会变白，深色模式仍白，实际效果待用户验证。
- 小窗菜单及启动／变换遮罩在缺少模块和原生 mono 时后台强制转换图标，照片保留明暗；不改变抽屉图标策略。
- 保留 0.9.47 用户已反馈正常的沉浸、安全确认优先级与重叠触控修复。新版针对性测试、原签名 Release 与三个系统作用域检查通过；全量 311 项中 4 项既有 SurfaceFrameTest 失败，未宣称全量通过。
- 当前仅推进[项目接入梳理](<docs/adaptation/README.md>)，尚未实现独立小窗版、Freeform 总开关前置校验或 Alive 适配；后续功能版本计划进入 0.10.0。

历史变更可查看 [Git 提交记录](https://github.com/AIXINJUELUOAI/NativeComplements/commits/main) 和 [版本标签](https://github.com/AIXINJUELUOAI/NativeComplements/tags)。

## 开发与构建

单 app Gradle 模块，Kotlin／Java + Jetpack Compose Material 3。需要 JDK 17+、Android SDK `android-37.0`、Gradle Wrapper 8.14.4。源码命名空间保留 `dev.local.sunwindowdemo`，应用 ID 为 `dev.nativecomplements.module`。

```powershell
.\gradlew.bat --no-daemon --console=plain :app:assembleRelease
python -X utf8 tests/verify_runtime.py
python -X utf8 tests/verify_target.py
python -X utf8 tests/verify_stacked_signal.py
python -X utf8 tests/package_release.py
```

归档目标检查依赖本地系统文件，不随源码发布；缺少归档时不代表检查已通过。打包脚本沿用本地升级签名，校验身份与作用域，仅输出 APK，不安装或操作设备；签名不提交 Git，新开发环境需自行配置。APK 不随源码仓库保存。

管理界面按功能组织，小窗运行代码保留 Demo8.2 包路径；不可变原始基线及变更登记用于回归检查，不能当作临时文件清理。开发约定见 [AGENTS.md](<AGENTS.md>)，小窗实机检查要点见 [DEVICE_ACCEPTANCE.md](<DEVICE_ACCEPTANCE.md>)。

准备适配 LineageOS 等其他系统或拆分小窗时，请先读[跨系统接入索引](<docs/adaptation/README.md>)与[现有架构](<docs/adaptation/architecture.md>)，再按[小窗 Hook 边界](<docs/adaptation/floating-window.md>)、[其他系统功能](<docs/adaptation/system-features.md>)和[独立产物依赖](<docs/adaptation/standalone-window.md>)提交小步 PR。本轮文档不表示已经完成解耦或增加 ROM 支持。

## 授权与致谢

感谢 AOSP、libxposed、SunOS／The Nameless-AOSP Project、Google Material Symbols 及相关开源项目。涉及资源和实现的来源、授权及修改说明见 [NOTICE.md](<NOTICE.md>) 与 [LICENSE](<LICENSE>)。

本项目不隶属于 Flyme 或上述第三方项目，不包含完美图标计划素材包，也不在发布 APK 中打包反编译的系统实现。
