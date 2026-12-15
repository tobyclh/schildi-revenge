# Android builds

## Build requirements

- Common dependencies mentioned in [README.md](README.md)
- Android SDK platform 37
- Android NDK
- `cargo-ndk`
- Rust targets `aarch64-linux-android`, `armv7-linux-androideabi`, `i686-linux-android`, `x86_64-linux-android`

## Build

Use the release variant for local installs. This repository defaults to
`chat.schildi.revenge.debug` and signs with the local debug keystore. The APK
uses release optimizations and has debugging disabled.

```shell
./gradlew :androidApp:assembleRelease -PandroidAbi=arm64-v8a
```

For in-place updates, use the same keystore as the installed app. The default
version code is `yyMMdd00` in UTC. If the installed code is higher, pass a higher
value with `-PandroidVersionCode=...`.

For the standard unsigned `chat.schildi.revenge` release, run

```shell
./gradlew :androidApp:assembleRelease -PandroidUseDebugIdentity=false
```

Release builds default to all four supported ABIs. For a debuggable build,
use `:androidApp:assembleDebug`, which defaults to `arm64-v8a`. Both variants
accept `-PandroidAbi` to select a specific ABI.
