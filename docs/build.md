# 从源码构建

## 环境

| 组件 | 版本或用途 |
| --- | --- |
| JDK | 17，Java 源码编译 |
| Android Gradle Plugin | 8.11.1 |
| Gradle | 8.13，由 Wrapper 下载并校验 SHA-256 |
| Android SDK | Platform 36、Build Tools 35.0.0、Platform Tools |
| 应用兼容性 | minSdk 24、targetSdk 35、compileSdk 36 |
| 运行时 | AndroidX Fragment / RecyclerView / Lifecycle；Room；Media3；Glide、OkHttp |
| 主机测试 | JUnit 4、Robolectric |

用 Android Studio 的 SDK Manager 安装 SDK 组件，然后通过 `ANDROID_HOME` 或工作区的 `local.properties` 指定 SDK 目录。Windows 建议将克隆目录放在 ASCII 路径，例如 `C:\src\suixin-theatre`。首次构建需要向 Gradle、Google Maven 和 Maven Central 下载依赖。

## 构建与安装

```sh
git clone https://github.com/weizuo909/suixin-theatre.git
cd suixin-theatre
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Windows 使用 `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`。调试包使用独立的应用 ID，可与发布版并存。运行 `./gradlew :app:lintRelease :app:assembleRelease` 可得到未签名的正式构建，维护者使用自有签名密钥完成分发。

本地验证时可从在线目录打开可播放作品，依次检查播放、收藏和续播。平板在横竖屏各检查一次目录和详情。电视用方向键进入详情并返回原卡片，再打开电视直播并切台。系统语音识别需要设备支持，文字查找始终可用。

## 应用内离线语音（可选）

GitHub 正式 APK 内置原版 SenseVoice INT8 模型和原生语音库，适用于 arm64-v8a、armeabi-v7a、x86 和 x86_64。普通开发构建可以使用设备的系统识别。需要复现正式 APK 的离线语音配置时，使用 Python 3.11 或更高版本准备资源，构建时打开离线语音选项。

    python tools/prepare_voice_assets.py
    ./gradlew -PwithOfflineVoice=true :app:assembleRelease

Windows 下使用 Gradle Wrapper 的 .bat 命令。生成的 APK 位于 app/build/outputs/apk/release/，由维护者用发布签名密钥签名。工程通过锁定文件校验上游资源 SHA-256。 [第三方声明](../THIRD_PARTY_NOTICES.md)

### 正式 APK 验证

公开版沿用同一签名证书。先用 `zipalign -P 16 -f 4` 对齐未签名包，再用 `apksigner sign` 显式启用 `--v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true`。用 `apksigner verify --min-sdk-version 23 --verbose --print-certs` 核对三种签名和上一版的证书指纹，并计算上传文件的 SHA-256。校验时指定 API 23 是为覆盖 v1 路径，应用最低系统版本仍为 Android 7.0。

先将候选 APK 上传到预发布版本，再运行 GitHub Actions 的 **Verify release APK installation**。传入本次和上一版标签、新 APK 的附件 ID 及 SHA-256，验证全新安装和覆盖升级，通过后再设为正式版。

## 项目结构

| 位置 | 职责 |
| --- | --- |
| `TheatreActivity`、`HubFragment`、`DetailFragment` | 手机、平板与电视入口、目录、导航与详情 |
| `CatalogRepository`、`SourceCatalog`、`DemoCatalog` | 目录规范、分页、筛选、作品与媒体解析 |
| `PlaybackController`、`MediaSources`、`VideoCacheStore` | Media3 播放、媒体类型、预缓冲和缓存 |
| `LocalStore`、`AppDatabase` | Room 目录缓存、收藏和观看记录 |
| `app/src/main/assets/demo/` | v1.8.16 已保存演示条目的素材 |

日常构建直接使用已提交的原创素材。需要改动或重建样片时，安装 Pillow 和 imageio-ffmpeg 后运行 `python tools/generate_demo_assets.py`。
