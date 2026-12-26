# 版本记录 / Changelog

## [1.2.0](https://github.com/zyellowl/jojoo-tv/releases/tag/v1.2.0) · 2026-12-26

- **视频投屏**　升级 Media3 至 1.9.4。对照采样数和播放时间，修正短音频缺口造成的持续偏移。跳转、换片和暂停时清理旧时钟数据。
- **屏幕镜像**　按音频实际输出进度调度视频。保留暂时写不下的采样，限制延迟堆积，重连后重新建立时钟。
- **验证**　新增同步闪光和提示音测试，覆盖连续播放和模拟音频缺口。详见[验证记录](tests/SYNC.md)。

- **DLNA video** updates Media3 to 1.9.4, compares decoded samples with playback timestamps and corrects persistent offsets after short audio gaps. Clock measurements reset across seeks, media changes and pauses.
- **Screen mirroring** schedules video using audio output progress, retains partial writes, bounds the live backlog and resets timing on reconnect.
- **Verification** adds synthetic flash and tone measurements for continuous playback and injected audio loss. See the [test report](tests/SYNC.md).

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
