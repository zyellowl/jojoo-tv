# jojoo 1.2.1 · 长片音画同步 / Long playback

2026-12-26 · [复现步骤 / Reproduce](longplay/README.md) · [1.2.0 对照 / Prior tests](SYNC.md)

**范围**　三小时全片解码检查和模拟时钟测试通过。实机检查覆盖安装和待命发现。尚未在实体电视上连续播放三小时并测量屏幕与扬声器之间的延迟。

**Scope** The full three-hour offline decode and simulated clocks passed. Physical TV checks covered installation and discovery in standby. A three-hour measurement of a TV panel and speakers remains outstanding.

## 三小时全片解码 / Three-hour offline decode

FFprobe 对同一部三小时 HLS 测试片解码。片源为 640×360、25 fps 的 H.264 视频，配 48 kHz 双声道 AAC。画面和提示音每 32 秒循环，整部影片时间戳连续递增。十处各移除 128 毫秒的音频，保留后续时间戳。将 270,002 个画面时间戳和 506,190 个音频帧的时间戳、采样数送入 [TraceCheck](longplay/TraceCheck.java)，分别加载两个版本的同步代码。

FFprobe decoded a three-hour HLS video with a repeating 32-second pattern, H.264 at 640×360 and 25 fps, and 48 kHz stereo AAC. Ten groups of missing audio packets leave 128 ms gaps in the timestamps. The runner used 270,002 video timestamps and 506,190 audio frames with their sample counts, testing each version of the clock code against the same input.

| 检查 / Check | 1.2.0 | 1.2.1 |
| --- | ---: | ---: |
| 缺口校正信号 / Gap signals | 10/10 | 10/10 |
| 最长检测时间 / Max media time to signal | 85.334 ms | 85.334 ms |
| 模拟 PCM 时钟偏快 0.02% 时，校正前最大偏差 / Peak PCM drift at +200 ppm | 65.020 ms | 45.048 ms |
| 模拟高延迟镜像输出的最大调度误差 / Peak scheduling error with simulated high-latency output | 350 ms | 2 ms |

前两行使用实际解码数据。检测时间从缺口后的第一个音频帧算起。后两行是独立模拟，分别使用解码得到的每帧采样数和画面时间戳。镜像模型假设发送时钟快 0.02%，音频输出延迟 410 毫秒，读数抖动 ±2 毫秒。旧版在该条件下会退回 60 毫秒的画面调度延迟。模拟值无法代表电视的口型误差。

The first two rows use the decoded source. Detection time starts at the first frame after a gap. The last two rows simulate clocks separately using the decoded sample counts and video timestamps. The mirror model uses a sender running 200 ppm fast, a 410 ms audio queue and ±2 ms jitter. In this case the previous version fell back to a 60 ms video delay. These numbers cannot quantify lip sync on a physical TV.

## Android TV 12 ARM64 · 模拟器输出 / Emulator output

录屏中对照同一编号的画面闪光与提示音。正值为声音先到，负值为声音较晚。录屏会引入延迟，结果包括输出和录制两部分。不同轮次的初始偏差会改变，不能用它设定统一补偿值。

The recorder captures a flash and tone with matching IDs. Positive offsets mean audio first. Negative offsets mean audio late. Measurements include capture latency, and the initial offset changes across runs. A universal correction based on these recordings would be unreliable.

### 早期连续播放 / Interrupted continuous runs

| 模式 / Mode | 有效录制 / Recorded | 配对 / Pairs | 首分钟 / First 60 s | 末分钟 / Last 60 s |
| --- | ---: | ---: | ---: | ---: |
| DLNA | 1,077.2 s | 1,073 | −111.3 ms | −106.8 ms |
| AirPlay | 1,077.8 s | 1,055 | +34.4 ms | +32.3 ms |
| AirPlay · 低分辨率录屏 / Light capture | 898.3 s | 896 | −69.9 ms | −92.7 ms |

上述连续测试中模拟器提前关闭。两台模拟器同时运行时，DLNA 第 5–7 分钟的偏差中位数绝对值超过 120 毫秒，镜像第 7 分钟只配对到 45 个标记，低于每分钟 48 个的要求。镜像日志中也出现过清空积压音频的记录。这几轮均未通过完整长测，时长分别计算。

The emulators exited early during these runs. With two AVDs running together, DLNA exceeded the 120 ms absolute median threshold in minutes 5–7. Mirror minute 7 matched 45 markers against a minimum of 48. The mirror also logged audio backlog resets. These attempts did not pass the full test. Durations are separate.

### DLNA 点播抽测 / Seek checkpoints

在同一部影片中跳转，每次等待约 3 秒后录制 36 秒。7 处共配对 253 组，时间差中位数 −110.2 毫秒，绝对值第 95 百分位为 143.3 毫秒。覆盖到的 5 处音频缺口均有校正日志。第 3 和第 6 段偏差中位数的绝对值超过 120 毫秒。这些窗口能检查长时间戳和跳转后恢复，不能验证连续运行造成的累积偏差。

Each seek in the same movie was followed by a roughly three-second wait and 36 seconds of recording. The 253 matches had a median of −110.2 ms and a 95th percentile absolute offset of 143.3 ms. The receiver logged corrections for all five gaps crossed. The third and sixth windows exceeded 120 ms in absolute median. These checks cover large timestamps and recovery after seeks. They cannot establish how much drift accumulates during uninterrupted playback.

| 跳转位置 / Seek | 中位数 / Median (ms) | 前 15 组 / First 15 (ms) | 后 15 组 / Last 15 (ms) |
| --- | ---: | ---: | ---: |
| 00:29:48 | −117.2 | −119.2 | −117.3 |
| 00:35:36 | −102.6 | −104.7 | −97.5 |
| 00:59:40 | −123.6 | −125.6 | −119.7 |
| 01:29:30 | −106.0 | −105.5 | −106.4 |
| 01:59:20 | −98.4 | −105.9 | −95.1 |
| 02:28:40 | −123.3 | −139.3 | −116.1 |
| 02:57:40 | −106.0 | −108.9 | −95.0 |
