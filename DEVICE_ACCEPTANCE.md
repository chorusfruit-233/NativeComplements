# 小窗设备验收要点

## 0.10.0（142）一加 6T 与 TIM

建议先保留旧版设置。若已装 141 完整版，可另装 142 独立小窗版，反向也可。先还原当前小窗，在 LSPosed 里只启用测试版本，重启后按需开启小窗和长侧滑。两版的设置独立。fajita 的桌面为 `com.android.launcher3`，无需勾选 TIM。

1. 在 TIM 首页长侧滑，松手后停留至少 10 秒。应保持登录和当前页面，窗口可点按、拖动，主进程持续存活。
2. 从聊天页重复，在小窗中弹出和收起键盘，调整大小，再回到全屏。检查草稿、点击位置、返回和最近任务是否正常，无需发送任何消息。
3. 在 TIM 和浏览器之间打开链接、返回，再用一个普通应用长侧滑，确认彼此的窗口配置未串用。若使用微信，复查其小窗布局。
4. 单独测试关闭小窗、锁屏恢复及停用模块后的原生全屏行为。完整版另测通知、横屏双栏、桌面图标及来电拦截。

若 TIM 仍退出，复现一次后在 Termux 的 root shell 运行下列只读命令。只需保留对应时段的模块及系统事件，避免分享完整应用日志和聊天内容。

```sh
getprop ro.lineage.version
logcat -b main -b system -b events -b crash -d -t 20000 -v threadtime \
  -s SunWindowDemo5:I BackLong:I am_proc_died:I am_kill:I am_crash:I am_anr:I AndroidRuntime:E \
  | grep -E 'BACK_(ADMITTED|HANDOFF)|PRESENTED task=|ENTRY_LAYOUT_TX_CONFIG.*package=com\.tencent\.tim |(am_proc_died|am_kill|am_crash|am_anr|AndroidRuntime).*com\.tencent\.tim([ ,:]|$)' \
  | tail -n 25
dumpsys activity exit-info com.tencent.tim | grep 'process=com.tencent.tim reason=' | head -n 2
```

`viewport=NATIVE` 表明本次配置按原样传给 TIM。`PRESENTED` 仅表示窗口已呈现。若看到 `SIGNALED` 且 `status=9`，还需结合相同时段的系统事件判断信号来源。

## 常规小窗场景

preview20 已收到用户正面反馈。下列条目用于后续修改时选择相关场景，不要求每次完整重复。

1. mini 运行时打开和退出另一前台应用，检查内容是否继续更新；展开后检查输入、桌面退出动画与最近任务位置。
2. mini 长按菜单：按钮位于窗内，静音只影响受管应用，切换大小后仍可操作。
3. 微信、支付宝、QQ 等主应用与关联页面之间打开、返回，检查转场、层级和触摸。
4. 普通小窗与mini锁屏后解锁，检查原窗口状态和输入；锁屏上不显示小窗内容。
5. 下拉回全屏后打开其他小窗，检查最近任务恢复与新窗口层级。
6. 通知、实时通知、状态栏取色、应用方向与固定浅色操作条。

安装、重启和LSPosed配置由用户操作。保留三个系统作用域，不增加普通应用作用域。出现问题后再按具体场景采集，主机检查不代替真机结果。
