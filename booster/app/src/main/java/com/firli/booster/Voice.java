package com.firli.booster;

import android.annotation.SuppressLint;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import java.util.Arrays;

/** Rekam suara (maks. 10 detik), lalu putar dengan 3 pilihan efek. */
class Voice {
    static final int TUPAI = 0, RAKSASA = 1, ROBOT = 2;
    private static final int RATE = 16000;

    private volatile boolean recording;
    private volatile short[] clip = new short[0];
    private Thread thread;
    private AudioTrack track;

    boolean isRecording() { return recording; }

    boolean hasClip() { return clip.length > 0; }

    @SuppressLint("MissingPermission")
    boolean start(Runnable done) {
        stopPlayback();
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) return false;
        AudioRecord recorder = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 4096));
        if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
            recorder.release();
            return false;
        }
        recording = true;
        thread = new Thread(() -> {
            short[] data = new short[RATE * 10];
            int size = 0;
            recorder.startRecording();
            while (recording && size < data.length) {
                int n = recorder.read(data, size, Math.min(1024, data.length - size));
                if (n <= 0) break;
                size += n;
            }
            recorder.stop();
            recorder.release();
            clip = Arrays.copyOf(data, size);
            recording = false;
            done.run();
        });
        thread.start();
        return true;
    }

    void stop() { recording = false; }

    void play(int effect) {
        short[] source = clip;
        if (source.length == 0 || recording) return;
        stopPlayback();
        short[] out = source;
        int rate = RATE;
        if (effect == TUPAI) rate = RATE * 3 / 2;
        else if (effect == RAKSASA) rate = RATE * 7 / 10;
        else {
            out = new short[source.length];
            for (int i = 0; i < source.length; i++) {
                out[i] = (short) (source[i] * Math.sin(2 * Math.PI * 60 * i / RATE));
            }
        }
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(out.length * 2)
                .build();
        track.write(out, 0, out.length);
        track.play();
    }

    void release() {
        recording = false;
        stopPlayback();
    }

    private void stopPlayback() {
        if (track != null) {
            track.release();
            track = null;
        }
    }
}
