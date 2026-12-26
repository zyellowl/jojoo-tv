# jojoo 1.2.3 · 长片音画同步 / Long playback

2026-12-26 · [复现步骤 / Reproduce](longplay/README.md) · [1.2.0 对照 / Prior tests](SYNC.md)

**范围**　三小时全片解码检查和模拟时钟测试通过。实机检查覆盖安装和待命发现。尚未在实体电视上连续播放三小时并测量屏幕与扬声器之间的延迟。

**Scope** The full three-hour offline decode and simulated clocks passed. Physical TV checks covered installation and discovery in standby. A three-hour measurement of a TV panel and speakers remains outstanding.

## 1.2.3 连续实播结果 / Continuous playback results

**第 28–34 分钟**　1.2.3 的最后一轮从头播放，未跳转。这个区间配对 359 组标记，录屏中声音晚了约 107 毫秒（中位数），绝对偏差第 95 百分位为 135.1 毫秒。没有出现越播越大的趋势。固定偏差仍然明显，无法从模拟器录制结果推断某台电视的实际延迟。

**Minutes 28–34** In the final 1.2.3 run, 359 pairs in this interval had a median of 107 ms late audio and a 95th percentile absolute offset of 135.1 ms. There was no progressive drift in this window. A substantial baseline offset remained. Emulator output cannot establish the delay of a particular television.

| 视频 App 投屏 / DLNA | 1.2.1 | 1.2.3 |
| --- | ---: | ---: |
| 播放位置 / Last media position | 42:03 | 42:18 |
| 录屏 / Capture | 320×180, 30 fps | 160×90, 24 fps |
| 配对总数 / Matches | 2,514 | 2,527 |
| 首分钟中位数 / First 60 s | −12.8 ms | −117.7 ms |
| 末分钟中位数 / Last 60 s | −20.9 ms | −103.4 ms |
| 首末变化 / End minus start | −8.1 ms | +14.3 ms |
| 全程中位数 / Overall median | −10.1 ms | −105.0 ms |
| 全程绝对偏差 P95 / Absolute p95 | 70.6 ms | 134.7 ms |
| 最大绝对偏差 / Maximum absolute | 416.6 ms | 385.1 ms |
| 绝对偏差 ≥120 ms 的标记 / Markers | 80 | 540 |
| 绝对偏差 >200 ms 的标记 / Markers | 46 | 3 |
| 短时告警段数 / Short-term alerts | 9 | 24 |
| 音频缺口校正 / Gap signals | 5/5 | 5/5 |

1.2.3 最后一轮运行 2,540 秒，录制 2,529.9 秒。片源启动后未再进入缓冲状态。设备时钟跟踪触发 7 次。42 个完整分钟的中位数均通过持续偏移检查，但 540 组标记至少偏差 120 毫秒，最长连续 16 组。1.2.3 在本轮出现的极端错位较少，绝对时间差的中位数和短时告警数量却更高。两轮录屏设置和初始延迟不同，不能据此判定版本间绝对延迟的改善幅度。参见[逐分钟统计](longplay/minutes.csv)。

The last 1.2.3 session ran for 2,540 seconds with 2,529.9 seconds captured. No rebuffering was logged after startup. The output-clock guard engaged seven times. All 42 full minutes met the sustained-offset checks, but 540 markers reached 120 ms absolute offset, with a longest run of 16. The 1.2.3 run had fewer extreme outliers, a higher absolute median offset and more short-term alerts. Capture settings and baseline delays differed. These results do not establish that one version has lower absolute latency than the other. See [per-minute data](longplay/minutes.csv).

## 视频投屏的设备时钟 / DLNA output clock

1.2.1 连续实播时，在约 32 分 25 秒到 32 分 36 秒的 11 组标记上，录屏中的声音连续晚了至少 120 毫秒，最大 298 毫秒。查看播放器时钟实现后发现，Media3 1.9.4 的 AudioTimestampPoller 在时钟稳定后，常规轮询间隔为 10 秒。在延迟变化后，播放器可能暂时沿用旧的音频位置估计。

During continuous playback with 1.2.1, 11 consecutive markers near 32:25–32:36 showed late audio, up to 298 ms. Media3 1.9.4's AudioTimestampPoller normally polls every ten seconds once the timestamp is advancing. A change in output latency can leave the player extrapolating from a previous reading.

