package com.firli.mancing;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;

public class MainActivity extends Activity {
    // ID TES dari Google: tidak menghasilkan uang. Ganti dengan ID AdMob sendiri saat rilis.
    private static final String BANNER_ID = "ca-app-pub-3940256099942544/6300978111";
    private static final String REWARDED_ID = "ca-app-pub-3940256099942544/5224354917";

    private GameView game;
    private AdView banner;
    private RewardedAd rewarded;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setFitsSystemWindows(true);

        LinearLayout bar = new LinearLayout(this);
        game = new GameView(this);
        add(bar, "Upgrade joran", this::upgrade);
        add(bar, "Iklan +100 koin", this::watchAd);
        root.addView(bar);
        root.addView(game, new LinearLayout.LayoutParams(-1, 0, 1));

        banner = new AdView(this);
        banner.setAdUnitId(BANNER_ID);
        banner.setAdSize(AdSize.BANNER);
        root.addView(banner, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);

        MobileAds.initialize(this, status -> { });
        banner.loadAd(new AdRequest.Builder().build());
        loadRewarded();
    }

    private void add(LinearLayout bar, String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        bar.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void upgrade() {
        int cost = game.upgradeCost();
        new AlertDialog.Builder(this)
                .setTitle("Joran level " + game.level())
                .setMessage("Upgrade seharga " + cost + " koin?\nTali lebih kuat dan ikan langka lebih sering.")
                .setPositiveButton("Beli", (d, w) -> {
                    if (!game.upgrade()) toast("Koin belum cukup");
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void loadRewarded() {
        RewardedAd.load(this, REWARDED_ID, new AdRequest.Builder().build(), new RewardedAdLoadCallback() {
            @Override
            public void onAdLoaded(RewardedAd ad) { rewarded = ad; }

            @Override
            public void onAdFailedToLoad(LoadAdError error) { rewarded = null; }
        });
    }

    private void watchAd() {
        if (rewarded == null) {
            toast("Iklan belum siap, cek internet lalu coba lagi");
            loadRewarded();
            return;
        }
        RewardedAd ad = rewarded;
        rewarded = null;
        ad.show(this, reward -> game.addCoins(100));
        loadRewarded();
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }

    @Override
    protected void onPause() {
        banner.pause();
        game.release();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        banner.resume();
    }

    @Override
    protected void onDestroy() {
        banner.destroy();
        super.onDestroy();
    }
}
