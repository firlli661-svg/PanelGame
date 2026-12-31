package com.firli.mancing;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import java.util.Random;

/** Lempar -> tunggu -> sambar -> gulung (tahan) tanpa membuat tali putus. */
class GameView extends View {
    private static final int IDLE = 0, WAIT = 1, BITE = 2, REEL = 3;
    private static final String[] FISH = {"Ikan Teri", "Ikan Nila", "Ikan Lele", "Ikan Gurame", "Ikan Tuna", "Ikan Hiu", "Ikan Emas Legenda"};
    private static final int[] VALUE = {5, 12, 20, 35, 70, 150, 500};
    private static final int[] WEIGHT = {30, 25, 18, 13, 8, 5, 1};
    private static final int[] COLOR = {0xFFB0BEC5, 0xFF81C784, 0xFF8D6E63, 0xFFFF8A65, 0xFF5C6BC0, 0xFF78909C, 0xFFFFD600};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();
    private final SharedPreferences prefs;
    private int state = IDLE;
    private int fish;
    private long timer, last;
    private float tension, progress;
    private boolean holding;
    private String message = "Ketuk untuk melempar kail";

    GameView(Context context) {
        super(context);
        prefs = context.getSharedPreferences("mancing", Context.MODE_PRIVATE);
    }

    int level() { return prefs.getInt("level", 1); }
    int upgradeCost() { return level() * 150; }
    private int coins() { return prefs.getInt("coins", 0); }

    void addCoins(int n) {
        prefs.edit().putInt("coins", coins() + n).apply();
        invalidate();
    }

    boolean upgrade() {
        int cost = upgradeCost();
        if (coins() < cost) return false;
        prefs.edit().putInt("coins", coins() - cost).putInt("level", level() + 1).apply();
        invalidate();
        return true;
    }

