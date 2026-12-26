# 网络和隐私 / Network and privacy

本应用面向可信家庭局域网。DLNA 允许同网设备发起播放、发送控制请求、查询媒体地址。镜像接收不要求 PIN。开启后台待命会延长接收服务可访问的时间。公开场所或共享网络请关闭待命并退出，不要配置公网端口转发。

Use jojoo only on a trusted LAN. A local DLNA controller can start playback, send commands and read the current media URL. Screen mirroring has no PIN. Standby extends the time the listeners are reachable. Disable standby and leave the app on shared networks. Do not expose the listener ports to the internet.

| 权限 / Permission | 用途 / Purpose |
| --- | --- |
| INTERNET, ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE, CHANGE_WIFI_MULTICAST_STATE | 访问片源、选择接口及设备发现 / Fetch media, select an interface and receive multicast discovery |
| RECEIVE_BOOT_COMPLETED, FOREGROUND_SERVICE, FOREGROUND_SERVICE_CONNECTED_DEVICE | 开机及更新后启动局域网接收服务 / Start the LAN receiver after boot and app updates |
| WAKE_LOCK | 播放期间配合播放器维持网络连接 / Support networking during playback |
| SYSTEM_ALERT_WINDOW | 可选。允许收到投屏后尝试打开播放器。可在系统设置撤回 / Optional permission for displaying an incoming cast. Revoke it in system settings |

报告安全问题时，请使用 GitHub 的 [私密安全报告](https://github.com/zyellowl/jojoo-tv/security/advisories/new)。请勿在公开 issue 中发布敏感信息。

For security concerns, use [private vulnerability reporting](https://github.com/zyellowl/jojoo-tv/security/advisories/new). Keep sensitive details out of public issues.
