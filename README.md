<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/logo-dark.png?v=2">
  <source media="(prefers-color-scheme: light)" srcset="assets/logo-light.png?v=2">
  <img src="assets/logo.png?v=2" width="128" alt="MoltenGram">
</picture>

# MoltenGram

Open-source Telegram client for Android with Material 3 Expressive UI and Python plugins.

[![Website](https://img.shields.io/badge/Website-moltenstar.space-6750A4)](https://moltenstar.space)
[![Telegram](https://img.shields.io/badge/Channel-@MoltenGram-2CA5E0?logo=telegram&logoColor=white)](https://t.me/MoltenGram)
[![Releases](https://img.shields.io/github/v/release/AltSquad/MoltenGram?include_prereleases&label=Release)](https://github.com/AltSquad/MoltenGram/releases)
[![License](https://img.shields.io/badge/License-GPL--3.0-orange)](LICENSE)

</div>

## About

MoltenGram is a fork of [NagramX](https://github.com/risin42/NagramX) and [exteraless](https://github.com/exteraless/exteraless), based on Telegram for Android 13.4.4. It brings Material 3 Expressive styling, optional AGSL Liquid Glass shaders, and a permission-gated Python plugin engine compatible with exteraGram plugins.

- **Package name:** `com.moltengram.app`
- **Requirements:** Android 7.0+ (`minSdk 24`), 64-bit ABIs (`arm64-v8a`, `x86_64`)

## What's inside

**Plugins**

- Compatible with exteraGram plugins (`.plugin`, `.elyx` / `.eaf` archives, DEX, and Java method hooks via `com.exteragram.*` compatibility shims)
- Permission model: network, storage, messages, intents, preferences, hooks, and native libraries are granted explicitly per plugin
- Built-in Plugin Store, activity log, crash protection with safe mode, and backup/restore for plugins and settings
- Python 3.11 runtime powered by Chaquopy

**Client**

- Material 3 Expressive interface, Monet themes, 32 app icons, and built-in icon packs (Default, Solar, Remix, Halloween)
- Optional hardware-accelerated AGSL Liquid Glass effects on Android 13+
- Material 3 media player with synchronized lyrics, queue, and customizable cover art
- Built-in Tor proxy, offline voice transcription via Vosk, and UnifiedPush support
- Ghost mode, deleted/edited message history, and custom AI assistant endpoints
- Built-in GitHub OTA updater with channel switching (Release, Beta, Canary)

## Downloads

| Channel | Link | Notes |
| --- | --- | --- |
| Release | [moltenstar.space](https://moltenstar.space) / [GitHub Releases](https://github.com/AltSquad/MoltenGram/releases) | Stable builds |
| Beta | [beta.moltenstar.space](https://beta.moltenstar.space) | Pre-release builds from `beta` |
| Canary | [canary.moltenstar.space](https://canary.moltenstar.space) | Nightly builds from `canary` |

Support & bug reports: [@MoltenGramBot](https://t.me/MoltenGramBot) · [GitHub Issues](https://github.com/AltSquad/MoltenGram/issues)

## Building

### Requirements

- JDK 21
- Android SDK (`compileSdk 37`), NDK `29.0.14206865`, and CMake
- Python 3.11 (for Chaquopy)

### Steps

1. Clone the repository with submodules:

   ```bash
   git clone --recursive --shallow-submodules https://github.com/AltSquad/MoltenGram.git
   cd MoltenGram
   ```

   If cloned without `--recursive`:

   ```bash
   git submodule update --init --recursive --depth=1
   ```

2. Obtain `TELEGRAM_APP_ID` and `TELEGRAM_APP_HASH` from [my.telegram.org](https://my.telegram.org/auth) and create `local.properties` in the project root:

   ```properties
   sdk.dir=/path/to/Android/Sdk
   TELEGRAM_APP_ID=123456
   TELEGRAM_APP_HASH=your_app_hash
   ```

   If your system `python3` is not 3.11, point Chaquopy to it:

   ```properties
   CHAQUOPY_BUILD_PYTHON=/usr/bin/python3.11
   ```

3. *(Optional)* For signed release builds, place your keystore at `TMessagesProj/release.keystore` and add signing keys (plus optional `MAPS_API_KEY` / `GLYPH_API_KEY`) to `local.properties`:

   ```properties
   KEYSTORE_PASS=your_keystore_password
   ALIAS_NAME=your_key_alias
   ALIAS_PASS=your_key_password
   ```

4. Build:

   ```bash
   ./gradlew :TMessagesProj:assembleDebug
   ```

   Use `assembleRelease` for release builds. To speed up local builds, target a single ABI with `NATIVE_TARGET=arm64-v8a` (or `x86_64`; pass `universal` for a fat APK with both).

## Third-Party Icon Licenses

Built-in icon packs and standalone UI icons are built from open-source icon sets:

- [Solar Icon Set](https://github.com/480-Design/Solar-Icon-Set) by **480 Design** — [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
- [Remix Icon](https://github.com/Remix-Design/RemixIcon) by **Remix-Design** — [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)
- [Simple Icons](https://github.com/simple-icons/simple-icons) — [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)

## Thanks

- [Telegram for Android](https://github.com/DrKLO/Telegram)
- [NagramX](https://github.com/risin42/NagramX)
- [exteraless](https://github.com/exteraless/exteraless)
- [exteraGram](https://github.com/exteraSquad/exteraGram)
- [Nekogram](https://gitlab.com/Nekogram/Nekogram)

## License

[GNU General Public License v3.0](LICENSE)
