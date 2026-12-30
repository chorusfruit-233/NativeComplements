# 小窗设备验收要点

## 0.10.0（147）斜滑面板打开 TIM

先把已有 TIM 小窗还原全屏，覆盖安装同类型的 147 调试签名包，LSPosed 中只启用一版并重启。无需勾选 TIM。

1. 重启后先在其他应用里斜滑打开面板，选择 TIM。检查启动后能保持小窗、文字比例正常、上下无裁切，能点开聊天并使用键盘。
2. 将 TIM 还原全屏，回桌面让它进入后台，再从面板打开。左右横放手机各试一次，检查聊天页仍按竖屏布局显示，底层应用不跟随旋转。
3. 分别从扇区、通知、当前全屏 TIM 长侧滑打开，再点桌面 TIM 图标还原全屏。验证已有小窗继续复用，无重复启动。

有异常时，在 Termux root shell 复现后运行以下命令。面板从后台启动时应有 `FULLSCREEN_LAYOUT_READY`、`panel=true`，默认分辨率的一加 6T 竖屏页应为 `canvas=1080x2340`。若页面始终没准备好会停止转换。

```sh
logcat -b main -b system -b events -d -v time -s SunWindowDemo5:I am_proc_died:I am_kill:I am_crash:I | grep -E 'OPEN_PHASE.*com\.tencent\.tim|FULLSCREEN_LAYOUT_|ENTRY_WAIT|ENTRY_READY|PRESENTED task=|BLOCKED|am_.*com\.tencent\.tim' | tail -n 25
```

## 0.10.0（146）顶部移动和重新打开应用

先将旧小窗还原全屏。覆盖安装同类型的 146 调试签名包，LSPosed 只启用一版，重启手机。以下步骤待真机验证。

1. 打开普通小窗，按住顶部短条，拖向四角再松手。检查拖动跟手，标题栏和返回按钮仍能点击。底部白条上滑收成迷你窗，单击迷你窗展开，检查能否返回刚才放置的位置。
2. 打开键盘再收起，检查位置恢复。切换两侧横屏和竖屏。拖动中旋转、加第二根手指或锁屏，确认旧手势停止，上下短条仍可用。
3. 开启「关闭小窗时结束应用」。在聊天或编辑页面输入一段测试草稿，不发送。回桌面点原应用图标，确认应用回到全屏、草稿保留、其他迷你窗不变。分别用普通窗、迷你窗和贴边隐藏的迷你窗复测。
4. 关闭「在多任务中隐藏小窗应用」，从最近任务卡片选择同一任务，确认全屏还原。通过通知进入其他会话、打开链接或从小窗菜单切换时，检查原有跳转行为没有改变。

如有异常，在 Termux 的 root shell 里复现后运行以下命令，仅保留相关模块事件。

```sh
logcat -d -v threadtime -s SunWindowDemo5:I | grep -E 'DIRECT_|CLOSE_REQUEST|CLOSE_END_APP|HISTORY_FULLSCREEN_RELEASED|RECOVERY_FAILED' | tail -n 25
```

## 0.10.0（145）一加 6T 横屏与多迷你窗

先还原原有小窗，覆盖安装同类型的调试签名包。LSPosed 中只启用一版，保留系统框架、系统界面及实际桌面等已有作用域，无需添加 TIM。重启手机后测试。以下场景待真机验证。

1. 在横屏视频或游戏上点一条 TIM 消息通知。确认小窗直达对应聊天页，停留 10 秒后还能输入草稿，前台应用保持横屏。左右横放各测一次，再测竖屏和长侧滑。
2. 横竖屏来回切换，包含横屏直接翻转 180°。检查底部白条是否水平、可上滑收起和下滑全屏。旋转期间松开拖动，确认没有原生自由窗口边框、错误触区或透明残留。
3. 关闭「双击空白处关闭」，点窗外的全屏应用，检查单击、滚动和双击都交给它，小窗继续悬浮。开启后单击仍透传，双击窗外只关普通窗。两次点击都会送达下层应用，选无破坏性的页面测试。
4. 依次开三个不同应用，每个上滑白条收成迷你窗，再开第四个普通窗。移动迷你窗，试同侧隐藏、还原、旋转和单独关闭。点迷你窗、白条或键盘不应触发窗外双击。
5. 开启「新开小窗时自动最小化」，展开一个迷你窗，确认原普通窗收起、其余迷你窗保留。关闭该选项再试，确认只替换原普通窗。任务数含关联页面，上限为 8。还原全部窗口，检查输入、系统栏和最近任务。

若横屏 TIM 仍退出，在 Termux 的 root shell 复现后运行以下命令。只需提供对应时间附近的模块事件和退出原因。

```sh
logcat -b main -b events -d -v threadtime -s SunWindowDemo5:I am_proc_died:I | grep -E 'FULLSCREEN_LAYOUT|NORMAL_LAYER|ROTATION_|PRESENTED task=|am_proc_died.*com\.tencent\.tim' | tail -n 30
dumpsys activity exit-info com.tencent.tim | grep 'process=com.tencent.tim reason=' | head -n 2
```

## 0.10.0（144）一加 6T、TIM 和 Gemini

