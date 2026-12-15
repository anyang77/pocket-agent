---
name: android-usb-adb
description: 本机通过 USB/OTG 连接另一台安卓设备时，排查 adb devices 为空、离线、反复断连或等待授权。
---
仅用于本机作为 USB 主机的有线 ADB 故障。普通编译、无线调试和已正常连接的设备无需重置端口。

1. 先运行 `adb devices -l`。目标状态为 `device` 时保留连接；`unauthorized` 时保持服务稳定，请用户在目标设备上确认调试授权，再复查。不要反复重启服务。
2. 列表为空、`offline` 或反复断连时，先查本机：结合 `dumpsys usb`、`/dev/bus/usb`、真实 Type-C 端口的供电与数据角色、运行中的 ADB 服务及最近 `dmesg` 的 USB 枚举日志判断。对照目标 VID/PID 和设备节点，区分当前错误与旧日志。
3. `device not accepting address` 或 `error -71` 表示 USB 枚举阶段异常，先处理主机端，不要直接归因于目标 adbd。仅在用户同意短暂断开、确认端口支持切换、当前为 source+host 且没有其他正在使用的 USB 设备时，才可用 environment=root 尝试一次恢复。记录原状态，暂停 USB 数据，将该端口切到 sink+device，短暂等待，恢复 source+host 并重新启用数据。中途失败也要尝试恢复原状态并复查。不要改持久属性、重启手机或循环重置。
4. 重新核对 VID/PID 和新节点。只为所用 ADB 进程申请目标设备的 USB 访问权限，不要放开整条总线。若确认服务错过热插拔事件，优先重新扫描；必要时以 `ADB_LIBUSB=0` 仅重启所用的 ADB 服务。避免多个服务争用同一接口。
5. 再查 `adb devices -l`，分别报告 USB 枚举、节点访问、ADB 传输和目标端授权状态。只对确实观察到的状态下结论。
