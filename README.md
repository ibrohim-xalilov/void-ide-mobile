# Void IDE

**Write and run real Python on your phone — offline, with smart help.**

Void IDE is a mobile Python IDE for learners. Python 3.13 runs on the device itself:
no server, no account, no internet needed to write and run code.

- **Projects and files** — create, rename, organize; each project keeps its own `.env` secrets.
- **Smart editor** — our own code editor built for touch: completions, call signatures and
  errors from [ty](https://github.com/astral-sh/ty), formatting with
  [ruff](https://github.com/astral-sh/ruff), a symbol bar over the keyboard, an arrow pad,
  a magnifier for precise selection, day and night themes.
- **Real programs** — `input()`, Telegram bots with aiogram, web servers with FastAPI and
  SQLite (with an in-app browser and offline `/docs`), drawing on a canvas.

> Screenshots and the Google Play link will appear here after the first release.

## Repository layout

| Folder | What |
|---|---|
| `android/` | Android app (Kotlin, Jetpack Compose, [Chaquopy](https://chaquo.com/chaquopy/)) |
| `ios/` | iOS app (Swift) |
| `landing/` | The website, [void.xalilov.uz](https://void.xalilov.uz): introduction and privacy policy (plain HTML) |

## Building (Android)

Requirements: Android Studio (its bundled JDK), Python 3.13 for the helper scripts.

```sh
cd android
py -3.13 tools/fetch_tools.py        # ty and ruff binaries (arm64) into app/src/main/jniLibs
./gradlew assembleDebug              # or open the android/ folder in Android Studio
```

ty and ruff only run on arm64 devices; on an x86_64 emulator the app works without
completions and formatting.

## Support

Void IDE is a learning project developed in spare time. Bugs and ideas are welcome in
[GitHub Issues](https://github.com/ibrohim-xalilov/void-ide-mobile/issues); other questions:
[xalilov.dev@gmail.com](mailto:xalilov.dev@gmail.com). There is no guaranteed response time.

## Trademarks

The Void IDE name and logo are not covered by the Apache License. Forks are welcome, but
please publish them under a different name and icon.

## License

Copyright 2026 Ibrohim Xalilov. Licensed under the [Apache License, Version 2.0](LICENSE);
see also [NOTICE](NOTICE) for third-party software included in the app.