    void release() { holding = false; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            long now = SystemClock.elapsedRealtime();
            if (state == IDLE) {
                state = WAIT;
                timer = now + 1500 + random.nextInt(3500);
                message = "Tunggu ikan menyambar...";
            } else if (state == WAIT) {
                state = IDLE;
                message = "Terlalu cepat! Ketuk untuk melempar lagi";
            } else if (state == BITE) {
                state = REEL;
                fish = pickFish();
                tension = 30;
                progress = 25;
                holding = true;
                last = now;
                message = "Tahan untuk gulung, lepas kalau tali tegang";
            } else {
                holding = true;
            }
            invalidate();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            holding = false;
        }
        return true;
    }

    private int pickFish() {
        int total = 0;
        int[] w = new int[WEIGHT.length];
        for (int i = 0; i < w.length; i++) {
            w[i] = WEIGHT[i] + (i >= 3 ? (level() - 1) : 0);
            total += w[i];
        }
        int r = random.nextInt(total);
        for (int i = 0; i < w.length; i++) {
            r -= w[i];
            if (r < 0) return i;
        }
        return 0;
    }

    private void update() {
        long now = SystemClock.elapsedRealtime();
        if (state == WAIT && now >= timer) {
            state = BITE;
            timer = now + 1200;
            message = "SAMBAR! Ketuk sekarang!";
        } else if (state == BITE && now >= timer) {
            state = IDLE;
            message = "Ikannya kabur. Ketuk untuk melempar";
        } else if (state == REEL) {
            float dt = Math.min(0.05f, (now - last) / 1000f);
            last = now;
            float strength = 1f + fish * 0.18f;
            if (holding) {
                progress += 28 * dt / strength * (1 + level() * 0.08f);
                tension += 45 * dt * strength / (1 + level() * 0.12f);
            } else {
                progress -= 9 * dt * strength;
                tension -= 60 * dt;
            }
            tension = Math.max(0, tension);
            if (tension >= 100) {
                state = IDLE;
                message = "Tali putus! Ketuk untuk melempar";
            } else if (progress <= 0) {
                state = IDLE;
                message = "Ikan lepas. Ketuk untuk melempar";
            } else if (progress >= 100) {
                state = IDLE;
                addCoins(VALUE[fish]);
                prefs.edit().putInt("caught", prefs.getInt("caught", 0) + 1).apply();
                message = "Dapat " + FISH[fish] + "! +" + VALUE[fish] + " koin";
            }
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        update();
        float w = getWidth(), h = getHeight(), u = w / 100f;
        float water = h * 0.42f;
        paint.setShader(null);
        paint.setColor(0xFF81D4FA);
        c.drawRect(0, 0, w, water, paint);
        paint.setShader(new LinearGradient(0, water, 0, h, 0xFF0288D1, 0xFF01325A, Shader.TileMode.CLAMP));
        c.drawRect(0, water, w, h, paint);
        paint.setShader(null);
        paint.setColor(0xFFFFEB3B);
        c.drawCircle(w * 0.82f, h * 0.12f, 8 * u, paint);

        // dermaga, pemancing, joran
        paint.setColor(0xFF795548);
        c.drawRect(0, water - 4 * u, w * 0.3f, water + 2 * u, paint);
        c.drawRect(w * 0.22f, water, w * 0.25f, water + 16 * u, paint);
        paint.setColor(0xFFD84315);
        c.drawRect(w * 0.12f, water - 20 * u, w * 0.2f, water - 4 * u, paint);
        paint.setColor(0xFFFFCC80);
        c.drawCircle(w * 0.16f, water - 25 * u, 5 * u, paint);
        paint.setColor(0xFF3E2723);
        paint.setStrokeWidth(u);
        float tipX = w * 0.45f, tipY = water - 36 * u;
        c.drawLine(w * 0.18f, water - 14 * u, tipX, tipY, paint);

        if (state != IDLE) {
            long t = SystemClock.elapsedRealtime();
            float bobX = w * 0.68f;
            float bobY = water + (float) Math.sin(t / (state == WAIT ? 300.0 : 60.0)) * (state == WAIT ? u : 3 * u);
            paint.setColor(Color.WHITE);
            paint.setStrokeWidth(u * 0.3f);
            c.drawLine(tipX, tipY, bobX, bobY, paint);
            paint.setColor(Color.RED);
            c.drawCircle(bobX, bobY, 2.5f * u, paint);
        }

        if (state == REEL) {
            fishShape(c, w * 0.68f, water + (h - water) * (1 - progress / 100f) * 0.6f + 8 * u, 6 * u + fish * u, COLOR[fish]);
            gauge(c, "Tegangan tali", tension, h * 0.82f, tension > 70 ? Color.RED : Color.GREEN);
            gauge(c, "Gulungan", progress, h * 0.91f, 0xFFFFC107);
        } else {
            long t = SystemClock.elapsedRealtime();
            for (int i = 0; i < 4; i++) {
                float x = (t / (20f + i * 7) + i * 300) % (w + 20 * u) - 10 * u;
                fishShape(c, x, water + (h - water) * (0.2f + i * 0.18f), (3 + i) * u, COLOR[i]);
            }
        }

        paint.setColor(Color.BLACK);
        paint.setTextSize(4.5f * u);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText("Koin: " + coins() + "   Ikan: " + prefs.getInt("caught", 0) + "   Joran Lv." + level(), 3 * u, 7 * u, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(4.2f * u);
        c.drawText(message, w / 2, 16 * u, paint);
        postInvalidateOnAnimation();
    }

    private void fishShape(Canvas c, float x, float y, float s, int color) {
        paint.setColor(color);
        c.drawOval(x - s, y - s * 0.55f, x + s, y + s * 0.55f, paint);
        android.graphics.Path tail = new android.graphics.Path();
        tail.moveTo(x - s * 0.8f, y);
        tail.lineTo(x - s * 1.6f, y - s * 0.6f);
        tail.lineTo(x - s * 1.6f, y + s * 0.6f);
        tail.close();
        c.drawPath(tail, paint);
        paint.setColor(Color.BLACK);
        c.drawCircle(x + s * 0.55f, y - s * 0.1f, s * 0.1f, paint);
    }

    private void gauge(Canvas c, String name, float value, float y, int color) {
        float w = getWidth(), u = w / 100f;
        paint.setColor(0x88000000);
        c.drawRect(8 * u, y, w - 8 * u, y + 4 * u, paint);
        paint.setColor(color);
        c.drawRect(8 * u, y, 8 * u + (w - 16 * u) * Math.min(100, value) / 100f, y + 4 * u, paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(3.5f * u);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText(name, 8 * u, y - u, paint);
    }
}
