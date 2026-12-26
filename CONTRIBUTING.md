# 参与项目 / Contributing

## 报告机型兼容性 / Device reports

欢迎提交成功或失败的结果。请使用 [兼容性模板](https://github.com/zyellowl/jojoo-tv/issues/new?template=compatibility.md)，留下机型、Android 版本、CPU ABI、jojoo 版本、发送端和网络类型。分开记录开机、唤醒、发现、播放和重连。提交前移除账号、真实 IP、序列号、配对码和完整媒体地址。

Both positive and negative reports help. Use the [device template](https://github.com/zyellowl/jojoo-tv/issues/new?template=compatibility.md). Separate boot, wake, discovery, playback and reconnection. Remove accounts, IP addresses, device IDs, pairing codes and media URLs from logs and images.

## 修改代码 / Code changes

1. 递归克隆，按 [README](README.md) 准备原生依赖。 / Clone recursively and prepare native dependencies using the [build guide](README.en.md).
2. 为一次行为变化提交一个小补丁，说明复现方法和预期结果。 / Keep each change focused and describe how to reproduce it.
3. 提交前运行下方命令。涉及接收流程时请补充真机或模拟器测试，说明验证范围。 / Run the checks below. For receiver changes, include the device or emulator used and the scope of testing.
4. 不要提交 APK、签名密钥、私有片源、设备日志或本地配置。 / Keep binaries, signing credentials, private media, device logs and local configuration out of source control.

```sh
./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

按项目 GPL-3.0 许可提交代码，并保留上游版权声明。 / Submit code under the project’s GPL-3.0 license and preserve upstream notices.