1.2.2 只对普通 PCM 输出增加设备时钟检查。两套时钟先要对齐，之后每隔约 100 毫秒读取一次 AudioTrack 时间戳。连续三个有效读数确认时间差达到约 65 毫秒后，临时使用新的播放进度。时间戳失效时恢复默认估算。不会修改音频内容、倒播画面或强制跳转。模拟 280 毫秒延迟跳变的回归测试要求 400 毫秒后位置已对齐。这个时限适用于单元测试中的时钟模型。

Version 1.2.2 adds a check for regular PCM output. Once the clocks have agreed, it samples AudioTrack roughly every 100 ms. Three consistent readings confirming a discrepancy of around 65 ms or more allow the new position to guide playback temporarily. Unreliable readings fall back to the default estimate. This check makes no audio edits, backwards jumps or forced seeks. In the simulated 280 ms delay regression, the test requires the position to match after 400 ms. This bound applies to the test clock model.

## 三小时全片解码 / Three-hour offline decode

FFprobe 对同一部三小时 HLS 测试片解码。片源为 640×360、25 fps 的 H.264 视频，配 48 kHz 双声道 AAC。画面和提示音每 32 秒循环，整部影片时间戳连续递增。十处各移除 128 毫秒的音频，保留后续时间戳。将 270,002 个画面时间戳和 506,190 个音频帧的时间戳、采样数送入 [TraceCheck](longplay/TraceCheck.java)，分别加载各版本的同步代码。

FFprobe decoded a three-hour HLS video with a repeating 32-second pattern, H.264 at 640×360 and 25 fps, and 48 kHz stereo AAC. Ten groups of missing audio packets leave 128 ms gaps in the timestamps. The runner used 270,002 video timestamps and 506,190 audio frames with their sample counts, testing each version of the clock code against the same input.

| 检查 / Check | 1.2.0 | 1.2.1–1.2.3 |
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

### DLNA · 同一部影片连续播放 / Continuous playback from the start

全程由独立控制器每约 10 秒核实一次播放位置，没有手动跳转。测试目标约 42 分钟。影片前 42 分钟含五处 128 毫秒音频缺口。连续三个或更多同向标记偏差达到 120 毫秒记为一次短时告警。短时告警和分钟中位数分开报告。

An independent controller polled progress roughly every ten seconds for a target of about 42 minutes, with no manual seeking. The first 42 minutes contain five 128 ms audio gaps. Three or more consecutive offsets of at least 120 ms in the same direction count as one short-term alert. These are reported separately from minute medians.

1.2.1 用 320×180、30 fps 录屏。1.2.2 首轮沿用这套录制设置，约第 19 分钟反复缓冲，播放进度落后约 27 秒。控制器按 20 秒的限制中止，判为未通过，中断前的结果单独记录。此轮已完成的 6 段录屏共配对 1,073 组，5 组偏差绝对值达到 120 毫秒，没有连续三个标记超限。

Version 1.2.1 used 320×180 capture at 30 fps. On the first 1.2.2 run with the same capture settings, repeated buffering near minute 19 led to a 27-second progress deficit. The controller stopped the run at its 20-second tolerance. This was a failed run. The six completed recordings had 1,073 matches, five individual offsets of at least 120 ms and no runs of three.

1.2.2 第二轮以 160×90、24 fps 录屏，未改变片源和判定阈值。第 31 分钟前后出现多次缓冲，录屏第 32 分钟的时间差中位数为 −93 毫秒，相对首分钟变化超过 60 毫秒。随后恢复，约第 33 分钟模拟器退出。此轮未通过。在已完成的 11 个窗口、1,971 组配对中，21 组绝对偏差达到 120 毫秒，最大 631.8 毫秒。

The next 1.2.2 run used 160×90 at 24 fps, with the same source and thresholds. Repeated buffering near minute 31 coincided with a minute median of −93 ms, a change of more than 60 ms from the first minute. Playback recovered, then the emulator exited after about 33 minutes. This run failed. Among 1,971 matches in 11 completed windows, 21 absolute offsets reached 120 ms, with a maximum of 631.8 ms.

1.2.3 将普通 PCM 最小缓冲容量请求从 250 毫秒提高到 600 毫秒。缓冲时短暂停止同一音轨，清空旧的时间戳和补偿值，保留该音轨曾经对齐的状态，允许用三个新的连续读数重新跟踪延迟。清空音轨时仍会完全重置。此改动不影响直通、硬件卸载和屏幕镜像。

Version 1.2.3 raises the requested minimum PCM buffer capacity from 250 to 600 ms. On pause, the same track discards old timestamps and corrections but retains its calibration status. Three fresh readings can then re-establish tracking. A flush still resets all state. Passthrough, offload and mirroring are unaffected.

