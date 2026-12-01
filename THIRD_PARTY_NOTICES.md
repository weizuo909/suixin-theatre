# 第三方声明

项目 MIT 许可证适用于本仓库自有源码、文档及原创演示素材。下列组件按各自的许可证提供。

| 组件 | 许可与来源 |
| --- | --- |
| Noto Sans SC（内置字形文件） | SIL Open Font License 1.1。 [随附许可](app/src/main/assets/licenses/NotoSansSC-OFL.txt) · [Noto CJK](https://github.com/notofonts/noto-cjk) |
| Glide 与 OkHttp 集成 | BSD、MIT 和 Apache 2.0 声明。 [随附许可](app/src/main/assets/licenses/Glide.txt) |
| AndroidX（Fragment、RecyclerView、Lifecycle、Room、Media3） | Apache 2.0。 [AndroidX 源码和许可](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt) |
| OkHttp | Apache 2.0。 [OkHttp 源码和许可](https://github.com/square/okhttp/blob/master/LICENSE.txt) |
| AndroidSVG | Apache 2.0。 [AndroidSVG 源码和许可](https://github.com/BigBadaboom/androidsvg/blob/master/LICENSE) |
| Kotlin 标准库 | Apache 2.0。 [Kotlin 源码和许可](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt) |
| Gradle Wrapper | Apache 2.0。 [Gradle 源码和许可](https://github.com/gradle/gradle/blob/v8.13.0/LICENSE) |
| JUnit 4、Robolectric | 构建期间使用，许可分别为 EPL 1.0 和 MIT。 [JUnit 4](https://github.com/junit-team/junit4) · [Robolectric](https://github.com/robolectric/robolectric) |

v1.8.18 正式 APK 随包提供 SenseVoice INT8 和 Silero VAD。模型来自 FunAudioLLM / FunASR，由 k2-fsa/sherpa-onnx 导出为 ONNX INT8 格式。sherpa-onnx 原生库和 Silero VAD 保留各自许可。模型许可和上游来源随 APK 和源码提供。 [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) · [SenseVoice](https://github.com/FunAudioLLM/SenseVoice) · [FunASR 模型条款](https://github.com/modelscope/FunASR/blob/main/MODEL_LICENSE)

星河使用访客协议。相关客户端设计资料可参考 [hmjc-flutter](https://github.com/Gavinme/hmjc-flutter)。

原创样片由 `tools/generate_demo_assets.py` 生成。素材生成使用 Pillow 和 FFmpeg，仓库分发生成的图片和视频。
