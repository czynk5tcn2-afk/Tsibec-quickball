# Tsibec-quickball

A zero-permission Android floating shortcut ball written in pure Java with direct Android SDK CLI tooling (`aapt2` -> `javac` -> `d8` -> `zipalign` -> `apksigner`)—no Gradle, no native libraries, and zero `<uses-permission>` entries in `AndroidManifest.xml`.

![QuickBall home screen with shortcuts, and the floating ball panel open over the launcher](docs/screenshot.png)

**Download:** [QuickBall APK](https://github.com/czynk5tcn2-afk/Tsibec-quickball/releases/latest) for Android 11+. After installing, turn on **QuickBall** under **Settings > Accessibility**, and the ball appears on screen.

中文：安卓悬浮球，一个权限都不要。点一下截图、发给 Gemini、开 App、开手电，动作可以自己串。上面下载 APK 装上，在「设置 > 无障碍」里打开 QuickBall 就出来了。

## Features

- **Zero-Permission Architecture**: Uses Android Accessibility Service (`BallService`) for overlay display, screenshot capture (`ShotCapture`), keyboard-aware repositioning, and optional auto-send in Gemini (`GeminiSender`).
- **Customizable Shortcuts**: Stack steps (`Screenshot`, `Send to Gemini`, `Share Image`, `Open App`, `Open URL`, `System Action`, `Flashlight`, `Wait`) with custom colors, panel visibility, and double-tap triggers.
- **Quick Settings Tile**: Toggle the floating ball from Android Quick Settings (`BallTileService`).
- **Tiny Footprint**: Pure Java + standard Android framework APIs only.

## Requirements & Build

- JDK 17+ (`javac` targeting Java 8 bytecode for `d8`)
- Android SDK with `build-tools/37.0.0` and `platforms/android-34` (`ANDROID_HOME` or `~/Library/Android/sdk`)

Run compilation, the zero-permission gate, and unit tests without signing:

```bash
chmod +x build.sh
./build.sh --check
```

To sign a release APK, provide your own PKCS12 keystore via environment variables:

```bash
KEYSTORE_PATH=/path/to/your.p12 KS_PASS=yourpass KEY_ALIAS=quickball ./build.sh
```

## License

[MIT](LICENSE)
