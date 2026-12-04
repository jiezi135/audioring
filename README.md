<p align="center">
  <img src="docs/media/banner.jpg" alt="AudioRing: the wordmark above the player showing Cover Flow, album covers flowing through it" width="100%" />
</p>

<h1 align="center">音环 AudioRing · Podium</h1>

<p align="center"><b>The wheel is back.</b> A music player for Android that lives inside one beautifully engineered device.</p>

<p align="center">
  <a href="https://github.com/jiezi135/audioring/releases"><img alt="Releases" src="https://img.shields.io/badge/Releases-AudioRing-d9c7ae?style=for-the-badge&labelColor=0e0e10" /></a>
  <a href="https://github.com/jiezi135/audioring"><img alt="Repository" src="https://img.shields.io/badge/Source-GitHub-d9c7ae?style=for-the-badge&labelColor=0e0e10" /></a>
  <a href="LICENSE"><img alt="License: GPL-3.0" src="https://img.shields.io/badge/License-GPL--3.0-d9c7ae?style=for-the-badge&labelColor=0e0e10" /></a>
  <img alt="Android 10 or later" src="https://img.shields.io/badge/Android-10%2B-d9c7ae?style=for-the-badge&labelColor=0e0e10" />
</p>

<p align="center"><a href="https://github.com/jiezi135/audioring">Source repository</a>&nbsp;&nbsp;|&nbsp;&nbsp;<a href="https://github.com/jiezi135/audioring/releases">Releases</a>&nbsp;&nbsp;|&nbsp;&nbsp;<a href="docs/README.md">Documentation</a></p>

---

## 项目简介

音环 AudioRing（工程源码代号 Podium）是一款 Android 本地优先音乐播放器。它以模拟设备转盘作为导航方式，专辑封面使用初代 iPod / iPhone 风格的 Cover Flow 横向浏览：中央封面正对用户，两侧封面倾斜后退，封面带有透视缩放、投影、倒影和曲目背面翻转。

主要能力包括：本地专辑与艺术家库、封面流选碟、后台播放、歌词显示、外观自定义、照片贴纸裁剪，以及无广告、无埋点的隐私导向设计。

> 开源发布的安装包仅提供**无内置壁纸**版本；Releases 中的 APK 面向 64 位 Android 设备（`arm64-v8a`，兼容 `x86_64` 模拟器）。源码中保留 `withWallpaper` / `noWallpaper` 两个 flavor，但对外发布资产只使用 `noWallpaper`。

Every music app looks the same. Podium brings back the wheel: one wheel to move, one button to
choose, and everything about the device yours to change. Your own music comes first, an online
catalogue is built in, and there are no ads and no analytics.

<p align="center"><img src="docs/media/screens.jpg" alt="Podium in Silver, Carbon, Burgundy with stickers, Bone and Glacier blue" width="100%" /></p>

## Download

1. Get the no-wallpaper 64-bit APK from the latest [Releases](https://github.com/jiezi135/audioring/releases).
2. Open it on your phone. Android asks once to allow installs from your browser or file manager.
3. Open AudioRing and turn the wheel.

Needs Android 10 or later. Release assets use the `noWallpaper` flavor and target 64-bit Android
devices (`arm64-v8a`, with `x86_64` emulator support).

## What's inside

| | |
|---|---|
| **One wheel** | Turn to move, press to choose, Menu to go back. Every turn clicks under your thumb. |
| **Cover Flow** | Your albums in perspective, the centre one facing you, its neighbours standing to either side. |
| **Lyrics** | Time-synced and revealed word by word, full screen, in the typeface you choose. |
| **Offline first** | Your own library, sorted by album and artist, with a database that remembers your queue. |
| **Online built in** | Search and stream a full catalogue with your own account. No ads. |
| **Background play** | The music keeps going when you leave, with lock-screen and Bluetooth controls. |
| **A real device** | A boot self-test and startup chord, a power button, battery and disk lights. |
| **Private** | No analytics, no crash reporters. Stickers are cut out on your phone. |

## Make it yours

- **17 typefaces** for the whole display, from Classic to Gothic, plus **7 faces just for lyrics**.
- **16.7 million colours.** Dial any finish with the wheel and watch the body change live.
- **6 finishes:** Glass, Silver, Steel gray, Burgundy, Glacier blue or your own colour.
- **4 display themes:** Glass, Carbon, Bone and Custom, with your own picture behind it all.
- **Glitter** set into the body that catches the light as you tilt your phone.
- **Stickers** cut from your photos, stuck anywhere on the device, even over the screen.
- **Step outside:** pinch to lift your Podium out of the screen and hold it like an object.

## Build from source

Requirements: JDK 21 and the Android SDK.

```bash
./gradlew :app:assembleNoWallpaperDebug   # no-wallpaper debug build for release asset verification
./gradlew :app:assembleRelease            # minified release; signed when keystore.properties exists
```

Release signing reads `keystore.properties` (never committed) or `PODIUM_KEYSTORE_*` environment
variables; see [docs/deployment.md](docs/deployment.md). Architecture, decisions and testing live in
[docs/](docs/README.md). The website is in [site/](site/README.md).

## License and third-party notices

- Source repository: <https://github.com/jiezi135/audioring>
- Upstream original project: <https://github.com/GHOSTxASR/podium-music-player>; original author: AshmitRoy (GHOSTxASR)
- Release assets: <https://github.com/jiezi135/audioring/releases>
- Main project license: [GNU General Public License v3.0](LICENSE)

AudioRing / Podium remains free software under GPL-3.0. The GPL-3.0 dependency below means the
project as a whole cannot be re-licensed as MIT or another permissive license while that dependency
is retained.

| Component | License | Source / notice |
|---|---|---|
| NewPipe-derived BotGuard helper and NewPipeExtractor integration | GPL-3.0 | [TeamNewPipe/NewPipe](https://github.com/TeamNewPipe/NewPipe), [TeamNewPipe/NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor); notice: [`third_party/licenses/GPL-3.0-NewPipeExtractor.txt`](third_party/licenses/GPL-3.0-NewPipeExtractor.txt) |
| Kotlin port of Apple's ALAC decoder | Apache-2.0 | Notice: [`third_party/licenses/Apache-2.0-ALAC.txt`](third_party/licenses/Apache-2.0-ALAC.txt) |
| LiteRT on-device runtime | Apache-2.0 | Google Maven; summary: [`third_party/MODELS.md`](third_party/MODELS.md) |
| MediaPipe MagicTouch segmentation model | Apache-2.0 | Bundled model summary: [`third_party/MODELS.md`](third_party/MODELS.md) |
| Bundled typefaces | SIL Open Font License 1.1; Material Symbols icons are Apache-2.0 | Font summary: [`third_party/FONTS.md`](third_party/FONTS.md); license texts: [`third_party/licenses/`](third_party/licenses/) |
| yt-dlp-ejs JavaScript challenge solver | Unlicense; bundled `meriyah` ISC and `astring` MIT | Code summary: [`third_party/CODE.md`](third_party/CODE.md); notice: [`third_party/licenses/ISC-MIT-yt-dlp-ejs-bundled.txt`](third_party/licenses/ISC-MIT-yt-dlp-ejs-bundled.txt) |
| AndroidX, Media3, Backdrop/Shapes and other platform libraries | Apache-2.0 | Project dependency declarations; existing license notices in [`third_party/`](third_party/) |

Podium / AudioRing is an independent project, not affiliated with any music service or hardware
maker; online services are used under their own terms.
