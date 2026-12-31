package com.firli.panel17;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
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
import java.util.function.IntConsumer;

public class PanelService extends Service {
    private static final String CHANNEL = "panel";
    private static final String STOP = "stop";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private SharedPreferences prefs;
    private View current;
    private TextView info;
    private Button torchButton;
    private CameraManager camera;
    private String torchId;
    private boolean torchOn;

    private final CameraManager.TorchCallback torchCallback = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String id, boolean enabled) {
            if (id.equals(torchId)) {
                torchOn = enabled;
                if (torchButton != null) torchButton.setText(torchLabel());
            }
        }
    };

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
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
        prefs = getSharedPreferences("panel", MODE_PRIVATE);
        camera = getSystemService(CameraManager.class);
        try {
            for (String id : camera.getCameraIdList()) {
                Boolean flash = camera.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (flash != null && flash) { torchId = id; break; }
            }
        } catch (Exception ignored) { }
        camera.registerTorchCallback(torchCallback, handler);

        lp = new WindowManager.LayoutParams(-2, -2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = prefs.getInt("x", dp(16));
        lp.y = prefs.getInt("y", dp(120));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startInForeground();
        if ((intent != null && STOP.equals(intent.getAction())) || !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (current == null) {
            showPanel();
            handler.post(refresh);
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(refresh);
        camera.unregisterTorchCallback(torchCallback);
        removeCurrent();
        super.onDestroy();
    }

    private void startInForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Panel aktif", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, PanelService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_panel)
                .setContentTitle("Panel 17 aktif")
                .setContentText("Panel tampil di atas aplikasi")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(null, "Matikan", stop).build());
        // Minta tampil sebagai Live Update (Android 16 ke atas)
        b.getExtras().putBoolean("android.requestPromotedOngoing", true);
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, b.build());
        }
    }

    // ---------- Tampilan ----------

    private void showPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(8), dp(12), dp(12));
        panel.setBackground(round(Color.parseColor("#EE151A21"), 20));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label("\u2630  PANEL 17 (geser)", 16);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(44), 1));
        title.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(button("\u2014", this::showBubble), new LinearLayout.LayoutParams(dp(48), dp(44)));
        header.addView(button("\u2715", this::stopSelf), new LinearLayout.LayoutParams(dp(48), dp(44)));
        panel.addView(header);
        drag(header, null);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        info = label("", 13);
        body.addView(info);
        updateInfo();

        torchButton = button(torchLabel(), this::toggleTorch);
        body.addView(torchButton);
        body.addView(button("Wi-Fi & Internet", () -> open(Build.VERSION.SDK_INT >= 29
                ? Settings.Panel.ACTION_INTERNET_CONNECTIVITY : Settings.ACTION_WIFI_SETTINGS)));
        body.addView(button("Bluetooth", () -> open(Settings.ACTION_BLUETOOTH_SETTINGS)));
        body.addView(button("Pengaturan layar", () -> open(Settings.ACTION_DISPLAY_SETTINGS)));
        body.addView(button("Pilih kontak (Android 17)", () -> startActivity(
                new Intent(this, PickerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))));

        AudioManager audio = getSystemService(AudioManager.class);
        slider(body, "Volume media", audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                audio.getStreamVolume(AudioManager.STREAM_MUSIC),
                v -> audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0));

        slider(body, "Kecerahan", 254,
                Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128) - 1,
                this::setBrightness);

        slider(body, "Transparansi panel", 60, prefs.getInt("fade", 0), v -> {
            prefs.edit().putInt("fade", v).apply();
            panel.setAlpha(1f - v / 100f);
        });
        panel.setAlpha(1f - prefs.getInt("fade", 0) / 100f);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        int width = dp(260);
        body.measure(View.MeasureSpec.makeMeasureSpec(width - dp(24), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.6f);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, Math.min(body.getMeasuredHeight(), maxHeight)));

        show(panel, width);
    }

    private void showBubble() {
        TextView bubble = label("17", 20);
        bubble.setGravity(Gravity.CENTER);
        bubble.setBackground(round(Color.parseColor("#DD1B7F4C"), 30));
        drag(bubble, this::showPanel);
        info = null;
        torchButton = null;
        lp.height = dp(60);
        show(bubble, dp(60));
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

    private String torchLabel() { return torchOn ? "Senter: NYALA" : "Senter: MATI"; }

    private void toggleTorch() {
        if (torchId == null) { toast("HP ini tidak punya senter"); return; }
        try {
            camera.setTorchMode(torchId, !torchOn);
        } catch (Exception e) {
            toast("Senter sedang dipakai aplikasi lain");
        }
    }

    private void setBrightness(int value) {
        if (!Settings.System.canWrite(this)) {
            toast("Buka Panel 17 lalu aktifkan izin nomor 2");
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
        info.setText("Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + "Baterai " + level + "%  \u2022  " + (temp / 10f) + "\u00B0C\n"
                + "RAM kosong " + (mem.availMem >> 20) + " / " + (mem.totalMem >> 20) + " MB");
    }

    private void open(String action) {
        try {
            startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            toast("Menu tidak tersedia di HP ini");
        }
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
