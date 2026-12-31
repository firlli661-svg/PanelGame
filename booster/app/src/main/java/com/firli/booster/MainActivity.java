package com.firli.booster;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private LinearLayout root;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("booster", MODE_PRIVATE);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(20));
        scroll.addView(root);
        setContentView(scroll);
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS,
                    Manifest.permission.RECORD_AUDIO}, 1);
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private Set<String> games() {
        return new HashSet<>(prefs.getStringSet("games", new HashSet<>()));
    }

    private void render() {
        root.removeAllViews();
        TextView title = new TextView(this);
        title.setText("\u26A1 FIRLI Booster");
        title.setTextSize(28);
        title.setTextColor(Color.parseColor("#FF5722"));
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        button("+ Tambah Game", this::addGames);

        if (games().isEmpty()) text("Belum ada game. Tekan Tambah Game.");
        PackageManager pm = getPackageManager();
        for (String pkg : games()) {
            try {
                String name = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
                gameRow(pkg, name, pm.getApplicationIcon(pkg));
            } catch (PackageManager.NameNotFoundException e) {
                Set<String> set = games();
                set.remove(pkg);
                prefs.edit().putStringSet("games", set).apply();
            }
        }

        text("Izin");
        button(mark(Settings.canDrawOverlays(this)) + "Tampil di atas aplikasi (wajib)",
                () -> permission(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        button(mark(Settings.System.canWrite(this)) + "Atur kecerahan",
                () -> permission(Settings.ACTION_MANAGE_WRITE_SETTINGS));
        button(mark(getSystemService(NotificationManager.class).isNotificationPolicyAccessGranted())
                        + "Mode Jangan Ganggu",
                () -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)));
        button("Buka panel tanpa game", () -> startPanel(false));
        button("Matikan panel", () -> stopService(new Intent(this, BoostService.class)));
    }

    private String mark(boolean ok) { return ok ? "\u2705 " : "\u2B1C "; }

    private void gameRow(String pkg, String name, Drawable icon) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        ImageView image = new ImageView(this);
        image.setImageDrawable(icon);
        row.addView(image, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView label = new TextView(this);
        label.setText(name);
        label.setTextSize(16);
        label.setPadding(dp(12), 0, dp(8), 0);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        Button play = new Button(this);
        play.setText("Main");
        play.setOnClickListener(v -> play(pkg));
        row.addView(play);
        Button remove = new Button(this);
        remove.setText("\u2715");
        remove.setOnClickListener(v -> {
            Set<String> set = games();
            set.remove(pkg);
            prefs.edit().putStringSet("games", set).apply();
            render();
        });
        row.addView(remove, new LinearLayout.LayoutParams(dp(56), -2));
        root.addView(row);
    }

    private void addGames() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        apps.sort((a, b) -> a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString()));
        List<String> packages = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (ResolveInfo app : apps) {
            String pkg = app.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || packages.contains(pkg)) continue;
            packages.add(pkg);
            names.add(app.loadLabel(pm).toString());
        }
        Set<String> selected = games();
        boolean[] checked = new boolean[packages.size()];
        for (int i = 0; i < checked.length; i++) checked[i] = selected.contains(packages.get(i));
        new AlertDialog.Builder(this)
                .setTitle("Pilih game")
                .setMultiChoiceItems(names.toArray(new String[0]), checked, (d, i, on) -> {
                    if (on) selected.add(packages.get(i));
                    else selected.remove(packages.get(i));
                })
                .setPositiveButton("Simpan", (d, w) -> {
                    prefs.edit().putStringSet("games", selected).apply();
                    render();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void play(String pkg) {
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null) {
            toast("Game tidak bisa dibuka");
            return;
        }
        if (!startPanel(true)) return;
        // Android 14+ tidak lagi mengizinkan menutup aplikasi lain
        if (Build.VERSION.SDK_INT < 34) {
            ActivityManager am = getSystemService(ActivityManager.class);
            for (ResolveInfo app : getPackageManager().queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                String other = app.activityInfo.packageName;
                if (!other.equals(pkg) && !other.equals(getPackageName())) am.killBackgroundProcesses(other);
            }
        }
        startActivity(launch);
    }

    private boolean startPanel(boolean collapsed) {
        if (!Settings.canDrawOverlays(this)) {
            toast("Aktifkan izin tampil di atas aplikasi dulu");
            permission(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
            return false;
        }
        startForegroundService(new Intent(this, BoostService.class).putExtra("collapsed", collapsed));
        return true;
    }

    private void permission(String action) {
        startActivity(new Intent(action, Uri.parse("package:" + getPackageName())));
    }

    private void button(String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        root.addView(b, new LinearLayout.LayoutParams(-1, -2));
    }

    private void text(String value) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(16);
        t.setPadding(0, dp(16), 0, dp(8));
        root.addView(t);
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
