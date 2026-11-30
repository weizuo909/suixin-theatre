# Suixin Theatre

[简体中文](README.md) · [Download APK](https://github.com/weizuo909/suixin-theatre/releases/latest)

Suixin Theatre is a native media player for Android phones and Android TV. Browse with touch or a D-pad, play sample episodes, save favourites, and resume where you left off. Its bundled demo library works offline and includes 15 fictional catalogue entries, three original clips, and two looped demo channels.

## Install

Download `suixin-theatre-1.8.16.apk` from [Releases](https://github.com/weizuo909/suixin-theatre/releases/latest). The same APK supports phones and Android TV devices from Android 7.0 (API 24). Open a featured title to try episode playback, or select the live-TV entry to switch between local demo channels. Voice search depends on the device's system recognizer.

## Build

Use JDK 17 and Android SDK Platform 36. Run `./gradlew :app:testDebugUnitTest :app:assembleDebug`, or use `.\gradlew.bat` on Windows. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

- [Build and project layout](docs/build.md)
- [Catalogue provider contract](docs/catalog.md)
- [Contributing](CONTRIBUTING.md)
- [Change log](CHANGELOG.md)

If the project is useful to you, please consider starring it or sharing how it works on your device. The project is available under the [MIT License](LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md) for separate licences.
