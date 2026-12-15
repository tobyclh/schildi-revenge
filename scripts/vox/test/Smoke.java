package chat.schildi.p6smoke;

import android.app.Instrumentation;
import android.media.*;
import android.os.*;
import java.nio.*;
import java.security.MessageDigest;
import java.lang.reflect.*;

public class Smoke extends Instrumentation {
    private Bundle args;
    public void onCreate(Bundle args) {
        this.args = args;
        start();
    }

    static class Probe extends AudioTrack {
        final MessageDigest hash = MessageDigest.getInstance("SHA-256");
        long start, first;
        int during;
        long lastWrite;

        Probe() throws Exception {
            super(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
                new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setSampleRate(24000).build(),
                24000*4*4, MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE);
            if (setVolume(0f) != SUCCESS) throw new AssertionError("mute failed");
        }
        @Override public int write(ByteBuffer data, int size, int mode) {
            if (first == 0) first = SystemClock.elapsedRealtime() - start;
            ByteBuffer copy = data.duplicate().order(ByteOrder.LITTLE_ENDIAN);
            int n = super.write(data, size, mode);
            during = getUnderrunCount();
            lastWrite = SystemClock.elapsedRealtime() - start;

            for (int i = 0; i < n; i += 4) {
                int v = (int)Math.max(-32768, Math.min(32767, Math.rint(copy.getFloat()*32768)));
                hash.update((byte)v);
                hash.update((byte)(v >> 8));
            }
            return n;
        }
    }

    public void onStart() {
        Bundle report = new Bundle();
        try {
            Class<?> cls = getTargetContext().getClassLoader().loadClass("chat.schildi.revenge.actions.LocalReader");
            Field instance = cls.getDeclaredField("INSTANCE");
            instance.setAccessible(true);
            Object reader = instance.get(null);
            Method stream = cls.getDeclaredMethod("stream", String.class, AudioTrack.class);
            stream.setAccessible(true);
            Field available = cls.getDeclaredField("available");
            available.setAccessible(true);
            report.putBoolean("available", available.getBoolean(reader));
            Method stop = cls.getDeclaredMethod("stop");
            stop.setAccessible(true);
            Probe track = new Probe();
            final long[] times = {0, -1, 0};
            Thread watch = new Thread(() -> {
                try {
                    while (!Thread.interrupted()) {
                        int pos = track.getPlaybackHeadPosition();
                        if (pos > 0 && times[0] == 0) times[0] = SystemClock.elapsedRealtime()-track.start;
                        if (track.getUnderrunCount() > 0 && times[1] < 0) times[1] = pos;
                        if (pos > 2400 && args.containsKey("cancel")) {
                            times[2] = SystemClock.elapsedRealtime();
                            stop.invoke(reader);
                            return;
                        }
                        Thread.sleep(5);
                    }
                } catch (InterruptedException done) {
                } catch (Exception e) { throw new RuntimeException(e); }
            });
            try {
                track.start = SystemClock.elapsedRealtime();
                watch.start();
                long frames;
                try {
                    frames = (Long)stream.invoke(reader, args.getString("text",
                    "I just got home. Give me a minute to put the kettle on, and then I'll tell you what happened."), track);
                } catch (InvocationTargetException e) {
                    if (times[2] == 0 || !(e.getCause() instanceof java.io.IOException)) throw e;
                    report.putString("cancelledPipe", e.getCause().getClass().getSimpleName());
                    frames = -1;
                }
                if (args.containsKey("cancel") && (times[2] == 0 ||
                        track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING)) throw new AssertionError("stop failed");
                report.putLong("elapsedMs", SystemClock.elapsedRealtime()-track.start);
                report.putLong("firstWriteMs", track.first);
                report.putLong("frames", frames);
                report.putInt("underruns", track.getUnderrunCount());
                report.putInt("during", track.during);
                report.putLong("lastWriteMs", track.lastWrite);
                if (times[2] > 0) report.putLong("stopMs", SystemClock.elapsedRealtime()-times[2]);
                report.putLong("firstHeadMs", times[0]);
                report.putLong("firstUnderrunFrame", times[1]);
                StringBuilder hex = new StringBuilder();
                for (byte b: track.hash.digest()) hex.append(String.format("%02x", b));
                report.putString("pcm16", hex.toString());
            } finally { watch.interrupt(); watch.join(); track.release(); }
            finish(-1, report);
        } catch (Throwable error) {
            report.putString("failure", android.util.Log.getStackTraceString(error));
            finish(0, report);
        }
    }
}
