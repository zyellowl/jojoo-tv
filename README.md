# jojoo · 给 Android TV 的局域网投屏接收器

**简体中文**　·　[English](README.en.md)　·　[下载 APK](https://github.com/zyellowl/jojoo-tv/releases/latest)　·　[实测记录](tests/LONGPLAY.md)　·　[反馈问题](https://github.com/zyellowl/jojoo-tv/issues/new/choose)

把 jojoo 装在电视或电视盒子上，手机就能通过 **DLNA** 把视频交给电视播放。要分享整个屏幕，可以从 iPhone、iPad 或 Mac 发起 **AirPlay 屏幕镜像**。两种服务可以同时待命，电视一次显示一个投屏。

An open-source Android TV receiver for DLNA video and AirPlay screen mirroring. [Read the English setup guide and compatibility notes →](README.en.md)

![jojoo 在 Android TV 的视频投屏等待页](docs/images/standby.png)

## 先选一种投屏方式

| 场景 | 手机或电脑上的操作 | 谁在播放 |
| --- | --- | --- |
| 视频 App 里有「TV」按钮 | 打开支持 DLNA 的视频，点「TV」，选择 **jojoo** | 电视直接取片。网络点播开始后，控制端短暂失联不会让电视主动停止 |
| 展示照片、网页或演示文稿 | 打开控制中心，选择「屏幕镜像」→ **jojoo** | 发送端持续传画面。发送端停止后，需要重新连接 |
| 播放局域网里的视频 | 用 DLNA 控制器把可访问的 HTTP(S) 地址交给 jojoo | 文件服务器必须在线。若服务器就在手机上，锁屏可能影响供片 |

遇到视频 App 只有私有投屏协议、片源要求登录或内容受 DRM 保护时，电视可能找不到设备或无法播放。**看到 TV 图标并不保证支持 DLNA。** 目前没有实现 Google Cast、Miracast 或厂商专有投屏协议。AirPlay 支持的是屏幕镜像，和视频 App 内置的 AirPlay 媒体推送不同。

## 我的电视能装吗？

当前版本 **1.2.3**，包名 `cc.jojoo.tv`。一个 APK 同时提供两种 ARM 架构，界面为简体中文，支持遥控器操作。

| 设备或环境 | 系统和处理器 | 验证范围 |
| --- | --- | --- |
| Sony BRAVIA 4K AE2，系统型号 `BRAVIA_4K_AE2` | Android 14，API 34，32 位 ARM 用户空间 | 已实机覆盖安装，确认服务随更新启动，读到设备描述。实体电视未做整机重启、断流或镜像验收 |
| Android TV 模拟器，1280 × 720 | Android 12，API 31，arm64-v8a | 已验证开机广播、后台发现、手动打开后播放、可选自动显示及遥控 |
| 其他 Android TV、Google TV 或基于 Android 的电视盒子 | Android 8.0 及以上，API 26+，`armeabi-v7a` 或 `arm64-v8a` | 满足安装条件的候选设备。要能安装第三方 APK，具体机型和固件需要实测 |
| 只支持 x86/x86_64 的 Android 设备，或不能安装 Android APK 的系统 | 例如原生 Tizen、webOS、tvOS | 不能直接运行此 APK，可在连接电视的兼容 Android 盒子上运行 |

品牌或营销型号不能单独判断兼容性。即使芯片为 64 位，电视固件也可能只允许 32 位应用。请在「设置 → 关于」查看 Android 版本。已连接 ADB 时，可运行以下只读查询。

```sh
adb shell getprop ro.product.model
adb shell getprop ro.build.version.release
adb shell getprop ro.product.cpu.abilist
```

- **发送端** 支持 DLNA 控制器的 Android、iOS 或桌面应用，以及带「屏幕镜像」的 Apple 设备。项目尚未确认最低 iOS、iPadOS 或 macOS 版本，也未逐个验证商业视频 App。
- **视频格式** AndroidX Media3 接收 MP4、HLS 和 DASH。模拟器已验证 H.264/AAC 的 MP4 和 HLS 点播，并用带同步提示音的 HLS 片源测试音画偏移。DASH、直播、4K、HDR 和外接音响仍需按设备验证。
- **网络** 手机和电视要能相互访问。电视可以接网线，手机可以用 Wi-Fi。访客网络、客户端隔离和禁止组播可能阻止发现。当前发现逻辑依赖私有 IPv4 地址。

## 安装和更新

1. 从 [GitHub Releases](https://github.com/zyellowl/jojoo-tv/releases/latest) 下载 `jojoo-1.2.3.apk`。可在同一目录下载 `SHA256SUMS`，用 `shasum -a 256 -c SHA256SUMS` 核对。
2. 用 U 盘或电视文件管理器打开 APK，按电视提示允许该来源安装。安装完成后，在电视应用列表打开一次 **jojoo**。不会卸载其他投屏软件。
3. 等待页面显示电视的局域网地址，再在手机选择 **jojoo**。如果不希望电视自动切换画面，保持「显示在其他应用上层」关闭即可。建议先打开电视端，再从手机发起投屏。

已启用且已授权 ADB 时，也可以把下方的 `TV_SERIAL` 换成 `adb devices` 里的目标设备。第二行会切换电视画面。

```sh
adb -s TV_SERIAL install -r jojoo-1.2.3.apk
adb -s TV_SERIAL shell am start -W -n cc.jojoo.tv/.CastActivity
```

同包名、同签名的发布版可以覆盖更新。自行构建的调试包使用不同签名。如果遇到签名冲突，请先确认安装包来源。卸载会清除本机设置和设备标识。

## 开机、待命和遥控器

| 按键 | 视频投屏等待页 | 播放中 |
| --- | --- | --- |
| 确定 | 查看镜像连接说明 | 暂停或继续 |
| 下键或菜单键 | 打开投屏设置 | 使用播放器界面 |
| 左键 / 右键 | — | 快退 / 快进 10 秒 |
| 返回 | 离开页面，镜像说明页可返回视频页 | 停止视频并返回等待页 |
| 主页 | 回到桌面，按设置保持待命 | 结束当前显示和声音，按设置保持待命 |

- **默认开机自启** 首次打开后，系统发送开机完成或应用更新广播时，jojoo 会启动接收服务。后台只等待连接，不创建视频播放器。开机不会自动播放上次的内容。
- **默认手动显示** 在未授予特殊权限的 Android 10 及以上设备上，搜索设备、设置视频地址和发起投屏都不会强制切走其他应用。收到播放请求后，接收端可等你打开 jojoo，最长约 90 秒。发送端可能提前取消，遇到这种情况请打开电视端再投一次。
- **可选自动显示** 在等待页按下键，选择「自动显示投屏画面」，按系统提示允许 jojoo「显示在其他应用上层」。收到 DLNA 的 Play 请求或镜像首帧后才尝试切换。部分电视固件仍会阻止后台打开界面。无需授予此权限即可手动使用。
- **关闭待命** 在等待页按下键关闭「开机自启和后台待命」，再退出应用。重新打开同一设置即可恢复。
- **休眠和重启不同** 电视深度休眠时可能暂停网络收包。唤醒后应用会刷新设备发现。强行停止应用或厂商禁止自启时，需要手动打开一次。详见 Android 的[后台启动限制](https://developer.android.com/guide/components/activities/background-starts)和[前台服务说明](https://developer.android.com/develop/background-work/services/fgs/service-types)。

[待命设置截图](docs/images/settings.png) · [断流重试截图](docs/images/retry.png)

## 音画不同步时会怎样？

- **视频 App 投屏**　播放器对照音频采样数和片源时间戳。普通 PCM 输出会预留至少约 600 毫秒的缓冲容量，并每隔约 100 毫秒复查一次设备的播放进度，连续确认延迟发生变化后，画面会跟随新的播放进度。连续多帧偏差超过阈值时，重新对齐播放时钟。对可跳转的点播，若画面与音频时钟仍持续相差至少 150 毫秒，播放器会尝试从当前位置重新同步。同一次持续错位最多尝试两次，间隔至少 60 秒。音画连续稳定 15 秒后，后面再次错位时仍可恢复。直播不会因此被跳转。
- **屏幕镜像**　根据 Android 报告的音频输出进度调度画面。时间戳异常时改用已播放的采样位置，连续多次确认后才接受明显的时钟变化。声卡缓冲区暂时写不下时，保留剩余音频并继续写入。积压超过 200 毫秒时清空过期队列，恢复实时播放。没有声音时，画面仍可以独立播放。
- **如何判断**　如果从头到尾固定差一段时间，先用电视内置扬声器对照蓝牙或回音壁。如果播放越久偏差越大，请记录投屏方式、首次出现的时间、声音超前还是落后，以及暂停或跳转后的变化。[查看同步测试和局限](tests/LONGPLAY.md)

## 断流时会发生什么？

视频模式由电视直接拉流。手机停止轮询、取消订阅或订阅过期，都不会主动结束电视端播放。播放器遇到取片错误，或播放进度连续约 22 秒没有前进，会重建播放连接。重试间隔从 1 秒逐步增加到 15 秒，最多连续 10 次。稳定播放约 15 秒后重置次数。

点播会尽量从原位置恢复，直播会回到可用的直播窗口。主动停止、片源链接过期、登录失效或解码器不支持时，需要重新投屏或更换片源。镜像连接结束后由发送端重新发起。

| 现象 | 优先检查 |
| --- | --- |
| 手机搜不到设备 | 电视是否已唤醒，是否首次打开过 jojoo，待命开关是否开启，手机本地网络权限及路由器组播设置 |
| 找到设备但电视没切画面 | 先手动打开 jojoo。需要自动切换时再检查上层显示权限 |
| 显示重试后依旧无法播放 | 检查片源地址是否仍有效，手机本地服务器是否在线，试用另一段普通 MP4 对照 |
| 有画面但声音或速度异常 | 换音轨或片源，比较电视扬声器和外接音响。请附上机型、系统版本、投屏方式和复现步骤 |

## 隐私与网络

接收端不要求注册账号，没有内置云端遥测。电视会直接请求你投放的媒体地址。**只在可信局域网启用待命**，接收端没有 PIN，同网其他设备可能控制播放或查询媒体地址。切勿将端口映射到公网。在共用网络上可关闭待命并退出应用。

当前使用 SSDP 组播 UDP 1900、mDNS 组播 UDP 5353、DLNA 控制 TCP 17889、AirPlay 控制 TCP 17700、镜像数据 TCP 17101 和音频相关 UDP 17102–17104。设备还需访问实际媒体服务器。更多信息见 [安全说明](SECURITY.md)。

## 从源码构建

需要 JDK 17、Android SDK Platform 35、Build Tools 35.0.0、NDK 27.2.12479018、CMake 3.22.1，以及 Git、curl、Perl、shasum 和 make。设置 `ANDROID_HOME` 指向 SDK。构建脚本面向 macOS 或 Linux。

```sh
git clone --recurse-submodules https://github.com/zyellowl/jojoo-tv.git
cd jojoo-tv
./scripts/prepare-native.sh
./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

如果已克隆但缺少原生源码，先运行 `git submodule update --init --recursive`。脚本会校验 OpenSSL 源码的 SHA-256，再编译两种架构的 libcrypto。未签名 APK 位于 `app/build/outputs/apk/release/`。请使用自己的签名密钥，仓库不包含发布私钥。

[测试与复现](tests/README.md) · [提交兼容性报告或贡献代码](CONTRIBUTING.md) · [版本记录](CHANGELOG.md)

## 开源许可与致谢

本项目采用 [GNU GPL v3](LICENSE)，在 [AirPlay Screen Receiver](https://github.com/bertanbakir/airplay-screen-receiver) 基础上开发。镜像部分使用 [UxPlay](https://github.com/FDH2/UxPlay) 和 [libplist](https://github.com/libimobiledevice/libplist)。本项目新增了 DLNA 接收、Media3 播放和断流恢复、开机待命、中文电视界面及自动化测试。第三方许可见 [NOTICE](NOTICE.md)。

jojoo 是独立项目，与 Apple、Google、Sony 和其他设备厂商没有隶属关系。提及商标与机型用于说明兼容性。