1.2.3 首轮在播放进度到达 26 分 29 秒后模拟器关闭。录屏中 1,585 组标记的中位数为 −107.8 毫秒，绝对偏差第 95 百分位为 139.3 毫秒，有 34 段短时告警。首末一分钟中位数相差 12.2 毫秒。这轮有明显的初始延迟，未达到目标时长，不能据此判断半小时后的情况。

The emulator exited after reaching media position 26:29 in the first 1.2.3 run. Across 1,585 pairs, the median was −107.8 ms and the 95th percentile absolute offset was 139.3 ms. There were 34 short-term alerts. The first and last minute medians differed by 12.2 ms. The initial offset was substantial. This incomplete run cannot establish behavior beyond 30 minutes.

### 1.2.1 · 早期连续播放 / Interrupted continuous runs

| 模式 / Mode | 有效录制 / Recorded | 配对 / Pairs | 首分钟 / First 60 s | 末分钟 / Last 60 s |
| --- | ---: | ---: | ---: | ---: |
| DLNA | 1,077.2 s | 1,073 | −111.3 ms | −106.8 ms |
| AirPlay | 1,077.8 s | 1,055 | +34.4 ms | +32.3 ms |
| AirPlay · 低分辨率录屏 / Light capture | 898.3 s | 896 | −69.9 ms | −92.7 ms |

上述连续测试中模拟器提前关闭。两台模拟器同时运行时，DLNA 第 5–7 分钟的偏差中位数绝对值超过 120 毫秒，镜像第 7 分钟只配对到 45 个标记，低于每分钟 48 个的要求。镜像日志中也出现过清空积压音频的记录。这几轮均未通过完整长测，时长分别计算。

The emulators exited early during these runs. With two AVDs running together, DLNA exceeded the 120 ms absolute median threshold in minutes 5–7. Mirror minute 7 matched 45 markers against a minimum of 48. The mirror also logged audio backlog resets. These attempts did not pass the full test. Durations are separate.

### 1.2.1 · DLNA 点播抽测 / Seek checkpoints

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

### 1.2.1 · AirPlay · 连续镜像 42 分钟 / 42-minute mirror session

1.2.2 和 1.2.3 的镜像代码未变。使用合成 H.264 和 AAC-ELD 发送端，保持单次连接 2,520 秒，中途未重新连接。约每 15 秒检查一次接收端时钟日志。降低录屏负载后，分段采集了 899.5 秒，配对 897 组标记。未录时段只有日志，未测量闪光与声音的偏差。首末一分钟的中位数分别是 −39.0 和 −37.6 毫秒，相差 1.4 毫秒。第 28–34 分钟的 360 组标记中，偏差中位数为 −44.8 毫秒，最大绝对偏差为 83.2 毫秒。

The mirroring code was unchanged in 1.2.2 and 1.2.3. A synthetic H.264 and AAC-ELD sender kept a single connection open for 2,520 seconds. The receiver logged audio and video clock data roughly every 15 seconds. To limit recording load, 899.5 seconds were captured in windows, yielding 897 matched markers. Between windows only logs are available. The first and last minute medians were −39.0 and −37.6 ms, a change of 1.4 ms. Across the 360 matched markers in minutes 28–34, the median was −44.8 ms and the largest absolute offset was 83.2 ms.

| 录制时间 / Minutes | 配对 / Pairs | 中位数 / Median (ms) | 绝对值 P95 / Absolute p95 (ms) | 最大绝对偏差 / Max absolute (ms) |
| --- | ---: | ---: | ---: | ---: |
| 0–2 | 120 | −40.5 | 66.9 | 136.0 |
| 10–12 | 120 | −1.5 | 65.9 | 77.6 |
| 20–22 | 120 | −46.0 | 69.8 | 280.0 |
| 28–31 | 180 | −47.2 | 69.7 | 83.2 |
| 31–34 | 180 | −42.3 | 70.8 | 77.2 |
| 39–42 | 177 | −38.9 | 65.6 | 403.2 |

各录制分钟通过持续偏移检查。仍有 3 个标记的绝对偏差超过 120 毫秒，最大的出现在约第 40 分钟。整轮日志出现 15 次音频积压清理。短时卡顿仍可能发生。发送端使用测试程序，未测量 iPhone 控制中心到实体电视的输出。

The sampled minutes met the sustained-offset checks. Three individual markers exceeded 120 ms absolute offset, with the largest near minute 40. The log recorded 15 audio backlog resets during the session. Short glitches remain possible. This test used a synthetic client. An iPhone mirroring to a physical TV was not measured.
