# 复现长片测试 / Reproduce the long playback tests

在专用 Android TV 模拟器上安装签名 APK，打开 jojoo 视频投屏等待页。使用带音轨录制功能的 Android Emulator。脚本会控制测试模拟器的播放并把录屏存到本机。不要用于私人内容。以下命令从仓库根目录运行。

Use dedicated Android TV AVDs with audio-capable emulator recording. Install the signed APK and open the main jojoo page first. These scripts control playback and record the test AVD locally. Use only synthetic content. Run the examples from the repo root.

- Android SDK platform-tools / build-tools 35, JDK 17, FFmpeg with libx264 and ffprobe
- Python 3.12+, NumPy, Pillow, async-upnp-client 0.49.2
- 使用专用 jojooTV（emulator-5562）。两个测试在同一台模拟器上依次执行。
- Both tests use the dedicated jojooTV AVD at emulator-5562. Run one at a time.

```sh
work=$(mktemp -d)
python3 -m venv "$work/venv"
. "$work/venv/bin/activate"
pip install async-upnp-client==0.49.2 numpy pillow
```

## DLNA

片源以 32 秒为一个循环，音频和画面使用同一秒数的编号。每个循环含 800 张画面和 1500 个 AAC 包。先去除编码器起始填充，再生成三小时连续时间戳。另移除十组各 6 个 AAC 包，模拟每处 128 毫秒的音频缺口。只通过回环地址提供测试片源。

The source repeats a 32-second sequence of 800 pictures and 1,500 AAC packets with synchronized IDs. FFmpeg removes encoder priming and remuxes three hours of continuous timestamps. Ten groups of six missing AAC packets simulate 128 ms gaps. The media server binds to host loopback only.

```sh
python tests/longplay/source.py "$work/media"
python tests/longplay/dlna.py "$work/media" "$work/continuous" --seconds 2530
python tests/longplay/measure.py "$work/continuous"
python tests/longplay/dlna.py "$work/media" "$work/positions" --spot
python tests/longplay/measure.py "$work/positions" --spot
```

1.2.3 最后一轮使用 `--seconds 2540 --light`。在 DLNA 连续测试命令末尾加 `--light` 可用 160×90、24 fps 录屏。接收端仍播放同一部 640×360、25 fps 的影片。播放进度和标记配对规则不变。

The last 1.2.3 run used `--seconds 2540 --light`. Append `--light` to the continuous DLNA command for 160×90 capture at 24 fps. Playback stays at 640×360 and 25 fps. The progress and marker checks are unchanged.

## 全片解码与时钟验证 / Full decode and clock checks

先按上面的步骤生成片源，再用 FFprobe 解码全部音视频帧。Java 程序调用应用的发布版 Kotlin 类，对照音频采样数和帧时间戳，独立核对每处缺口的触发时刻。另用相同帧数和时间戳测试两种模拟时钟。此过程不播放或录制实际设备输出。以下示例使用 JDK 17、类 Unix 系统和默认的 Gradle 缓存位置。

Generate the source above first. FFprobe decodes both streams. The Java runner calls the app's release Kotlin classes, compares decoded sample counts to timestamps and checks detection at each gap. Separate synthetic clock tests reuse the sample sizes and video timestamps. This is offline and does not exercise actual device output. The commands assume JDK 17, a Unix-like shell and the default Gradle cache.

```sh
./gradlew :app:compileReleaseKotlin
ffprobe -v error -threads 2 -show_frames \
  -show_entries frame=media_type,best_effort_timestamp_time,nb_samples \
  -of csv=p=0 "$work/media/movie.m3u8" > "$work/frames.csv"
classes=app/build/tmp/kotlin-classes/release
stdlib=$(find "$HOME/.gradle/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib/2.0.21" -name kotlin-stdlib-2.0.21.jar | head -1)
mkdir -p "$work/trace"
javac --release 17 -cp "$classes:$stdlib" -d "$work/trace" tests/longplay/TraceCheck.java
java -cp "$work/trace:$classes:$stdlib" TraceCheck < "$work/frames.csv"
```

