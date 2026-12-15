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

## Measuring room opens

Enable the opt-in timer before starting a fresh app process. Use the same
release variant, account, rooms and display for both runs.

```shell
adb shell setprop log.tag.ScOpen DEBUG
adb logcat -T 1 -v raw -s ScOpen:I
```

Open a read room, return to the inbox at the bottom of the timeline, then
repeat within a minute. Measure first visits separately from warm reopens.
For notifications, target the same recent message in each run. Group records
by the monotonic start time in `id`. Each `us` value is elapsed microseconds
from touch release for inbox taps or from decoded destination handling for
intents. The latter excludes Android notification delivery and process startup.

Compare median and p90 for `previewDraw` and `liveDraw` separately. For a
focused intent use `targetPreviewDraw` and `targetDraw` to require the exact
event. A missing preview is a cache miss or a live list that won the race.
`localFocus` records when the live list avoided a separate thread lookup and
focused timeline. Draw timings cover Compose drawing through the first row,
excluding compositor and display latency.

Clear the property with `adb shell 'setprop log.tag.ScOpen ""'` and restart
the app process to disable tracing. Records omit account, room and event IDs
and message content.
