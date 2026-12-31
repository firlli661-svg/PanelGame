package com.firli.panel17;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        int p = (int) (24 * getResources().getDisplayMetrics().density);
        root.setPadding(p, p, p, p);

        TextView title = new TextView(this);
        title.setText("Panel 17");
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        status = new TextView(this);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, p, 0, p);
        root.addView(status);

        add(root, "1. Izinkan tampil di atas aplikasi", () -> openPermission(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        add(root, "2. Izinkan atur kecerahan (opsional)", () -> openPermission(Settings.ACTION_MANAGE_WRITE_SETTINGS));
        add(root, "3. Tampilkan panel", () -> {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Aktifkan izin nomor 1 dulu", Toast.LENGTH_LONG).show();
                return;
            }
            startForegroundService(new Intent(this, PanelService.class));
        });
        add(root, "Matikan panel", () -> stopService(new Intent(this, PanelService.class)));
        setContentView(root);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        status.setText("Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + "Tampil di atas aplikasi: " + (Settings.canDrawOverlays(this) ? "AKTIF" : "BELUM") + "\n"
                + "Atur kecerahan: " + (Settings.System.canWrite(this) ? "AKTIF" : "BELUM"));
    }

    private void openPermission(String action) {
        startActivity(new Intent(action, Uri.parse("package:" + getPackageName())));
    }

    private void add(LinearLayout parent, String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(v -> action.run());
        parent.addView(b, new LinearLayout.LayoutParams(-1, -2));
    }
}
