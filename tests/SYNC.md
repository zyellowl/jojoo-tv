# jojoo 1.2.0 · 音画同步 / A/V sync

2026-12-26 · Android TV 12 ARM64 emulator · H.264 25 fps · AAC stereo 48 kHz

## 视频 App 投屏 / DLNA

每秒在同一时间产生一次白色方块和短提示音。独立 DLNA 控制器将 HLS 点播地址交给电视。模拟器录制视频和音频输出，脚本按录制帧时间戳计算「闪光开始时间减去提示音开始时间」。正数表示声音先到。播放器进度只用于确认持续播放。

Each second, a white rectangle and a short tone start together. An independent DLNA controller hands an HLS URL to the receiver. The measurement uses recorded video and audio timestamps. Positive values mean the sound came first. The controller’s position counter checks progress only.

| 测试 / Test | 各窗口中位数，毫秒 / Window medians, ms | 相对首窗最大变化 / Largest change |
| --- | --- | --- |
| 1.1.0 · 三处音频缺口 / Three audio gaps | −59.4, +84.8, −43.5, +74.0 | 144.3 ms |
| 1.2.0 · 三处音频缺口 / Three audio gaps | +70.2, +76.1, +72.6, +86.2 | 16.0 ms |
| 1.2.0 · 连续播放 / Continuous playback | +54.5, +65.7 | 11.2 ms |

- **缺口测试**　在约 20、44、68 秒处各去掉 6 个 AAC 包，每处缺少 128 毫秒音频，保留原时间戳。比较录制第 5、27、51、75 秒起各 13 秒内的中位数。1.1.0 在第二处缺口后短暂恢复，到第三处又偏移。1.2.0 日志中三处均有校正记录。
- **Gap test** removes six AAC packets at each of three points near 20, 44 and 68 seconds, preserving the timestamps. Each gap is 128 ms. The four 13-second windows begin at recording seconds 5, 27, 51 and 75. The older version recovered after the second gap and lost sync again at the third. The new player logged three corrections.
- **长测**　录制 378.6 秒，播放器进度到达 376 秒，检测到 376 次闪光和 378 次提示音。比较最初 20 组与最后 20 组标记。模拟器使用 30 fps 录屏，声音按 10 毫秒窗口检测。输出和录制链路本身会引入延迟。测试衡量同一轮里的变化，无法给出实体电视的绝对音画误差。
- **Continuous playback** The run lasted 378.6 seconds, reached media position 376 seconds and detected 376 flashes and 378 tones. The comparison uses the first and last 20 markers. The recorder targets 30 fps and audio detection uses 10 ms windows. Output and capture add their own delay. This test measures changes within a run and cannot establish absolute speaker-to-screen latency on a physical TV.

最终缺口测试在第二台同配置模拟器上完成，使用独立的本机控制和媒体端口。95 次闪光和 95 次提示音均被检测到。两次录制的起始延迟不同，因此表格比较每轮相对自身起点的变化。

The final gap run used a second AVD of the same type with separate host ports. All 95 flashes and 95 tones were detected. Initial recording offsets differ, so each run is compared to its own baseline.

长测将每次闪光和时间上最接近的提示音配对。两次提示音没有对应的闪光。画面相对声音的时间差中位数为 +59.0 毫秒，绝对时间差的 95 分位为 97.3 毫秒，个别偏差达到约 295 毫秒。长测通过表示首尾变化较小，不能排除瞬时卡顿或固定延迟。另测 MP4 暂停、跳转、继续、音量、静音、停止及切换至 HLS 均通过。

The long run pairs each flash with its nearest tone. Two tones had no corresponding flash. The signed median was +59.0 ms, the 95th percentile of the absolute offsets was 97.3 ms and the largest absolute offset was about 295 ms. A small start-to-end change can coexist with fixed latency or momentary stalls. Separate MP4 pause, seek, resume, volume, mute, stop and switch-to-HLS checks passed.

## 镜像 / Mirroring

