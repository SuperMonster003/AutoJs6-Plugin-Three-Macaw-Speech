package io.github.supermonster003.autojs6.plugin.three.macaw.speech;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.TextView;

/**
 * Another app that records (roadmap P15.4.1): a visible activity of the test APK, which runs in the test package's own
 * process and UID, records the microphone for `millis` with `AudioRecord` and reports to the plugin process by an
 * explicit broadcast whether it could start, when it started and stopped (elapsedRealtime, comparable across
 * processes), its audio session id, how many samples were not zero, the peak and whether Android silenced it. Plain
 * Java like the other components of the test APK that run in its own process, where no Kotlin runtime is packaged.
 * `MicrophoneContentionProbeTest` starts it through `am start`; the test APK holds `RECORD_AUDIO` only after the probe
 * grants it with `pm grant` (to the test package, not the plugin).
 * zh-CN: 另一个录音的应用 (路线图 P15.4.1): 测试 APK 的可见活动, 运行于测试包自己的进程与 UID, 用 `AudioRecord` 录音 `millis` 毫秒, 以显式广播向插件
 * 进程报告能否开始, 开始与停止的时间 (elapsedRealtime, 跨进程可比), 音频会话 id, 非零采样数, 峰值以及是否被系统静音. 与测试 APK 中其他在自己进程里
 * 运行的组件一样用 Java 写成, 因为那个进程里没有打包 Kotlin 运行时. `MicrophoneContentionProbeTest` 经 `am start` 启动它; 测试 APK 的
 * `RECORD_AUDIO` 由探针以 `pm grant` 授予 (授予的是测试包, 不是插件).
 */
public class RivalRecorderActivity extends Activity {
    public static final String PLUGIN_PACKAGE = "io.github.supermonster003.autojs6.plugin.three.macaw.speech";
    public static final String ACTION_RESULT = "io.github.supermonster003.autojs6.plugin.three.macaw.speech.test.RIVAL_RESULT";
    public static final String EXTRA_RUN = "run";
    public static final String EXTRA_MILLIS = "millis";
    public static final String EXTRA_SOURCE = "source";
    public static final String EXTRA_STAY = "stay";
    public static final String KEY_FAILURE = "failure";
    public static final String KEY_SESSION = "audioSessionId";
    public static final String KEY_STARTED_AT = "startedAt";
    public static final String KEY_STOPPED_AT = "stoppedAt";
    public static final String KEY_SAMPLES = "samples";
    public static final String KEY_NON_ZERO = "nonZero";
    public static final String KEY_PEAK = "peak";
    public static final String KEY_SILENCED_CHECKS = "silencedChecks";
    public static final String KEY_SILENCED_SEEN = "silencedSeen";
    public static final String KEY_READ_ERRORS = "readErrors";
    private static final int RATE = 16_000;

    private volatile boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView view = new TextView(this);
        view.setText("Macaw rival recorder");
        setContentView(view);
        record(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        record(intent);
    }

    private void record(Intent intent) {
        if (busy) return;
        busy = true;
        final int run = intent.getIntExtra(EXTRA_RUN, 0);
        final long millis = Math.max(200L, Math.min(60_000L, intent.getLongExtra(EXTRA_MILLIS, 2_000L)));
        final int source = intent.getIntExtra(EXTRA_SOURCE, MediaRecorder.AudioSource.MIC);
        final boolean stay = intent.getBooleanExtra(EXTRA_STAY, false);
        new Thread(() -> {
            Bundle result = capture(run, millis, source);
            sendBroadcast(new Intent(ACTION_RESULT).setPackage(PLUGIN_PACKAGE).putExtras(result));
            busy = false;
            if (!stay) runOnUiThread(this::finish);
        }, "MacawRivalRecorder").start();
    }

    @SuppressLint("MissingPermission")
    private Bundle capture(int run, long millis, int source) {
        Bundle out = new Bundle();
        out.putInt(EXTRA_RUN, run);
        int minimum = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord record;
        try {
            record = new AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(minimum, RATE / 5 * 2));
        } catch (RuntimeException e) {
            out.putString(KEY_FAILURE, "create: " + e.getMessage());
            return out;
        }
        try {
            if (record.getState() != AudioRecord.STATE_INITIALIZED) {
                out.putString(KEY_FAILURE, "not initialized");
                return out;
            }
            out.putInt(KEY_SESSION, record.getAudioSessionId());
            try {
                record.startRecording();
            } catch (RuntimeException e) {
                out.putString(KEY_FAILURE, "start: " + e.getMessage());
                return out;
            }
            long startedAt = SystemClock.elapsedRealtime();
            out.putLong(KEY_STARTED_AT, startedAt);
            if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                out.putString(KEY_FAILURE, "not recording (state " + record.getRecordingState() + ")");
                record.stop();
                out.putLong(KEY_STOPPED_AT, SystemClock.elapsedRealtime());
                return out;
            }
            short[] buffer = new short[RATE / 50];
            long samples = 0;
            long nonZero = 0;
            int peak = 0;
            int silencedChecks = 0;
            int silencedSeen = 0;
            long lastCheck = 0;
            int readErrors = 0;
            while (SystemClock.elapsedRealtime() - startedAt < millis) {
                int read = record.read(buffer, 0, buffer.length);
                if (read < 0) {
                    readErrors++;
                    if (readErrors > 10) break;
                    continue;
                }
                for (int index = 0; index < read; index++) {
                    int value = Math.abs(buffer[index]);
                    if (value != 0) nonZero++;
                    if (value > peak) peak = value;
                }
                samples += read;
                long now = SystemClock.elapsedRealtime();
                if (Build.VERSION.SDK_INT >= 29 && now - lastCheck >= 200) {
                    lastCheck = now;
                    silencedChecks++;
                    AudioRecordingConfiguration configuration = record.getActiveRecordingConfiguration();
                    if (configuration != null && configuration.isClientSilenced()) silencedSeen++;
                }
            }
            record.stop();
            out.putLong(KEY_STOPPED_AT, SystemClock.elapsedRealtime());
            out.putLong(KEY_SAMPLES, samples);
            out.putLong(KEY_NON_ZERO, nonZero);
            out.putInt(KEY_PEAK, peak);
            out.putInt(KEY_SILENCED_CHECKS, silencedChecks);
            out.putInt(KEY_SILENCED_SEEN, silencedSeen);
            out.putInt(KEY_READ_ERRORS, readErrors);
            return out;
        } finally {
            record.release();
        }
    }
}
