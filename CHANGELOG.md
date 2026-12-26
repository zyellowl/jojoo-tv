# 版本记录 / Changelog

## [1.2.3](https://github.com/zyellowl/jojoo-tv/releases/tag/v1.2.3) · 2026-12-26

- 视频 App 投屏增加 PCM 缓冲容量，降低解码短暂停顿时音频队列耗尽的风险。缓冲暂停后清空旧的延迟读数，允许已校准的音轨立即重新核对时钟。跳转、清空音轨或切换片源仍会重新校准。
- DLNA playback requests more PCM buffer capacity to reduce audio starvation during short decoder stalls. A pause clears old latency readings while retaining the track’s calibration status. Flushing or replacing the track starts calibration from scratch.
- 包含 1.2.1 和 1.2.2 的同步修复。Includes the sync fixes in both test builds below. [测试记录 / Test results](tests/LONGPLAY.md)

## [1.2.2](https://github.com/zyellowl/jojoo-tv/commit/2e1de85) · 2026-12-26 · 测试版本 / Test build

- 对视频 App 投屏的普通 PCM 输出，每隔约 100 毫秒复查设备时钟。当音频设备的延迟突然变化时，连续确认三个读数后临时跟随设备的实际进度。保留 1.2.1 的长片和镜像改动。
- For regular PCM output during DLNA playback, recheck the device clock about every 100 ms. After three consistent readings confirm a change in output delay, temporarily follow the updated playout position. Includes the long-playback and mirroring changes from 1.2.1.
- [长片测试数据与限制 / Results and limitations](tests/LONGPLAY.md)

## [1.2.1](https://github.com/zyellowl/jojoo-tv/commit/2d817eed73a061f3187d06f88e6f8384e2881424) · 2026-12-26 · 测试版本 / Test build

- 点播在音画恢复稳定 15 秒后可再次处理后续偏移。对持续的小幅音频时间戳偏差提前校正。重新连接时保留两次恢复操作之间的冷却时间。
- 镜像在音频时间戳失效时使用已播放的采样位置，过滤单次时间跳变，让视频跟随高延迟音频输出。
- 增加三小时模拟时钟、长片时间点检查以及带编号的声画标记。[测试方法和结果](tests/LONGPLAY.md)

- On-demand playback can recover from later episodes after 15 seconds of stable sync. It corrects small persistent timestamp errors earlier and retains the cooldown across network retries.
- Mirroring falls back to the playback head when timestamps fail, rejects isolated clock jumps and follows higher-latency audio outputs.
- Added three-hour clock simulations, long-video checkpoints and matching marker IDs for sound and picture. [Method and results](tests/LONGPLAY.md)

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
