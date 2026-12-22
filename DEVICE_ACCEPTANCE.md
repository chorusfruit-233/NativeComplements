# 小窗设备验收要点

## 0.10.0（143）一加 6T 与 TIM

先还原当前小窗。已装 142 时，用同一类型的 143 调试签名包直接覆盖，保留设置。若仍在 141，参见[安装提示](<README.md>)。在 LSPosed 里只启用测试版本，不勾选 TIM。重启手机后确认小窗和长侧滑均已启用。应用首页只显示 0.10.0，可用下方第二行确认安装包的 versionCode 为 143。

1. 在 TIM 首页长侧滑并松手，停留至少 10 秒。确认仍是刚才的页面，能点按、滚动、拖动，无退出或重新加载。
2. 从聊天页重复。输入一段无需发送的草稿，弹出和收起键盘，调整小窗大小，切换迷你窗，再还原全屏。检查草稿、输入框、首尾内容、触摸位置和返回是否正常。
3. 再次转小窗后旋转屏幕，确认没有继续套用旧方向的尺寸。在 TIM 和浏览器之间打开链接、返回，再用其他应用长侧滑。若使用微信，复查其小窗布局。
4. 另测关闭小窗、锁屏恢复和最近任务。完整版可复查通知、横屏双栏、桌面图标及来电拦截。此次修改不接管系统分屏。

若 TIM 仍退出，复现一次后立即在 Termux 的 root shell 中逐行粘贴下面的只读命令。只需对应时段的筛选结果，不需要完整日志、聊天内容或账号信息。

```sh
getprop ro.lineage.version
for app in dev.nativecomplements.module dev.nativecomplements.window; do echo "$app"; dumpsys package "$app" | grep -m 1 'versionCode='; done
logcat -b main -b system -b events -b crash -d -v threadtime -s SunWindowDemo5:I BackLong:I am_proc_died:I am_kill:I am_crash:I am_anr:I AndroidRuntime:E | grep -E 'FULLSCREEN_LAYOUT_|BACK_(ADMITTED|HANDOFF)|PRESENTED task=|ENTRY_LAYOUT_TX_CONFIG.*package=com\.tencent\.tim |(am_proc_died|am_kill|am_crash|am_anr|AndroidRuntime).*com\.tencent\.tim([ ,:]|$)' | tail -n 20
dumpsys activity exit-info com.tencent.tim | grep -F 'process=com.tencent.tim reason=' | head -n 2
p=$(logcat -b events -d -v raw -s am_proc_died:I | grep -F ',com.tencent.tim,' | tail -n 1 | cut -d, -f2)
[ -n "$p" ] && logcat -b main -b system -d -v threadtime -s Process:I | grep -F "Sending signal. PID: $p SIG: 9" | tail -n 3
```

- `FULLSCREEN_LAYOUT_READY` 表示已记录全屏布局。核对同一任务的 `viewport=KEEP_FULLSCREEN`、`outgoing={mode=1`、原屏幕尺寸和可用区域。`ConfigurationChangeItem` 是应用进程的配置，`ActivityConfigurationChangeItem` 是页面的配置。系统可能只发送其中一项。
- `FULLSCREEN_LAYOUT_SKIP` 或 `UNAVAILABLE` 表示本次未取得可用布局，`RELEASE` 表示屏幕条件已改变。此时 TIM 沿用原生窗口配置。
- `PRESENTED` 只说明窗口已呈现。若出现 `SIGNALED` 和 `status=9`，比对同一时刻、同一主进程 PID 的退出和信号记录。最后两行用最近一次主进程死亡事件查找信号日志，有些信号发送路径不产生日志，空结果无法确定发送方。

## 常规小窗场景

preview20 已收到用户正面反馈。下列条目用于后续修改时选择相关场景，不要求每次完整重复。

1. mini 运行时打开和退出另一前台应用，检查内容是否继续更新；展开后检查输入、桌面退出动画与最近任务位置。
2. mini 长按菜单：按钮位于窗内，静音只影响受管应用，切换大小后仍可操作。
3. 微信、支付宝、QQ 等主应用与关联页面之间打开、返回，检查转场、层级和触摸。
4. 普通小窗与mini锁屏后解锁，检查原窗口状态和输入；锁屏上不显示小窗内容。
5. 下拉回全屏后打开其他小窗，检查最近任务恢复与新窗口层级。
6. 通知、实时通知、状态栏取色、应用方向与固定浅色操作条。

安装、重启和LSPosed配置由用户操作。保留三个系统作用域，不增加普通应用作用域。出现问题后再按具体场景采集，主机检查不代替真机结果。
