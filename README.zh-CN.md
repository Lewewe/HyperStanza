<p align="center"><a href="README.md">English</a> · <strong>简体中文</strong></p>

<div align="center">
  <img src="docs/images/app-icon.png" alt="HyperStanza 应用图标" width="128" height="128" />
  <h1>HyperStanza</h1>
  <p><strong>HyperOS 4 锁屏歌词动效扩展。</strong></p>
  <p>
    <a href="https://github.com/puhboo/HyperStanza/releases"><img alt="下载" src="https://img.shields.io/github/v/release/puhboo/HyperStanza?include_prereleases&amp;style=flat-square&amp;label=Download&amp;color=f38caf" /></a>
    <a href="https://t.me/HyperMusicCoverEnhanced"><img alt="官方 Telegram 群组" src="https://img.shields.io/badge/Telegram-Official_group-26A5E4?style=flat-square&logo=telegram" /></a>
    <a href="LICENSE"><img alt="AGPL-3.0 许可证" src="https://img.shields.io/badge/License-AGPL--3.0-ffaaa3?style=flat-square" /></a>
  </p>
</div>

> [!IMPORTANT]
> HyperStanza 是 **[HyperMusicCover-Enhanced](https://github.com/Lewewe/HyperMusicCover-Enhanced)** 的专属扩展，无法单独运行，也不兼容其他 HyperMusicCover 版本。

## 功能

| | |
| --- | --- |
| 🌙 **轻柔** | 跟随已唱音节的柔和逐字发光与上浮 |
| 🎭 **鲜明** | 更大的文字动作、更强的发光、拖尾与呼吸感 |
| ✨ **绚丽** | 焦点拉伸、文字飞入与更醒目的行切换 |
| 🖋️ **隐喻** | 全屏水墨与半调胶片效果，配合硬切镜头，由 AGSL 文字着色器驱动 |
| ✂️ **剪贴字** | 歌词唱到哪里，剪报字母就贴到哪里，随后飞出画面 |
| 🪧 **海报字** | 像音乐视频一样排版：大字分立两侧，或绕着圆圈弯曲，每句换一种颜色 |
| ✏️ **涂鸦** | 手作视频风格：铺满屏幕的手剪大字、蓝天填充的呼喊和旁边的小字 |
| 🖌️ **笔刷** | 笔刷手写字逐行落下，带手绘抖动，随后滑落消失 |
| 💡 **霓虹** | 每行歌词变成弯曲的霓虹灯牌，带泛光与鱼眼弧度 |
| 🧊 **动感** | 粗体大写字排在旋转立方体的各面，唱到的词弹出 |

隐喻风格会让歌词保持居中，并在靠近屏幕边缘和锁屏时钟时模糊、淡出。该风格仅支持 SDR；GPU 着色器不可用时会回退到直接绘制。

## 安装

**要求：** 已 root 的 HyperOS 4（Android 15+），并已安装且启用 HyperMusicCover-Enhanced。

1. 在 HyperMusicCover-Enhanced 中打开 **扩展 → HyperStanza → 下载**，也可以从 Releases 安装 APK。
2. 如果 HyperMusicCover-Enhanced 已加载旧版 HyperStanza，请打开 **扩展 → HyperStanza** 并点击 **重启 System UI**，或手动重启 System UI。
3. 在扩展设置中选择 **歌词动效**（轻柔、鲜明、绚丽、隐喻、剪贴字、海报字、涂鸦、笔刷、霓虹或动感）。
4. 播放带有逐字歌词的歌曲，HyperStanza 页面中的预览会跟随所选风格。

所有设置都位于 HyperMusicCover-Enhanced 中。

## 构建

```sh
./gradlew assembleRelease
```

需要 Android SDK 37 与 JDK 17+。存在本地 `keystore.properties` 时会用于 release 签名，否则回退到 debug 签名。

也可以在 GitHub Actions 中构建（**Actions → Build**）。请先添加以下仓库 Secrets：`SIGNING_KEYSTORE_BASE64`、`SIGNING_STORE_PASSWORD`、`SIGNING_KEY_ALIAS` 和 `SIGNING_KEY_PASSWORD`。勾选 **release** 会发布带 `v<versionName>` 标签的预发布版本并附上 APK，否则只上传工作流产物。

## 状态

实验性 Alpha 版本，已在 Xiaomi 13T Pro 上测试。其他设备与 HyperOS 版本的表现可能不同。

## 致谢

- 隐喻风格改编自 [Folia 的 Metaphor 可视化效果](https://github.com/chthollyphile/folia-major)（AGPL-3.0-or-later）。
- 笔刷、霓虹、动感风格来自 Hyper Eternity 的歌词视频风格，由 [GeMugi](https://github.com/GeMugi) 贡献。
- 这些风格使用的字体（Sedgwick Ave Display、Pirata One、Tilt Neon、Sacramento、Mr Dafoe、Monoton、Anton、Bungee Hairline、Audiowide 及 Inter Display Black 子集）采用 SIL Open Font License 1.1，见 [OFL.txt](src/main/assets/fonts/OFL.txt)。
- HyperStanza 实现了 [HyperMusicCover-Enhanced](https://github.com/Lewewe/HyperMusicCover-Enhanced) 的歌词动效接口。

许可证：[AGPL-3.0](LICENSE)
