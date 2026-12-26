# jojoo · An open-source receiver for Android TV

[简体中文](README.md)　·　**English**　·　[Download APK](https://github.com/zyellowl/jojoo-tv/releases/latest)　·　[Test results](tests/LONGPLAY.md)　·　[Report an issue](https://github.com/zyellowl/jojoo-tv/issues/new/choose)

Install jojoo on a TV or set-top box. Send a video from a **DLNA** app, or use **AirPlay screen mirroring** to share a screen. Both receivers can wait for connections at the same time. The TV shows one session at a time. Version 1.2.3 has a Simplified Chinese TV interface. The remote guide below translates the labels you need.

![The video receiver waiting for a connection in the Android TV emulator](docs/images/standby.png)

## Choose how to cast

| Use case | How to start | What stays online |
| --- | --- | --- |
| A video in a DLNA app | Tap the TV icon and choose **jojoo** | The TV fetches the media URL. The controller may stop polling without ending playback. |
| Photos, slides or a web page | Choose **Screen Mirroring → jojoo** in Control Center on an iPhone, iPad or Mac | Keep the sender connected. To restart a closed session, reconnect from the sender. |
| A video on your home network | Send an HTTP(S) URL from a DLNA controller | Keep the file server running. Locking the phone may interrupt playback if the phone hosts the file. |

A TV icon can also mean a vendor-specific service. Some commercial apps require login cookies, restrict playback URLs or use DRM. This build supports neither Google Cast nor Miracast. Its AirPlay mode receives screen mirroring. An app's separate AirPlay media streaming feature may behave differently.

## Device and version requirements

**Release 1.2.3** · Android package `cc.jojoo.tv` · One APK for both ARM architectures

| Device or environment | OS and ABI | Evidence |
| --- | --- | --- |
| Sony BRAVIA 4K AE2, system model `BRAVIA_4K_AE2` | Android 14, API 34, 32-bit ARM userspace | In-place installation, receiver startup on update and device description verified. See the test report for the scope of physical TV testing. |
| Android TV emulator, 1280 × 720 | Android 12, API 31, arm64-v8a | Boot broadcast, discovery in the background, manual opening, optional automatic display and playback controls tested. |
| Other Android TV, Google TV or Android-based boxes | Android 8.0 or later, API 26+, `armeabi-v7a` or `arm64-v8a` | Potentially compatible if third-party APKs are allowed. Model, firmware, codec support and background policies vary. |
| x86-only or x86_64-only devices, native Tizen, webOS or tvOS | No compatible ARM Android runtime | Cannot run this APK directly. A compatible Android box connected to the TV can host jojoo. |

Check **Settings → About** on the TV. A 64-bit chip can run 32-bit firmware. With an authorized ADB connection, the following read-only commands identify the model, OS version and supported ABIs.

```sh
adb shell getprop ro.product.model
adb shell getprop ro.build.version.release
adb shell getprop ro.product.cpu.abilist
```

- **Senders** DLNA controllers on phones or computers, and Apple devices offering screen mirroring. Minimum iOS, iPadOS and macOS versions have not been established. No specific commercial streaming app is certified.
- **Media** AndroidX Media3 handles MP4, HLS and DASH. Emulator tests cover H.264/AAC MP4 and on-demand HLS, including HLS with synchronized flashes and tones. DASH, live playback, HDR, 4K and external speakers need device-specific checks.
- **Network** Use the same trusted network. Ethernet on the TV and Wi-Fi on the phone can work together. Guest networks and client isolation can block discovery. The current receiver needs a private IPv4 address.

## Install or update

1. Download `jojoo-1.2.3.apk` from [Releases](https://github.com/zyellowl/jojoo-tv/releases/latest). To verify the download, put `SHA256SUMS` beside it and run `shasum -a 256 -c SHA256SUMS`.
2. Open the APK in your TV's file manager, for example from a USB drive. Allow installation from that source if prompted. Launch **jojoo** once from the TV app list.
3. Wait for the TV's LAN address to appear. Choose **jojoo** on the sender. For manual operation, leave the special display permission off and open the TV app before casting.

With a paired ADB device, replace `TV_SERIAL` with the identifier from `adb devices`. The second command opens the player on the TV.

```sh
adb -s TV_SERIAL install -r jojoo-1.2.3.apk
adb -s TV_SERIAL shell am start -W -n cc.jojoo.tv/.CastActivity
```

Updates signed with the same key preserve app settings. A local debug build uses a different certificate. Check the source of the package if signatures differ. Uninstalling deletes the saved preferences and receiver identity.

## Remote and standby

| Remote button | Waiting screen | During playback |
| --- | --- | --- |
| OK | View mirroring instructions | Pause or resume |
| Down or Menu | Open settings (投屏设置) | Use player controls |
| Left / Right | — | Seek −10 / +10 seconds |
| Back | Leave the page or return from mirroring instructions | Stop video and return to the waiting screen |
| Home | Return to the launcher | End playback and return to the launcher |

- **Boot and standby** After the first launch, the app listens for boot completion and package updates. The foreground service keeps discovery running with a low-priority notification. It creates a video player only when needed. It does not resume the last video on boot.
- **Manual display** On Android 10 and later, leave the special permission off to keep another app in front. After a play request, open jojoo on the TV within about 90 seconds. A sender may cancel sooner. If that happens, open jojoo first and cast again.
- **Optional automatic display** Press Down on the waiting screen, select 自动显示投屏画面, then allow **Display over other apps** for jojoo in system settings. The app attempts to open the player only on a DLNA Play request or an incoming mirror frame. Firmware restrictions may still apply.
- **Disable standby** Press Down and select 关闭开机自启和后台待命. Leave the app to stop receiving. The same menu can turn standby back on.
- **Sleep** Deep sleep can suspend networking. Discovery refreshes on wake. Force-stopping the app or restricting background startup may require another manual launch. See Android's [background activity rules](https://developer.android.com/guide/components/activities/background-starts) and [foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types).

[TV settings screenshot](docs/images/settings.png) · [Recovery screenshot](docs/images/retry.png)

## How does the receiver keep audio and video in sync?

- **DLNA video** compares decoded sample counts with source timestamps. With regular PCM output, it requests at least 600 ms of buffer capacity and checks the device clock about every 100 ms. After confirming a change in latency across consecutive readings, the picture follows the updated output position. Several consecutive mismatches trigger a clock correction. If video timing still differs from the audio clock by at least 150 ms for 2.5 seconds, the player can seek back to its current position on seekable video on demand. Two attempts are allowed per unresolved episode, at least a minute apart. After 15 seconds of stable sync, later episodes can trigger recovery again. Live streams are excluded.
- **Screen mirroring** schedules pictures against Android audio output progress. It falls back to the playback head when timestamps become unreliable and confirms large clock changes across multiple readings. A partial write keeps the remaining samples for the next write. A backlog above 200 ms clears stale audio to return to the live stream. Video can also run without audio.
- **Troubleshooting** Compare the TV speakers with Bluetooth or a soundbar if the delay stays constant. For drift, report the casting method, time to onset, which stream leads and what happens after pause or seek. [Sync tests and limitations](tests/LONGPLAY.md)

## How recovery works

The TV owns playback. An expired event subscription or a phone that stops polling does not issue a Stop command. When fetching media fails or progress stalls for about 22 seconds, jojoo rebuilds the playback connection. Retry delays grow from 1 to 15 seconds, up to 10 consecutive attempts. Roughly 15 seconds of stable playback resets the counter.

On-demand playback seeks to the previous position where possible. Live streams rejoin the available window. An explicit Stop, expired URL, missing authorization or unsupported codec may require a fresh cast or a different source. Mirroring requires a live sender.

| Symptom | What to check |
| --- | --- |
| Receiver missing | Wake the TV, launch once, check standby, local network permissions and multicast forwarding. |
| Receiver appears but no picture | Open jojoo manually. Check the optional special permission if you want automatic display. |
| Retries continue | Check URL lifetime and server availability. Compare with an ordinary MP4. |
| Playback speed or audio seems off | Compare the TV speakers with external audio, then try another track or source. Report the device, OS, casting method and steps to reproduce. |

## Privacy and networking

There is no sign-in or built-in cloud telemetry. The TV contacts the selected media server directly. **Use only on a trusted LAN.** The receiver has no PIN. Other devices on the network may control playback and read the current URL. Do not forward these ports to the internet. Disable standby and exit the app on shared networks.

Discovery uses SSDP on UDP 1900 and mDNS on UDP 5353. DLNA control uses TCP 17889. AirPlay uses TCP 17700 for control, TCP 17101 for mirror data and UDP 17102–17104 for related audio traffic. The TV also needs access to the media source. See [Security](SECURITY.md).

## Build from source

Use JDK 17, Android SDK Platform 35, Build Tools 35.0.0, NDK 27.2.12479018, CMake 3.22.1, Git, curl, Perl, shasum and make. Set `ANDROID_HOME` to the SDK directory. The preparation script targets macOS and Linux.

```sh
git clone --recurse-submodules https://github.com/zyellowl/jojoo-tv.git
cd jojoo-tv
./scripts/prepare-native.sh
./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

For an existing clone, run `git submodule update --init --recursive`. The script verifies the OpenSSL source archive's SHA-256 and builds libcrypto for both ABIs. The unsigned release APK is written to `app/build/outputs/apk/release/`. Use your own signing key. No release credentials are included.

[Test procedures](tests/README.md) · [Contribute or report compatibility](CONTRIBUTING.md) · [Changelog](CHANGELOG.md)

## Credits and license

Released under [GNU GPL v3](LICENSE). The mirror receiver is based on [AirPlay Screen Receiver](https://github.com/bertanbakir/airplay-screen-receiver), [UxPlay](https://github.com/FDH2/UxPlay) and [libplist](https://github.com/libimobiledevice/libplist). jojoo adds DLNA reception, Media3 playback and recovery, boot-time standby, the Chinese TV interface and automated tests. See [NOTICE](NOTICE.md) for third-party attribution.

This is an independent project with no affiliation to Apple, Google, Sony or other hardware vendors. Product names identify compatibility.
