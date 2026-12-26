# AirPlay Screen Receiver notices

AirPlay Screen Receiver is an independent continuation of the open-source
`tomassasovsky/airplay-android-tv` project by Tomás Sasovsky:

https://github.com/tomassasovsky/airplay-android-tv

The project uses UxPlay, maintained by the UxPlay contributors and licensed
under GNU GPL v3:

https://github.com/FDH2/UxPlay

Additional third-party code includes libplist, llhttp, JmDNS, AndroidX,
Kotlin, Material Components, and OpenSSL-related sources. Their copyright and
license notices remain in the source tree or their corresponding dependency
artifacts. Distributors must preserve those notices and provide the exact
corresponding source required by the applicable licenses.

Apple, AirPlay, iPhone, iPad, and macOS are trademarks of Apple Inc.
AirPlay Screen Receiver is not affiliated with or endorsed by Apple Inc.

## jojoo for Android TV

Modified on 2026-12-26. Distributed under GPL-3.0. See LICENSE.

The mirror receiver is adapted from [bertanbakir/airplay-screen-receiver](https://github.com/bertanbakir/airplay-screen-receiver/tree/e303fa0ddf4015ad6b3afe0a2d10f40d113c41bd)
at e303fa0ddf4015ad6b3afe0a2d10f40d113c41bd. The earlier notices above are
retained from that repository. jojoo replaces the launcher, UI, app identity,
build and networking lifecycle, adds a DLNA renderer and playback recovery,
and uses OpenSSL 3. The source files in dev.aquiles.airplayandroidtv are
based on that project. Apple and the original authors do not endorse jojoo.

Native dependency sources are pinned via Git submodules and scripts/prepare-native.sh.

* UxPlay fc126fd7aa90ffc3a41f54f7e99c908b6c0ba8aa (GPL-3.0), including llhttp (MIT)
* libplist 32428abacb909988e8e960a8845a6430b17b6a60 (LGPL-2.1-or-later)
* [OpenSSL 3.5.10](https://github.com/openssl/openssl/releases/tag/openssl-3.5.10) (Apache-2.0)
* AndroidX Media3 by Google / Android Open Source Project (Apache-2.0)
* Kotlin by JetBrains (Apache-2.0), JmDNS (Apache-2.0), SLF4J (MIT)

The APK contains license texts under assets/licenses. For a matching source
checkout use the release tag and initialize submodules. The build uses JDK 17,
Gradle, the Android SDK, NDK and CMake. No signing credentials are included.
