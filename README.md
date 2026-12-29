<p align="center"><strong>English</strong> · <a href="README.zh-CN.md">简体中文</a></p>

<div align="center">
  <img src="docs/images/app-icon.png" alt="HyperStanza app icon" width="128" height="128" />
  <h1>HyperStanza</h1>
  <p><strong>Alive lyric effects for the HyperOS 4 lock screen.</strong></p>
  <p>
    <a href="https://github.com/puhboo/HyperStanza/releases"><img alt="Download" src="https://img.shields.io/github/v/release/puhboo/HyperStanza?include_prereleases&amp;style=flat-square&amp;label=Download&amp;color=f38caf" /></a>
    <a href="https://t.me/HyperMusicCoverEnhanced"><img alt="Official Telegram group" src="https://img.shields.io/badge/Telegram-Official_group-26A5E4?style=flat-square&logo=telegram" /></a>
    <a href="LICENSE"><img alt="License AGPL-3.0" src="https://img.shields.io/badge/License-AGPL--3.0-ffaaa3?style=flat-square" /></a>
  </p>
</div>

> [!IMPORTANT]
> HyperStanza is an extension for **[HyperMusicCover-Enhanced](https://github.com/Lewewe/HyperMusicCover-Enhanced)** only. It does not work on its own or with other HyperMusicCover versions.

## Features

| | |
| --- | --- |
| 🌙 **Subtle** | Soft word-by-word glow and lift that follow the sung syllables |
| 🎭 **Dramatic** | Larger word motion, stronger glow, trails and breathing |
| ✨ **Eye-candy** | Focus pulls, flying words and bolder line transitions |
| 🖋️ **Metaphor** | Full-screen ink and halftone film with hard-cut camera angles, driven by an AGSL text shader |
| ✂️ **Cut-out** | Ransom-note letters pasted on as they are sung, then thrown off the page |
| 🪧 **Poster** | Music-video type: huge words down both sides, lines curved around a circle, a new colour every line |
| ✏️ **Doodle** | Hand-made video type: huge cut-out words, sky-filled shouts and small scribbles to one side |
| 🖌️ **Brush** | Painted brush-script lines that land with a push, keep a hand-drawn boil and drop away |
| 💡 **Neon** | Each line becomes a bent neon sign of tubes and outlines, with bloom and a fisheye curve |
| 🧊 **Kinetic** | Heavy capitals on the faces of a turning cube; words punch in as they are sung |

The Metaphor style keeps the lyrics centered and blurs/fades them near the screen edges and the lock screen clock. It is SDR-only and has a direct-canvas fallback if the GPU shader is unavailable.

## Install

**Requires:** rooted HyperOS 4 (Android 15+), with HyperMusicCover-Enhanced installed and active.

1. In HyperMusicCover-Enhanced, open **Extensions → HyperStanza → Download**. You can also install the APK from Releases.
2. If HyperMusicCover-Enhanced already loaded an older HyperStanza, open **Extensions → HyperStanza** and tap **Restart System UI**, or restart System UI manually.
3. Pick an **Alive lyric effect** (Subtle, Dramatic, Eye-candy, Metaphor, Cut-out, Poster, Doodle, Brush, Neon, or Kinetic) in the extension settings.
4. Play a song with timed lyrics. The preview on the HyperStanza page follows the selected style.

All settings live in HyperMusicCover-Enhanced.

## Build

```sh
./gradlew assembleRelease
```

Needs Android SDK 37 and JDK 17+. A local `keystore.properties` is used for release signing when present; otherwise the release build falls back to debug signing.

The same build can be run from GitHub Actions (**Actions → Build**). Add these repository secrets first: `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, and `SIGNING_KEY_PASSWORD`. Check **release** to publish a prerelease tagged `v<versionName>` with the APK attached; otherwise the APK is only uploaded as a workflow artifact.

## Status

Experimental alpha, tested on Xiaomi 13T Pro. Other devices and HyperOS versions may behave differently.

## Credits

- The Metaphor style is an Android adaptation of [Folia's Metaphor visualizer](https://github.com/chthollyphile/folia-major) (AGPL-3.0-or-later).
- The Brush, Neon and Kinetic styles come from the lyric video styles of Hyper Eternity, contributed by [GeMugi](https://github.com/GeMugi).
- Their fonts (Sedgwick Ave Display, Pirata One, Tilt Neon, Sacramento, Mr Dafoe, Monoton, Anton, Bungee Hairline, Audiowide and an Inter Display Black subset) are under the SIL Open Font License 1.1; see [OFL.txt](src/main/assets/fonts/OFL.txt).
- HyperStanza implements the alive-lyrics API of [HyperMusicCover-Enhanced](https://github.com/Lewewe/HyperMusicCover-Enhanced).

License: [AGPL-3.0](LICENSE)
