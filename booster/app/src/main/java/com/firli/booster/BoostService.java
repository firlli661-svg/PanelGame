package com.firli.booster;

import android.Manifest;
import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;

public class BoostService extends Service {
    private static final String CHANNEL = "booster";
    private static final String STOP = "stop";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final Voice voice = new Voice();
    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private SharedPreferences prefs;
    private View current;
    private View crosshair;
    private TextView info;
    private Button recordButton;
    private String ping = "...";
    private long started;
    private boolean dnd;
    private int oldFilter;
    private boolean keepOn;

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            measurePing();
            updateInfo();
            handler.postDelayed(this, 3000);
        }
    };

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        wm = getSystemService(WindowManager.class);
        prefs = getSharedPreferences("booster", MODE_PRIVATE);
        started = SystemClock.elapsedRealtime();
        lp = new WindowManager.LayoutParams(-2, -2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = prefs.getInt("x", dp(8));
        lp.y = prefs.getInt("y", dp(80));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startInForeground();
        if ((intent != null && STOP.equals(intent.getAction())) || !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && intent.getBooleanExtra("collapsed", false)) showBubble();
        else showPanel();
        handler.removeCallbacks(refresh);
        handler.post(refresh);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        network.shutdownNow();
        voice.release();
        if (dnd) getSystemService(NotificationManager.class).setInterruptionFilter(oldFilter);
        if (crosshair != null) wm.removeView(crosshair);
        removeCurrent();
        super.onDestroy();
    }

    private void startInForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Panel game", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, BoostService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_booster)
                .setContentTitle("FIRLI Booster aktif")
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Matikan", stop).build())
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            }
            startForeground(1, n, type);
        } else {
            startForeground(1, n);
        }
    }

    // ---------- Tampilan ----------

    private void showPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(8), dp(12), dp(12));
        panel.setBackground(round(Color.parseColor("#EE17121A"), 20));

        LinearLayout header = new LinearLayout(this);
        TextView title = label("\u26A1 BOOSTER (geser)", 15);
        title.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(44), 1));
        header.addView(button("\u2014", this::showBubble), new LinearLayout.LayoutParams(dp(48), dp(44)));
        header.addView(button("\u2715", this::stopSelf), new LinearLayout.LayoutParams(dp(48), dp(44)));
        panel.addView(header);
        drag(header, null);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        info = label("", 13);
        body.addView(info);
        updateInfo();

        body.addView(label("PENGUBAH SUARA", 14));
        recordButton = button(voice.isRecording() ? "\u23F9 Stop rekam" : "\uD83C\uDFA4 Rekam suara", this::toggleRecord);
        body.addView(recordButton);
        body.addView(button("\uD83D\uDC3F Suara Tupai", () -> play(Voice.TUPAI)));
        body.addView(button("\uD83D\uDC79 Suara Raksasa", () -> play(Voice.RAKSASA)));
        body.addView(button("\uD83E\uDD16 Suara Robot", () -> play(Voice.ROBOT)));

        body.addView(label("FITUR GAME", 14));
        body.addView(button("Crosshair: nyala / mati", this::toggleCrosshair));
        body.addView(button("Jangan Ganggu: nyala / mati", this::toggleDnd));
        body.addView(button("Layar tetap menyala: ubah", () -> {
            keepOn = !keepOn;
            applyKeepOn();
            toast(keepOn ? "Layar tetap menyala" : "Layar normal");
        }));

        AudioManager audio = getSystemService(AudioManager.class);
        slider(body, "Volume game", audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                audio.getStreamVolume(AudioManager.STREAM_MUSIC),
                v -> audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0));
        slider(body, "Kecerahan", 254,
                Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128) - 1,
                this::setBrightness);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        int width = dp(250);
        body.measure(View.MeasureSpec.makeMeasureSpec(width - dp(24), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.65f);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, Math.min(body.getMeasuredHeight(), maxHeight)));
        show(panel, width);
    }

    private void showBubble() {
        TextView bubble = label("\u26A1", 24);
        bubble.setGravity(Gravity.CENTER);
        bubble.setBackground(round(Color.parseColor("#CCE64A19"), 30));
        drag(bubble, this::showPanel);
        info = null;
        recordButton = null;
        show(bubble, dp(52));
    }

    private void applyKeepOn() {
        if (keepOn) lp.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        else lp.flags &= ~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        if (current != null) wm.updateViewLayout(current, lp);
    }

    private void show(View view, int width) {
        removeCurrent();
        lp.width = width;
        lp.height = view instanceof LinearLayout ? -2 : width;
        current = view;
        wm.addView(view, lp);
        view.post(this::keepOnScreen);
    }

    private void removeCurrent() {
        if (current != null) {
            wm.removeView(current);
            current = null;
        }
    }

    private void keepOnScreen() {
        if (current == null) return;
        int maxX = getResources().getDisplayMetrics().widthPixels - current.getWidth();
        int maxY = getResources().getDisplayMetrics().heightPixels - current.getHeight();
        lp.x = Math.max(0, Math.min(lp.x, maxX));
        lp.y = Math.max(0, Math.min(lp.y, maxY));
        wm.updateViewLayout(current, lp);
    }

    /** Geser jendela; kalau hanya diketuk, jalankan onTap. */
    private void drag(View handle, Runnable onTap) {
        int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        handle.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startX, startY;
            boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = lp.x;
                        startY = lp.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downX;
                        float dy = e.getRawY() - downY;
                        if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                        if (moved) {
                            lp.x = startX + (int) dx;
                            lp.y = startY + (int) dy;
                            keepOnScreen();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (moved) prefs.edit().putInt("x", lp.x).putInt("y", lp.y).apply();
                        else if (onTap != null) onTap.run();
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    // ---------- Fitur ----------

    private void toggleRecord() {
        if (voice.isRecording()) {
            voice.stop();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Izinkan mikrofon untuk FIRLI Booster di Info aplikasi");
            return;
        }
        boolean ok = voice.start(() -> handler.post(() -> {
            if (recordButton != null) recordButton.setText("\uD83C\uDFA4 Rekam ulang");
        }));
        if (ok) recordButton.setText("\u23F9 Stop rekam");
        else toast("Mikrofon sedang dipakai");
    }

    private void play(int effect) {
        if (voice.isRecording()) toast("Stop rekam dulu");
        else if (!voice.hasClip()) toast("Rekam suara dulu");
        else voice.play(effect);
    }

    private void toggleCrosshair() {
        if (crosshair != null) {
            wm.removeView(crosshair);
            crosshair = null;
            return;
        }
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.GREEN);
        paint.setStrokeWidth(dp(2));
        crosshair = new View(this) {
            @Override
            protected void onDraw(Canvas canvas) {
                float c = getWidth() / 2f;
                float gap = c / 3f;
                canvas.drawLine(0, c, c - gap, c, paint);
                canvas.drawLine(c + gap, c, c * 2, c, paint);
                canvas.drawLine(c, 0, c, c - gap, paint);
                canvas.drawLine(c, c + gap, c, c * 2, paint);
            }
        };
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(dp(28), dp(28),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.CENTER;
        // Android 12+ membatasi overlay tembus sentuhan
        p.alpha = 0.8f;
        wm.addView(crosshair, p);
    }

    private void toggleDnd() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (!nm.isNotificationPolicyAccessGranted()) {
            toast("Aktifkan izin Jangan Ganggu di aplikasi Booster");
            return;
        }
        if (!dnd) oldFilter = nm.getCurrentInterruptionFilter();
        dnd = !dnd;
        nm.setInterruptionFilter(dnd ? NotificationManager.INTERRUPTION_FILTER_PRIORITY : oldFilter);
        toast(dnd ? "Jangan Ganggu aktif" : "Jangan Ganggu mati");
    }

    private void measurePing() {
        if (info == null || network.isShutdown()) return;
        network.execute(() -> {
            String result;
            long start = SystemClock.elapsedRealtime();
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress("1.1.1.1", 443), 2000);
                result = (SystemClock.elapsedRealtime() - start) + " ms";
            } catch (Exception e) {
                result = "offline";
            }
            String value = result;
            handler.post(() -> {
                ping = value;
                updateInfo();
            });
        });
    }

    private void setBrightness(int value) {
        if (!Settings.System.canWrite(this)) {
            toast("Aktifkan izin kecerahan di aplikasi Booster");
            return;
        }
        Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, value + 1);
    }

    private void updateInfo() {
        if (info == null) return;
        ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(mem);
        Intent battery = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = battery == null ? 0 : battery.getIntExtra(BatteryManager.EXTRA_LEVEL, 0);
        int temp = battery == null ? 0 : battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
        long minutes = (SystemClock.elapsedRealtime() - started) / 60000;
        info.setText("Ping " + ping + "  \u2022  Main " + minutes + " mnt\n"
                + "Baterai " + level + "%  \u2022  " + (temp / 10f) + "\u00B0C\n"
                + "RAM kosong " + (mem.availMem >> 20) + " MB");
    }

    // ---------- Pembantu ----------

    private void slider(LinearLayout parent, String name, int max, int value, IntConsumer onChange) {
        parent.addView(label(name, 13));
        SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        bar.setProgress(Math.max(0, value));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (fromUser) onChange.accept(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        parent.addView(bar, new LinearLayout.LayoutParams(-1, dp(36)));
    }

    private TextView label(String text, int size) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        return t;
    }

    private Button button(String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackground(round(Color.parseColor("#2A3442"), 12));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(44));
        p.topMargin = dp(6);
        b.setLayoutParams(p);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
