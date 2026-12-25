# YinMusic

Android music player for a user's local library and their explicitly configured, authorized YinMusic service. The current product is one Android application, `com.ttmusic.app.yin`, with identical classic and liquid-glass layouts, independent light/dark appearance, MediaSession/background controls and responsive in-car layouts. It includes the authorized public default service endpoint only; it does not bundle songs, a shared account, a password or third-party login.

- `app/`: Kotlin/Compose UI and application entry point, adapted from Olbyine Music.
- `yin-native/`: native Java media/service/account/collection integration.
- `lyrickt/`, `alac-decoder/`: required lyric and decoder source modules.
- `third_party/`, `docs/`: notices, corresponding third-party source/build instructions and provenance.
- `gradle/` and `scripts/`: reproducible local/CI build and release validation.

## Build

Use JDK 17 and Android SDK Platform 17 (`platforms;android-37.0`), build-tools 36.0.0, Gradle Wrapper 9.3.1. Dependencies are pinned in Gradle. Set `ANDROID_HOME` (or a local ignored `local.properties`). No secret or signing key belongs in this repository.

Linux/macOS:
```sh
./gradlew :app:assembleRelease -PyinAbi=arm64-v8a
```

Windows:
```powershell
.\gradlew.bat :app:assembleRelease -PyinAbi=arm64-v8a
```

Release builds apply R8 code shrinking and resource shrinking. Compressible DEX files are packaged by default; `-PyinCompressedDex=false` is an optional uncompressed-DEX build for comparison. This changes package storage, not the shipped feature set. Startup and installation performance can depend on the device and should be measured on target hardware.

The ordinary release build is **unsigned**. The maintainer signs the final ZIP-aligned package with the existing private Android release key using `scripts/sign-release.ps1`, without uploading the key or embedding credentials in the project. The output is verified with `scripts/verify_release.py`. An isolated test build can use `-PyinProductQa=true -PyinAbi=x86_64`; it cannot install official release updates.

## Updates

Official stable releases: https://github.com/yumjasper/YinMusic/releases

The app checks stable releases for a greater Android versionCode in a matching ABI artifact. It validates GitHub's SHA-256 asset digest, downloaded APK's package, version and existing Android signing certificate before asking Android to install with the user's confirmation. Fresh installations check automatically on startup; previously saved preferences are respected, and the startup check can be switched off. Existing data is not cleared or migrated to a different app package.

Fresh installations use the public default server unless an endpoint has already been saved; this configuration is materialized locally once and existing explicit custom settings (including an explicit offline setting) take precedence. A valid saved login token survives in-place updates; sign in manually when no account is authorized or the token expires. Local library playback does not require a remote login. Never enter credentials into bug reports or attach them to source contributions. Use HTTPS for Internet-facing servers.

## License

The combined YinMusic source is distributed under GNU AGPL-3.0; see [LICENSE](LICENSE). Original copyright and additional license notices apply to the respective components. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [docs/PROVENANCE.md](docs/PROVENANCE.md). Redistribution of dependencies remains subject to their own terms. No claim of affiliation with other music providers. Independently obtain permission for media you access or import.