先还原当前小窗，选与 143 或 142 同类型的 APK 覆盖安装。在 LSPosed 中只启用一版，保留已有作用域，不额外勾选 TIM、Gemini 或 Google 应用。重启手机，确认小窗、通知小窗和长侧滑已开启。首页显示 0.10.0，可用下方命令查看 versionCode。

### TIM 通知点击

1. 把 TIM 留在后台，在其他普通应用中点一条真实的 TIM 消息通知。确认小窗进入对应会话，停留至少 10 秒，无闪退、重载或重复跳转。下次冷启动时也复查一次。
2. 在聊天页输入草稿，弹出和收起键盘，缩成迷你窗、展开并还原全屏。确认草稿、输入框和触摸位置正常，无需发送消息。
3. 重新测试 TIM 首页和聊天页的长侧滑。若通知本来就跳回当前前台全屏任务，应保持系统原有的跳转方式。

### Gemini 长侧滑

1. 从桌面图标打开 Gemini 完整页面，侧边长滑并松手，确认小窗保留当前页面。检查键盘、迷你窗、返回全屏、最近任务和再次打开。无需提交内容。
2. 确认其他应用内打开的跨包子页面没有被当作根页面。长按电源键唤出的助手浮层不属于本次转换范围。

### Termux 只读检查

若仍失败，复现一次后立即在 Termux 的 root shell 逐行运行。只需对应问题的筛选结果，无需完整应用日志、账号或消息内容。

```sh
getprop ro.lineage.version
for app in dev.nativecomplements.module dev.nativecomplements.window; do echo "$app"; dumpsys package "$app" | grep -m 1 'versionCode='; done
```

TIM 点通知后检查 `WINDOW_LAUNCH_BOUND` 和 `FULLSCREEN_LAYOUT_READY` 的任务号是否一致，后者应包含 `notification=true`。已有窗口通常显示 `insets=window`，冷启动可以显示 `insets=display`。

```sh
logcat -b main -b system -b events -b crash -d -v threadtime -s SunWindowDemo5:I am_proc_died:I am_kill:I am_crash:I am_anr:I AndroidRuntime:E | grep -E 'FULLSCREEN_LAYOUT_|PRESENTED task=|(WINDOW_LAUNCH_BOUND|NOTIFICATION_NATIVE_FOREGROUND|ENTRY_LAYOUT_TX_CONFIG|OPEN_FAILED|am_proc_died|am_kill|am_crash|am_anr|AndroidRuntime).*com\.tencent\.tim([ ,:：]|$)' | tail -n 20
dumpsys activity exit-info com.tencent.tim | grep -F 'process=com.tencent.tim reason=' | head -n 2
p=$(logcat -b events -d -v raw -s am_proc_died:I | grep -F ',com.tencent.tim,' | tail -n 1 | cut -d, -f2)
[ -n "$p" ] && logcat -b main -b system -d -v threadtime -s Process:I | grep -F "Sending signal. PID: $p SIG: 9" | tail -n 3
```

- 核对同一任务的 `viewport=KEEP_FULLSCREEN`、`outgoing={mode=1`、原屏幕尺寸和可用区域。`ConfigurationChangeItem` 是应用进程的配置，`ActivityConfigurationChangeItem` 是页面的配置。系统可能只发送其中一项。
- `FULLSCREEN_LAYOUT_SKIP` 或 `UNAVAILABLE` 表示本次未取得可用布局，`RELEASE` 表示屏幕条件已改变。此时 TIM 沿用原生窗口配置。
- 若出现 `SIGNALED` 和 `status=9`，比对同一时刻、同一主进程 PID 的退出和信号记录。有些信号发送路径不产生日志，空结果无法确定发送方。

Gemini 长侧滑后查看 `BACK_HOST_BOUND`、`BACK_ADMITTED`、`BACK_HANDOFF` 和 `PRESENTED`。这些事件用于确认经过了哪些步骤，仍需检查实际操作是否正常。

```sh
logcat -b main -b system -d -v threadtime -s SunWindowDemo5:I BackLong:I | grep -E 'BACK_(HOST_|ARMED|PREPARE|ADMITTED|REJECTED|HANDOFF|CANCEL_|TRANSITION_)|GESTURE_FAILED|ENTRY_WAIT|BLOCKED|CONVERT_ORIENTATION|PRESENTED task=' | tail -n 20
```

## 常规小窗场景

preview20 已收到用户正面反馈。下列条目用于后续修改时选择相关场景，不要求每次完整重复。

1. mini 运行时打开和退出另一前台应用，检查内容是否继续更新；展开后检查输入、桌面退出动画与最近任务位置。
2. mini 长按菜单：按钮位于窗内，静音只影响受管应用，切换大小后仍可操作。
3. 微信、支付宝、QQ 等主应用与关联页面之间打开、返回，检查转场、层级和触摸。
4. 普通小窗与mini锁屏后解锁，检查原窗口状态和输入；锁屏上不显示小窗内容。
5. 下拉回全屏后打开其他小窗，检查最近任务恢复与新窗口层级。
6. 通知、实时通知、状态栏取色、应用方向与固定浅色操作条。

安装、重启和LSPosed配置由用户操作。保留三个系统作用域，不增加普通应用作用域。出现问题后再按具体场景采集，主机检查不代替真机结果。
