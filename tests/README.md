# 复现投屏测试

[1.2.3 长片同步 / Long playback](LONGPLAY.md) · [1.2.0 音画同步 / A/V sync](SYNC.md) · [1.1.0 待命测试 / Standby](STANDBY.md)

## 测试拓扑

- 使用 Mac 上的 ARM64 Android TV 12 模拟器安装签名 APK。另一个模拟器可以在同一虚拟网络独立验证发现服务和屏幕镜像。
- 主机通过 ADB 转发控制端口，Android TV 通过模拟器内置的主机地址 10.0.2.2 读取 Mac 上的 HTTP 视频源。测试 HTTP 服务只绑定回环地址，不对外开放。
- 在真实网络上，手机通过 SSDP 找到电视后直连电视端口。下面的单独组播测试用于检查这一环节，不能用 ADB 端口转发代替。
- 以下脚本会控制当前播放器，请在专用测试设备执行。需要 JDK 17、Android SDK、Python 3.11+、ffmpeg（含 libx264）。

## 1. 安装与启动

```sh
export ANDROID_SERIAL=emulator-5562
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/build-tools/35.0.0:$PATH"
adb install --no-incremental -r jojoo-1.2.3.apk
adb shell am start -W -n cc.jojoo.tv/.CastActivity
adb shell pm path cc.jojoo.tv
adb shell dumpsys window | grep mCurrentFocus
adb forward tcp:17889 tcp:17889
adb reverse tcp:18085 tcp:18085
```

## 2. 模拟视频 App 控制与断流

```sh
python3 -m venv /tmp/jojoo-client
/tmp/jojoo-client/bin/pip install async-upnp-client==0.49.2
/tmp/jojoo-client/bin/python tests/events.py
/tmp/jojoo-client/bin/python tests/exercise.py --idle 360
```

脚本生成 24 秒的 H.264/AAC 测试片段，以及用该片段循环封装的 15 分钟 HLS 点播源。画面内的计时器每隔 24 秒回到零。**完整播放进度以接收端 GetPositionInfo 返回值为准**。

脚本先从设备描述和服务描述创建独立的 UPnP 控制器，再依次验证 MP4 播放、暂停、跳转、音量、静音、停止和换片。进入 HLS 播放后不发送控制请求，等待 360 秒，再对比进度。接下来让片源返回 HTTP 503，持续 70 秒，等待缓冲耗尽并确认播放确实停住。恢复供片后只读进度，不发送 Play 或 Seek，要求在重试窗口内从断点继续。需要快速复测时可用 `--idle 12 --no-fault`。

`events.py` 单独检查 GENA 初始通知、续订、取消及失效订阅，并验证接收端拒绝将回调指向第三方主机。

## 3. 设备发现

在与接收器同一网络的另一台 Android 测试设备上运行。使用另一设备的序列号设置 ANDROID_SERIAL。1.1.0 开始两种探针可以在同一待命状态下依次运行。

```sh
probe=$(mktemp -d)
javac --release 8 -d "$probe" tests/Discover.java tests/FindMirror.java
d8 --min-api 26 --output "$probe" "$probe/"*.class
adb push "$probe/classes.dex" /data/local/tmp/jojoo-discover.dex
# 视频投屏模式
adb shell 'CLASSPATH=/data/local/tmp/jojoo-discover.dex app_process / Discover'
# 屏幕镜像模式
adb shell 'CLASSPATH=/data/local/tmp/jojoo-discover.dex app_process / FindMirror'
```

## 4. 屏幕镜像

