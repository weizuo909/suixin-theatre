<p align="center">
  <img src="docs/media/cover.jpg" alt="随心剧场 · Android / Android TV，水墨山景中的手机与电视" width="100%">
</p>

<h1 align="center">随心剧场</h1>

<p align="center"><strong>短剧、电视剧、电影、电视直播，一个播放器。</strong><br>安卓手机、平板与 Android TV 共用一个安装包。好故事，随心看。</p>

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

## 下载与使用

下载 [随心剧场 v1.8.20 APK](https://github.com/weizuo909/suixin-theatre/releases/download/v1.8.20/suixin-theatre-1.8.20.apk)，安装后可从首页进入短剧、电视剧、电影或「TV直播」。**正式 APK 内置 SenseVoice 离线语音模型**，安装包约 400 MB。已安装 v1.8.16–v1.8.19 公开版的用户可覆盖升级，收藏和观看记录保留在本机。 [更新记录](CHANGELOG.md)

| 设备 | 操作与布局 |
| --- | --- |
| 安卓手机 | 触控浏览、选集和播放，支持竖屏及横屏 |
| 安卓平板 | 随屏宽增加网格列数，宽屏时显示作品侧边预览 |
| Android TV、安卓电视盒子 | 遥控器方向键移动焦点，按确认打开，用返回键逐级退出 |

最低系统版本为 **Android 7.0（API 24）**。电视和盒子可用文件管理器打开 APK 安装。播放效果取决于片源、网络和设备的视频解码能力。

## 看什么

| 入口 | 内容和使用方式 |
| --- | --- |
| 短剧 | 在线目录、题材和横竖屏筛选，点进详情按集播放 |
| 电视剧 | 按类型、地区、年份筛选，详情支持分段选集及自动下一集 |
| 电影 | 多来源片目和搜索，同名作品可在详情选择版本 |
| 电视直播 | 浏览频道分类、搜索频道和切换同台线路 |
| 我的 | 本地收藏、观看记录和续播进度 |
| 语音查找 | 应用内可使用 SenseVoice 离线识别。电视优先使用设备的系统语音服务 |

节目和线路由来源实时提供。拾光按其网页提供的公开播放地址播放，受限节目可到来源平台查看。星河的访客播放按来源返回的集数和费用状态处理。 [来源接入说明](docs/catalog.md)

## 开发与反馈

使用 **JDK 17**、**Android SDK 36** 和仓库内置的 **Gradle 8.13 Wrapper**。源码可直接构建测试包，无需正式签名密钥。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Windows 使用 `.\gradlew.bat`。完整环境、APK 路径和模块说明见 [构建指南](docs/build.md)。问题反馈时，附上手机、平板或电视型号、Android 版本、应用版本和触控或遥控器复现步骤。 [提交反馈](https://github.com/weizuo909/suixin-theatre/issues/new/choose)

如果随心剧场对你有用，欢迎在 GitHub 点 **Star**。如果你用的是电视盒子，反馈机型和遥控器表现也能帮助完善兼容性。

客户端自有源码和原创素材采用 [MIT 许可证](LICENSE)。随附字体和第三方依赖许可见 [第三方声明](THIRD_PARTY_NOTICES.md)。

## 社区友链

[LINUX DO](https://linux.do/)