用 doubletake 合成 H.264 棋盘格与 440 Hz 测试音，不采集桌面或麦克风。模拟器不支持 ALAC 解码，所以使用支持 AAC-ELD 的发送端。接收端报告 44.1 kHz 双声道输出，录屏中检测到约 440 Hz 的音频。另两轮连接均验证了棋盘格反转、持续音频写入和断开返回待命。此项检查音频确实输出和画面变化，未测量 iPhone 控制中心的口型同步。镜像时钟另用单元测试模拟一小时内两端时钟速率相差 0.02% 和读数抖动。

The doubletake test sender produced an alternating H.264 checkerboard and a 440 Hz tone without desktop or microphone capture. This emulator lacked an ALAC decoder. With AAC-ELD, the receiver reported 44.1 kHz stereo output and the recording contained a tone near 440 Hz. Two further sessions verified checkerboard inversion, sustained audio writes and a return to standby after disconnect. Lip sync from Apple Control Center remains unmeasured. A separate unit test simulates an hour of clock mismatch at 200 ppm plus timing jitter.

## 实体电视 / Physical TV

Sony BRAVIA 4K AE2（Android 14，32 位 ARM）已从 1.1.0 覆盖更新到 1.2.0，安装文件校验一致。系统升级广播启动了待命服务，SSDP 和 mDNS 注册成功，局域网读到设备名和三项服务。电视保持休眠，未授予上层显示权限，未切换画面或在实体电视上验证音画同步。

Sony BRAVIA 4K AE2 (Android 14, 32-bit ARM) updated in place from 1.1.0 to 1.2.0. The installed package matched the release checksum. The package replacement broadcast started standby. SSDP and mDNS registered and the LAN device description returned the name and three services. The TV remained asleep with its overlay permission unchanged. No foreground playback or physical A/V measurements were performed.

## 复现 / Reproduce

先按[测试说明](README.md)在专用 jojooTV 模拟器上安装并打开接收端。使用支持录制音频的 Android Emulator，以空闲端口运行。以下命令只操作 emulator-5562。测试使用合成片源，录屏保存在本地。分析脚本把窗口中位数相对首窗变化 60 毫秒作为回归报警值。旧版缺口测试预期返回非零退出码。

Follow the [setup guide](README.md) and open the receiver on the dedicated jojooTV AVD at emulator-5562. The emulator must support recording audio. Keep the generated WebM files local. A 60 ms change from the first window triggers a regression alert. The 1.1.0 gap test is expected to exit with an error.

```sh
python3 -m venv /tmp/jojoo-sync
. /tmp/jojoo-sync/bin/activate
pip install async-upnp-client==0.49.2 numpy pillow
python tests/avsync.py /tmp/gaps.webm --gaps
python tests/avsync.py /tmp/gaps.webm --gaps --measure
python tests/avsync.py /tmp/continuous.webm
python tests/avsync.py /tmp/continuous.webm --measure
```

镜像测试需要支持 AAC-ELD 的 [doubletake](https://github.com/omarroth/doubletake/tree/456ae033578bd012f51470a697bf281e023e516e) 和 Android SDK build-tools。测试工具只把本机合成音频和时钟包送进模拟器的两个固定端口。运行前确保主机回环地址的 UDP 17103、17104 空闲。工具不打包进 APK。

For mirroring, use an AAC-ELD capable doubletake build and Android SDK build-tools. The test helper carries local synthetic audio and clock packets to two fixed ports in the AVD. Leave UDP 17103 and 17104 free on host loopback. The helper is separate from the APK.

```sh
probe=$(mktemp -d)
javac --release 8 -d "$probe" tests/AudioProbe.java
d8 --min-api 26 --output "$probe" "$probe/AudioProbe.class"
adb -s emulator-5562 push "$probe/classes.dex" /data/local/tmp/jojoo-avprobe.dex
python tests/mirror.py /path/to/doubletake --audio
adb -s emulator-5562 shell rm /data/local/tmp/jojoo-avprobe.dex
```

[1.1.0 开机和待命测试 / Boot and standby](STANDBY.md)
