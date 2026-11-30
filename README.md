<p align="center">
  <img src="docs/media/cover.jpg" alt="随心剧场 · Android / Android TV，水墨山景中的手机与电视" width="100%">
</p>

<h1 align="center">随心剧场 · Suixin Theatre</h1>

<p align="center"><strong>一款为安卓手机和电视设计的原生播放器。</strong><br>手机触控选集，电视遥控器浏览。装好就能用内置样片体验播放、收藏和续播。</p>

<p align="center">
  <a href="https://github.com/weizuo909/suixin-theatre/releases/latest"><strong>下载 APK</strong></a>
  · <a href="docs/build.md">从源码构建</a>
  · <a href="CONTRIBUTING.md">参与贡献</a>
  · <a href="README.en.md">English</a>
</p>

<p align="center">
  <a href="https://github.com/weizuo909/suixin-theatre/actions/workflows/android.yml"><img alt="Android CI" src="https://github.com/weizuo909/suixin-theatre/actions/workflows/android.yml/badge.svg"></a>
  <a href="LICENSE"><img alt="MIT license" src="https://img.shields.io/badge/license-MIT-386879"></a>
  <img alt="Android 7.0+" src="https://img.shields.io/badge/Android-7.0%2B-233A69">
  <a href="https://github.com/weizuo909/suixin-theatre/stargazers"><img alt="GitHub stars" src="https://img.shields.io/github/stars/weizuo909/suixin-theatre?style=flat"></a>
</p>

## 下载与体验

1. 打开 [GitHub Releases](https://github.com/weizuo909/suixin-theatre/releases/latest)，下载 `suixin-theatre-1.8.16.apk`。手机和 Android TV 共用一个安装包，最低支持 Android 7.0（API 24）。
2. 在手机上打开 APK 安装。在电视或盒子上，可将 APK 复制到 U 盘，用设备的文件管理器打开。
3. 启动后，从首页打开《雾里来信》，或进入「TV直播」切换两个原创演示频道。片目、封面和样片随应用安装，断网也可以体验。

首个公开版本为 **v1.8.16**，拥有独立应用 ID `io.github.weizuo909.suixintheatre`，可以与早期安装包并存。安装文件的 SHA-256 随版本发布。 [版本说明](CHANGELOG.md)

## 功能

| 功能 | 使用方式 |
| --- | --- |
| 手机与电视 | 手机支持触控和横竖屏，电视可用方向键移动焦点、按确认键打开 |
| 目录与查找 | 浏览短剧、电视剧、电影和演示新闻，按类型、年份等条件筛选 |
| 播放 | 播放列表、选集、倍速、续播和自动下一集，底层使用 AndroidX Media3 |
| 个人资料 | 收藏和观看进度保存在设备上，无需注册账号 |
| 主题与语音 | 支持浅色、深色和跟随系统。语音搜索依赖设备的系统识别服务 |

开源版内置 **15 个虚构条目、3 段自制样片和 2 个本地循环演示频道**。节目名称和简介为演示数据，频道用于演示播放和切换。开发者可按目录接口接入自己有权使用的内容。 [目录接口](docs/catalog.md)

<p align="center">
  <img src="app/src/main/assets/demo/mist.jpg" width="21%" alt="雾里来信 · 演示海报">
  <img src="app/src/main/assets/demo/harbor.jpg" width="21%" alt="港口的回声 · 演示海报">
  <img src="app/src/main/assets/demo/sun.jpg" width="21%" alt="等风停一会儿 · 演示海报">
  <img src="app/src/main/assets/demo/blue.jpg" width="21%" alt="蓝色车票 · 演示海报">
</p>

## 开发与反馈

使用 **JDK 17**、**Android SDK 36** 和仓库内置的 **Gradle 8.13 Wrapper**。源码可直接构建测试包，无需正式签名密钥。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Windows 使用 `.\gradlew.bat`。完整环境、APK 路径和模块说明见 [构建指南](docs/build.md)。问题反馈时，附上手机或电视型号、Android 版本、应用版本和触控或遥控器复现步骤。 [提交反馈](https://github.com/weizuo909/suixin-theatre/issues/new/choose)

如果随心剧场对你有用，欢迎在 GitHub 点 **Star**。如果你用的是电视盒子，反馈机型和遥控器表现也能帮助完善兼容性。

项目源码和原创演示素材采用 [MIT 许可证](LICENSE)。随附字体和第三方依赖许可见 [第三方声明](THIRD_PARTY_NOTICES.md)。

## 社区友链

[LINUX DO](https://linux.do/)