等待页按遥控器确定键。使用独立 [doubletake 客户端](https://github.com/omarroth/doubletake/tree/456ae033578bd012f51470a697bf281e023e516e) 的 macOS native 构建发送合成棋盘格，不采集桌面或音频。以下示例针对模拟器。

```sh
adb forward tcp:17001 tcp:17700
adb forward tcp:17101 tcp:17101
doubletake -test -no-audio -target 127.0.0.1 -port 17001 -s 1280x720@24 -video-codec h264
```

确认手机端能找到接收器是单独的真机检查。模拟器上应确认 `adb logcat -s AirPlayJNI` 有视频帧记录，并用 `adb exec-out screencap -p` 在多个时刻检查反相棋盘格。仅收到 RTSP /info 回复不足以确认视频解码。中止发送后应能返回等待画面并再次连接。

## 5. 实机回归建议

在同一家庭网络分别验证常用视频 App、不同清晰度、手机锁屏 30 分钟、电视有线和无线接入、暂停后继续、退出重进和 iPhone 控制中心镜像。记录型号、系统、发送 App、断开时间和当时电视画面。反馈前请遮盖登录信息、片源链接和设备标识。

## HLS 纯视频对照

以下命令保留 MP4 遥控测试的音轨，只移除 HLS 的音轨，使用同一段视频、同一时长和同样的计时标准。此项单独观察计时，不模拟停供。

```sh
/tmp/jojoo-client/bin/python tests/exercise.py --video-only --idle 360 --no-fault
```

## 专用 Mac 环境的快捷复测

已配置专用模拟器的电脑可以运行 [jojoo-mac.command](../scripts/jojoo-mac.command)，脚本只会操作名为 jojooTV、序列号为 emulator-5562 的测试环境。默认显示模拟器窗口，支持 `--headless` 无窗口运行。请先结束上一次投屏。脚本使用本机 Python 虚拟环境、ffmpeg 和已安装的 APK，不会安装或卸载真机应用。其他电脑请按照上面的步骤建立自己的测试环境。

长测采用 Mac 的图形加速和正常音频时钟，视频片段的 AAC 音轨内容为静音。计时检查要求播放器进度与控制端计时误差不超过 4 秒。无声卡模式与音轨内容静音是两种不同的模拟器配置。

双击脚本会快速验证视频投屏。终端下可从项目根目录运行以下命令，每次选一条。

```sh
# 快速播放与遥控
./scripts/jojoo-mac.command
# 片源故障与自动续播
./scripts/jojoo-mac.command --fault
# 使用本机测试发送端检查镜像和再次连接
./scripts/jojoo-mac.command --mirror
```

镜像脚本另外用到系统路径中的 Python 3 和 Pillow、本机已构建的 doubletake 及空闲的 17101 端口。仅发送合成测试图，结束后切回视频模式。


## 启动与待命 / Startup and standby

使用专用模拟器 `jojooTV`，端口 5562。请先按第 3 节把探针安装到接收端模拟器。此处在模拟器内部发组播，仅用于验证接收器响应。实际家庭网络的组播可达性需要另测。首次安装后先启动一次，再回到桌面。以下命令每次选择一项。

Use the dedicated `jojooTV` AVD on port 5562, with the DEX probes from section 3 present on the receiver emulator. These local multicast tests are separate from real LAN discovery. Open once after first install, then return to the launcher. Pick the relevant command for each scenario.

```sh
# Wait until the emulator has finished rebooting and the launcher is visible.
/tmp/jojoo-client/bin/python tests/standby.py boot
# Immediately after an in-place update, while the launcher is visible.
/tmp/jojoo-client/bin/python tests/standby.py upgrade
# With automatic display permission OFF, Play must leave the launcher visible.
/tmp/jojoo-client/bin/python tests/standby.py fallback
# With automatic display permission ON, Play opens the receiver. Inject a 70-second outage.
/tmp/jojoo-client/bin/python tests/standby.py play --fault
# With the launcher visible and permission ON. Requires Pillow and a native doubletake binary.
python3 tests/mirror.py /path/to/doubletake --background
```

两种授权状态均通过模拟器系统设置管理。测试前确保本机 17101 端口没有上次镜像测试的转发。自动显示测试结束后可撤回模拟器的上层显示权限。

Manage display permission in the emulator settings. Free the previous 17101 forwarding rule before the automated mirror test. Revoke the emulator permission again when done.
