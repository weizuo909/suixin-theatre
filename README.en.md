# Suixin Theatre

[简体中文](README.md) · [Download APK](https://github.com/weizuo909/suixin-theatre/releases/latest)

Suixin Theatre (随心剧场) is a native player for Android phones, tablets, and Android TV. Browse online short dramas, TV series and films, and switch live TV channels. Use touch on phones and tablets or a D-pad on Android TV. Favourites and playback progress stay on the device.

## Install

Download the v1.8.21 APK from [Releases](https://github.com/weizuo909/suixin-theatre/releases/latest). It includes the SenseVoice model and native speech runtime for all four supported Android architectures. The APK targets Android 7.0 (API 24) or later on phones, tablets, and Android TV. Online availability depends on each provider and the network.

## Build

Use JDK 17 and Android SDK Platform 36. Run `./gradlew :app:testDebugUnitTest :app:assembleDebug`, or use `.\gradlew.bat` on Windows. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

- [Build and project layout](docs/build.md)
- [Catalogue provider contract](docs/catalog.md)
- [Contributing](CONTRIBUTING.md)
- [Change log](CHANGELOG.md)

If the project is useful to you, please consider starring it or sharing how it works on your device. The project is available under the [MIT License](LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md) for separate licences.
