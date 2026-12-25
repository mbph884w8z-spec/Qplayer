<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_graphite_white.png" width="112" alt="Qplayer 图标">

# Qplayer

**面向 Android TV 的原生影音播放器**

tvOS 风格界面 · 多云盘与局域网媒体库 · 智能刮削海报墙 · 双语字幕

[![最新版本](https://img.shields.io/github/v/release/mbph884w8z-spec/Qplayer?style=flat-square&label=Release)](https://github.com/mbph884w8z-spec/Qplayer/releases/latest)
[![下载量](https://img.shields.io/github/downloads/mbph884w8z-spec/Qplayer/total?style=flat-square&label=Downloads)](https://github.com/mbph884w8z-spec/Qplayer/releases)
[![许可证](https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square)](LICENSE)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#下载与安装)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose%20%2B%20Media3-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#构建说明)

[**⬇ 下载最新版 APK**](https://github.com/mbph884w8z-spec/Qplayer/releases/latest)

</div>

---

Qplayer 把夸克、115 网盘里的收藏，局域网 NAS 里的文件，和 Emby 服务器的媒体库，收进同一个为遥控器而生的界面里：打开就是海报墙，选中就能播。界面采用 tvOS 风格的深色半透明材质与纯白焦点，播放内核为 Jetpack Compose + Media3（ExoPlayer）。同一 APK 同时适配电视、平板与手机。

![片库首页](docs/images/home.jpg)

| 详情页 | 播放页 |
| --- | --- |
| ![详情页](docs/images/detail.jpg) | ![播放页](docs/images/player.jpg) |

## ✨ 核心功能

### 📚 多源媒体库

- **来源接入**：夸克网盘、115 网盘、SMB 局域网共享、WebDAV、Emby 服务器，多来源一键切换
- **按目录同步**：勾选要纳入片库的目录，自动扫描归类为电影 / 剧集 / 动漫
- **智能刮削**：豆瓣 / 猫眼 / WMDB / TMDB 多源元数据，海报、剧照、ClearLogo 艺术字标题、演职人员一应俱全
- **防错绑**：片长校验拦截刮削错绑，支持手动识别与锁定结果
- **Emby 原生体验**：直接读取服务器元数据与播放进度，继续观看跨设备同步

### ▶️ 高规格播放

- Media3（ExoPlayer）+ FFmpeg 软解扩展，硬解 / 软解自动回退
- 原画直连；夸克原画走本地分段加速代理，边下边播更稳
- 播放诊断日志：卡顿、码率、解码路径一目了然，方便排查
- 睡眠定时、倍速、选集、音轨 / 字幕切换，全部遥控器友好

### 💬 字幕系统

- **四级仲裁**：`内封字幕 > 外挂同名字幕 > 在线下载（射手网）> 无字幕`，自动选最优，也可手动切换并按影片记住
- **对轴校验**：在线字幕下载后自动比对总时长，偏差过大明确提示并可一键换候选
- **双语排版**：ASS / SRT / VTT 全支持；英中双语独立配色，英文在上、中文在下

### 🎛️ 为电视而生

- 纯白焦点、选中与焦点一眼可分，按层返回自动回焦
- 十二款应用图标可选，电视桌面横幅同步更换
- **应用内更新**：设置 → 关于 → 检查更新，新版本直接在电视上下载安装

## ⬇️ 下载与安装

1. 前往 [Releases](https://github.com/mbph884w8z-spec/Qplayer/releases/latest) 下载最新 `Qplayer-vX.Y.Z-N.apk`
2. 通过 U 盘、局域网传输或 ADB 安装到电视（Android 7.0 / API 24 及以上）
3. 首次打开添加你的媒体来源即可；后续版本可在应用内检查更新

> Qplayer 本身不提供任何影视内容，所有媒体均来自你自己的网盘、NAS 或 Emby 服务器。

## 🔑 API Key 配置（需用户自备）

本仓库**不包含**任何内置 API Key。第三方密钥由用户自行申请、在应用设置页填写，经 Android Keystore（AES/GCM）加密后仅保存在本机。

| 服务 | 用途 | 是否必需 | 申请地址 |
| --- | --- | --- | --- |
| TMDB | 元数据与海报刮削 | 推荐 | [themoviedb.org/settings/api](https://www.themoviedb.org/settings/api) |
| OMDb | IMDb / 烂番茄 / Metacritic 评分 | 可选 | [omdbapi.com](https://www.omdbapi.com/) |
| 射手网 | 在线字幕匹配下载 | 可选 | [assrt.net](https://assrt.net/) |

填写路径：**设置 → 媒体库 → 元数据刮削（TMDB）**、**设置 → 媒体库 → 外部评分（OMDb）**、**设置 → 字幕 → 字幕服务**。未填写 TMDB 时会自动降级使用豆瓣 / 猫眼 / WMDB，不影响播放。

## 🛠️ 构建说明

环境要求：JDK 17、Android SDK（`compileSdk = 36`，`minSdk = 24`，`targetSdk = 35`）。

```bash
# 单元测试 + Debug 包
./gradlew :app:testDebugUnitTest :app:assembleDebug

# 正式签名包：先复制 keystore.properties.example 为 keystore.properties
# 并填入本机密钥信息（已被 .gitignore 忽略，请勿提交真实 keystore 或密码）
./gradlew :app:assembleRelease
```

## 📄 开源协议与致谢

- 本项目采用 [GNU General Public License v3.0（GPL-3.0）](LICENSE) 开源。
- 部分模块借鉴或改编自上游开源项目 [QuarkBox](https://github.com/hongyanmo/QuarkBox)（MIT License），完整第三方许可声明见 [THIRD_PARTY_NOTICES/QuarkBox-UPSTREAM-LICENSE](THIRD_PARTY_NOTICES/QuarkBox-UPSTREAM-LICENSE)。
- 播放内核基于 [AndroidX Media3](https://github.com/androidx/media)，FFmpeg 软解扩展源自 Jellyfin 项目。