## AirPlay

在 macOS 上准备 Go、pkg-config 和支持 AAC-ELD 的 FDK-AAC。测试程序只修改临时目录中发送端的合成画面和提示音，在每秒前 155 毫秒发出标记。其余时间保留低电平参考音，保持音频编码器连续工作。发送端使用测试模式，不采集电脑屏幕或麦克风。模拟器用的 UDP 转发说明见[镜像测试](../SYNC.md)。

Use macOS with Go, pkg-config and FDK-AAC with AAC-ELD support. The sender builder changes the synthetic image and tone in a temporary checkout only. Each second starts with a 155 ms marker. A low-level pilot tone between markers keeps audio encoding active. Test mode uses neither desktop nor microphone input. See the [mirror test notes](../SYNC.md) for the emulator-only UDP helper.

```sh
git clone https://github.com/omarroth/doubletake.git "$work/doubletake"
python tests/longplay/sender.py "$work/doubletake" "$work/sync-sender"
mkdir "$work/probe"
javac --release 8 -d "$work/probe" tests/AudioProbe.java
d8 --min-api 26 --output "$work/probe" "$work/probe/AudioProbe.class"
adb -s emulator-5562 push "$work/probe/classes.dex" /data/local/tmp/jojoo-avprobe.dex
python tests/longplay/airplay.py "$work/sync-sender" "$work/mirror" --seconds 2520
python tests/longplay/measure.py "$work/mirror"
adb -s emulator-5562 shell rm /data/local/tmp/jojoo-avprobe.dex
```

可给 `airplay.py` 加 `--light` 将录屏降到 160×90、24 fps。用 `--sampled` 时，镜像连续运行 42 分钟，录制开头、第 10 和第 20 分钟起各两分钟，以及第 28–34 和 39–42 分钟。测量程序也要加 `--sampled`。检查发送端运行时间、接收端日志和录制窗口，未录的时段没有声画标记数据。

For lighter capture, pass `--light` to `airplay.py` for 160×90 at 24 fps. With `--sampled`, mirroring runs for 42 minutes. Recordings cover roughly minutes 0–2, 10–12, 20–22, 28–34 and 39–42. Pass `--sampled` to `measure.py` as well. Check sender runtime and receiver logs alongside the recordings. There are no A/V marker measurements between windows.

## 判读 / Interpretation

每秒用画面上方的三位标记和提示音频率编码同一编号，八秒一轮。分析时按编号、音视频各自的录制时间戳一对一配对，匹配半径小于四秒。正数表示声音先到。每段录屏约三分钟，换录屏文件时播放持续进行。录制设备的时钟、编码和缓冲会引入误差。

Three bits in the picture and the tone frequency carry the same ID, repeating every eight seconds. Matching is one to one within 3.9 seconds, using each stream’s recorded timestamps. Positive values mean audio first. Recording rotates about every three minutes while playback continues. Recorder clocks, encoding and buffering contribute uncertainty.

连续测试要求有效配对达到录制秒数的 90%，每个完整分钟至少配对 48 次。如果某分钟时间差中位数相对首分钟变化达到 60 毫秒，或绝对值达到 120 毫秒，脚本会报告异常。抽测只汇报数据。编号循环无法排除整周期错位。脚本阈值用于回归测试，不能代替实际扬声器和面板测量。

Continuous tests require at least 90% coverage and 48 pairs per full minute. A minute median changing by 60 ms from the first minute or reaching an absolute offset of 120 ms triggers a regression alert. Spot checks report values only. An offset equal to a complete ID cycle cannot be ruled out. These are test thresholds. Actual panel and speaker delay needs a physical measurement.

脚本另列出绝对偏差达到 120 毫秒的标记数。连续至少三个标记朝同一方向超限、相邻间隔不超过 1.6 秒时，报告起止时间和峰值。这些短时告警独立于分钟中位数检查。

The analyzer also counts individual offsets of at least 120 ms. It lists the start, end and peak of runs of at least three such markers in the same direction, spaced at most 1.6 seconds apart. These short-term alerts are separate from the minute median check.
