# jojoo 1.1.0 · 测试记录 / Test results

2026-12-26　·　`cc.jojoo.tv`　·　versionCode 10100

**中文**　后台能发现设备、后台能切换画面、休眠后仍能联网是三个独立问题。设备搜索不会触发播放。实际开机和投片测试在 Android TV 模拟器完成，实体电视的验收范围见表。

**English**　Discovery, foreground display and networking during deep sleep are separate checks. Searching for the receiver does not start playback. Boot and playback tests used an Android TV emulator. The physical TV checks are listed separately below.

| 环境 / Target | 检查 / Check | 结果 / Result |
| --- | --- | --- |
| Sony BRAVIA 4K AE2 · Android 14 · armeabi-v7a | 1.0.0 → 1.1.0 | 覆盖安装成功，电视端 APK 校验一致 / Updated in place, installed APK checksum matched |
| Sony BRAVIA 4K AE2 | 后台启动 / Background start | 系统发送 MY_PACKAGE_REPLACED 后服务运行，SSDP 加入组播，mDNS 已注册 / Service started, SSDP joined and mDNS registered |
| Sony BRAVIA 4K AE2 | 休眠 / Sleep | 更新后通过局域网读到设备名。随后深度休眠期间的组播查询未得到响应 / The device description was reachable immediately after the update. Later multicast queries during sleep went unanswered |
| Android TV 12 · ARM64 emulator | 重启 / Reboot | 完整重启后确认新的启动标识，BOOT_COMPLETED 启动服务，桌面保持前台，两种发现探针均返回 jojoo / New boot ID, service started on boot, launcher retained focus, SSDP and mDNS passed |
| Android TV 12 | 未授权自动显示 / Manual opening | Play 后仍停留在桌面。手动打开后原请求继续，MP4 和 HLS 通过 / Request held until manual launch, then MP4 and HLS played |
| Android TV 12 | 临时授权自动显示 / Optional automatic display | 仅发送地址时不切画面，Play 后自动出画面。按主页键回到待命 / Setting a URI kept the launcher visible. Play opened the player. Home returned to standby |
| Android TV 12 | 断流 / Outage | HLS 服务器返回 503 共 70 秒，进度停在 01:05，恢复后无需重发 Play 或 Seek 即前进至 01:09 / Playback advanced from 01:05 to 01:09 without another Play or Seek |
| Android TV 12 | AirPlay | 从后台收到合成镜像后显示画面，前后两次会话都观察到棋盘格反转 / Automatic display from standby and two sessions with decoded alternating checkerboards |
| Android TV 12 | 关闭和恢复待命 / Standby switch | 关闭后退出，服务消失。重开后回到桌面，SSDP 和 mDNS 均可发现 / Service stopped after leaving with standby off. Both discovery checks passed after re-enabling |

[手动打开日志 / Manual launch](results/manual.txt) · [自动播放和断流日志 / Automatic playback and recovery](results/recovery.txt) · [复现步骤 / Procedures](README.md)

## 范围和限制 / Scope and limitations

- 没有重启实体电视、切换实体电视画面或授予特殊显示权限。服务已启动不代表所有固件在休眠时仍接受网络请求。
- The physical TV was neither rebooted nor switched to the player. No overlay grant was made on that TV. Successful service startup does not guarantee network availability in deep sleep.
- DLNA 使用独立控制器和本地生成的片源。镜像使用 doubletake 的合成 H.264 棋盘格，未采集私人屏幕。未在此版本验证商业视频 App、Apple 原生控制中心、带声音画同步或长时间稳定性。
- DLNA used an independent controller and synthetic local media. Mirroring used the doubletake test sender with synthetic H.264 video. No desktop capture, commercial app validation, Apple Control Center testing, audible sync verification or long-duration sign-off was performed for this build.
- 早期 1.0.0 模拟器长测中，两轮带静音 AAC 音轨的 HLS 在 360 秒内分别前进 349 和 351 秒，纯视频前进 361 秒。1.1.0 的短测不能证明该偏差已解决。
- Earlier 1.0.0 emulator tests advanced 349 and 351 seconds during two 360-second HLS runs with silent AAC, versus 361 seconds without an audio track. The shorter 1.1.0 runs do not establish that timing drift is fixed.
