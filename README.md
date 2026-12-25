# Qplayer Android Native

面向 Android TV（同时适配平板与手机）的原生影音播放器，采用 tvOS 液态玻璃视觉风格与 Jetpack Compose + Media3（ExoPlayer）播放内核，支持多云盘、局域网共享与 Emby 媒体库统一浏览和播放。

## 核心功能

- **多源媒体库接入**：支持夸克网盘、115 网盘、SMB 局域网共享、WebDAV 与 Emby 服务器，支持多来源切换与按目录勾选同步。
- **高规格视频播放**：基于 Media3（ExoPlayer）+ FFmpeg 软解扩展，支持原画直连、夸克原画本地分段加速代理、硬件/软件解码自动回退与播放诊断日志。
- **智能影视刮削与海报墙**：支持自动归类（电影 / 剧集 / 动漫）、豆瓣 / 猫眼 / WMDB / TMDB 元数据刮削、片长防错绑校验、透明 ClearLogo 艺术字标题、横版剧照 Hero 轮播以及手动识别与锁定。
- **四级单字幕仲裁与双语样式**：
  - 明确优先级：`内封字幕 > 外挂同名字幕 > 在线下载字幕（射手网） > 无字幕`，支持遥控器手动切换并按影片持久记住选择；
  - 在线字幕下载后自动校验总时长与视频时长偏差，偏差过大提示「字幕可能对不上轴」并支持一键换下一个候选；
  - 支持 ASS / SRT / VTT 与英中双语字幕独立配色、英文在上 1.0× / 中文在下 0.75× 排版。
- **tvOS 遥控器交互体验**：统一深色半透明液态玻璃材质、克制中性灰白层级、纯白焦点指示与按层返回回焦逻辑。

## 界面截图

> 以下为截图位占位，后续可直接替换或补充实际发布截图。

| 首页 Hero 与海报墙 | 影片详情页 |
| :---: | :---: |
| ![首页截图位](docs/screenshots/home.png) | ![详情页截图位](docs/screenshots/detail.png) |

| 资源库与多来源管理 | 播放页与字幕设置 |
| :---: | :---: |
| ![资源库截图位](docs/screenshots/library.png) | ![播放与字幕截图位](docs/screenshots/player_subtitle.png) |

## API Key 配置说明（需用户自备）

本开源仓库**不包含**任何内置 API Key，所有第三方密钥均由用户自行申请并在应用内设置页填写，经 Android Keystore（AES/GCM）加密后仅保存在本机，不会上传或写入仓库。

### 1. TMDB API Key（推荐）

- **申请地址**：前往 [TMDB API 设置页](https://www.themoviedb.org/settings/api) 注册账号并申请免费的 **API Key（v3 auth）**。
- **填写路径**：打开应用 → **设置 → 媒体库 → 元数据刮削（TMDB）→ TMDB API Key → 设置 Key**，保存后可直接点击「测试连接」验证连通性。
- **未填写时的行为**：若未填写 TMDB API Key，应用会自动静默跳过 TMDB 请求，降级使用豆瓣 / 猫眼 / WMDB 进行元数据与海报刮削，不会报错或弹窗，也不影响播放与其他功能。

### 2. 其他可选本机密钥

- **OMDb API Key（外部评分）**：可在 [omdbapi.com](https://www.omdbapi.com/) 申请免费 Key，在 **设置 → 媒体库 → 外部评分（OMDb）** 中填写，用于在详情页展示 IMDb / 烂番茄 / Metacritic 评分。
- **射手网 Token（在线字幕）**：可在 [assrt.net](https://assrt.net/) 个人中心获取 Token，在 **设置 → 字幕 → 字幕服务** 中填写，用于无内封/外挂字幕时自动在线匹配字幕。

## 构建说明

- 环境要求：JDK 17、Android SDK（`compileSdk = 36`，`minSdk = 24`，`targetSdk = 35`）。
- 运行单元测试与编译 Debug APK：

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

## 开源协议与致谢

- 本项目采用 [GNU General Public License v3.0 (GPL-3.0)](LICENSE) 协议开源。
- 部分模块借鉴或改编自上游开源项目 [QuarkBox](https://github.com/hongyanmo/QuarkBox)（MIT License），完整第三方许可声明见 [THIRD_PARTY_NOTICES/QuarkBox-UPSTREAM-LICENSE](THIRD_PARTY_NOTICES/QuarkBox-UPSTREAM-LICENSE)。
