# Optional X17U message reader

This is a local arm64 build using the Predictor only epoch 6 checkpoint from the
Mellow listening test. It requires the private model files. The APK contains
the executable and settings only. Ordinary builds without the executable or
without the provisioned files hide the actions. Enabled devices can long-press
a text message or notice to read it aloud. Long-press again to stop.

## Rebuild on Spinny

The existing source tree is at /mnt/data/dot-tts/check-17/x17/r2/src.
Its upstream base is Vox 4314095151428f029c5bac36916508a1166a7518 with
/mnt/data/dot-tts/check-17/mellow/mellow.patch already applied.
The script applies stream.patch to a temporary copy so benchmark binaries stay intact.

```sh
bash scripts/vox/build-native.sh
export RUSTUP_TOOLCHAIN=1.99.1 ANDROID_HOME=$HOME/Android/Sdk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/28.2.13676358
./gradlew :androidApp:assembleRelease -PandroidAbi=arm64-v8a -PandroidVersionCode=26121509
```

Use the existing signing identity and check the installed version before updating.
For a first install only, provision the existing X17U assets before launching the app.
The script refuses to overwrite a provisioned directory.

```sh
ssh xiaomi17u 'su -c "sh -s -- $HOME/dot-s3-test"' < scripts/vox/stage.sh
```

The residual6 overlay restores the base talker and replaces the final predictor
block. Do not run the underlying selective-q4 model alone. Vulkan strict is
required. Input passes over stdin, never via argv. Audio is 24 kHz float32 mono
on stdout. Android handles focus and playback. The helper process exits after
each message, so model loading contributes to latency each time. A four-second
AudioTrack queue provides backpressure. For the 2,4,16 frame schedule the
500 ms start threshold waits for the third batch. Playback can continue while
the process is alive. There is no Android foreground service or lock-screen control.

## Muted device check

Build the temporary same-signature instrumentation with
`bash scripts/vox/test/build.sh`. Install the resulting test APK only on the
test device. Instrumentation restarts Schildi. Run when idle.

```sh
ssh xiaomi17u 'su -c "am instrument -w chat.schildi.p6smoke/.Smoke"'
ssh xiaomi17u 'su -c "am instrument -w -e cancel true chat.schildi.p6smoke/.Smoke"'
ssh xiaomi17u 'su -c "pm uninstall chat.schildi.p6smoke"'
```

The probe mutes its own AudioTrack, invokes the release streaming method and
hashes PCM rounded with the listening viewer WAV convention. The After work
fixture should return 124800 frames and the following SHA-256.

```
93fa5236fda67c9b3535e4992477f37bef247880122df418075be8b1fd0ed707
```

The test bypasses menu taps and the audio focus request. firstHeadMs measures
the first advancing playback head, including loading. firstWriteMs measures
the first PCM delivery. firstUnderrunFrame is -1 when none was observed.

## Mixed-language text

SpeechInput removes kana and Han characters from the spoken copy, keeping
neighboring English words separate. This also omits Chinese text written with
the same characters. Romanized words remain. Mixed inputs keep the calendar
expansion for hours and month/day ranges. The reader always uses English.
No read action appears if no letters or digits remain. The displayed message
and stored Matrix event remain unchanged.
