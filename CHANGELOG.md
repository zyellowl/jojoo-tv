# 版本记录 / Changelog

## [1.1.0](https://github.com/zyellowl/jojoo-tv/releases/tag/v1.1.0) · 2026-12-26

首次公开发布。支持 Android 8.0 及以上的 32 位和 64 位 ARM 设备。

- 系统开机或应用升级后恢复待命。支持在电视端关闭待命。
- DLNA 和 AirPlay 同时广播。镜像控制改用 TCP 17700，避免占用常见的系统接收端口。
- 未授予自动显示权限时可手动打开接收页面。支持 MP4、HLS 播放控制和临时断流续播。
- 增加专用 Android TV 模拟器的启动、发现、播放控制、镜像和断流测试。

First public release for 32-bit and 64-bit ARM devices running Android 8.0 or later.

- Boot and in-place updates start standby. A TV setting disables it.
- DLNA and AirPlay advertise concurrently. AirPlay control uses TCP 17700 to coexist with existing receivers on port 7000.
- Open the receiver manually without the optional special permission. MP4 and HLS playback support remote controls and recovery after temporary interruptions.
- Includes emulator tests for startup, discovery, playback, mirroring and interrupted streams.
