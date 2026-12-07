package com.liquidglass.statusbar;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsActivity extends Activity {
    private SharedPreferences sp;
    private boolean worldReadableFailed;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable notifyRunnable = () ->
            sendBroadcast(new Intent(Config.ACTION_REFRESH).setPackage("com.android.systemui"));
    private EditText hexEdit;
    private boolean dumpReceiverOn;

    private final BroadcastReceiver dumpReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String text = i.getStringExtra("text");
            if (text == null) text = "";
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("liquidglass-dump", text));
            Toast.makeText(SettingsActivity.this,
                    "Panel yapısı panoya kopyalandı (" + (text.length() / 1024) + " KB). Sohbete yapıştır.",
                    Toast.LENGTH_LONG).show();
        }
    };

    @SuppressWarnings({"deprecation", "WorldReadableFiles"})
    private SharedPreferences openPrefs() {
        try {
            return getSharedPreferences(Config.PREFS, MODE_WORLD_READABLE);
        } catch (SecurityException e) {
            worldReadableFailed = true;
            return getSharedPreferences(Config.PREFS, MODE_PRIVATE);
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = openPrefs();

        ScrollView sv = new ScrollView(this);
        sv.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(24));
        sv.addView(root);
        setContentView(sv);

        TextView title = new TextView(this);
        title.setText("Liquid Glass Panel");
        title.setTextSize(22);
        root.addView(title);

        TextView info = new TextView(this);
        info.setText("LSPosed > Modüller > bu modülü etkinleştir > kapsam: yalnızca Sistem Arayüzü "
                + "(com.android.systemui). Sonra aşağıdan SystemUI'yı yeniden başlat. "
                + "Cam efekti RedMagic kontrol merkezindeki tuşlara, kaydırıcılara ve medya kartına "
                + "eklenir; mevcut renkleri bozmaz. Ayarlar anında uygulanır.");
        info.setPadding(0, dp(8), 0, dp(12));
        root.addView(info);

        Switch enabled = new Switch(this);
        enabled.setText("Cam efektini etkinleştir");
        enabled.setChecked(sp.getBoolean(Config.K_ENABLED, true));
        enabled.setOnCheckedChangeListener((v, on) -> {
            sp.edit().putBoolean(Config.K_ENABLED, on).apply();
            scheduleNotify();
        });
        root.addView(enabled);

        toggle(root, "Tuşlara uygula", Config.K_TILES, true);
        toggle(root, "Parlaklık / ses kaydırıcılarına uygula", Config.K_SLIDERS, true);
        toggle(root, "Medya kartına uygula", Config.K_MEDIA, true);

        seek(root, "Tuş arka planı opaklığı (düşük = daha saydam)", Config.K_TILE_ALPHA, 85, 10);
        seek(root, "Üst ışık yansıması", Config.K_GLOSS, 55, 0);
        seek(root, "Parlak nokta (sol üst)", Config.K_SPECULAR, 60, 0);
        seek(root, "Kenar ışık çizgisi", Config.K_RIM, 70, 0);
        seek(root, "Renkli kenar ışığı (kırılma)", Config.K_CHROMA, 40, 0);
        seek(root, "Alt derinlik (koyulaşma)", Config.K_DEPTH, 35, 0);
        seek(root, "Cam rengi yoğunluğu", Config.K_TINT_ALPHA, 0, 0);

        toggle(root, "Her kartın arkasını bulanıklaştır (deneysel, kapalı başlar)", Config.K_BLUR, false);
        seek(root, "Kart arkası bulanıklık yarıçapı", Config.K_BLUR_RADIUS, 30, 0);

        label(root, "Cam rengi (hex)");
        hexEdit = new EditText(this);
        hexEdit.setSingleLine();
        hexEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hexEdit.setText(String.format("#%06X", sp.getInt(Config.K_TINT_COLOR, 0xFFFFFFFF) & 0xFFFFFF));
        root.addView(hexEdit);
        Button applyColor = new Button(this);
        applyColor.setText("Rengi uygula");
        applyColor.setOnClickListener(v -> {
            try {
                int c = Color.parseColor(hexEdit.getText().toString().trim()) | 0xFF000000;
                sp.edit().putInt(Config.K_TINT_COLOR, c).apply();
                scheduleNotify();
            } catch (IllegalArgumentException e) {
                Toast.makeText(this, "Geçersiz renk. Örnek: #FFFFFF", Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(applyColor);

        Button restart = new Button(this);
        restart.setText("SystemUI'yı yeniden başlat (root izni ister)");
        restart.setOnClickListener(v -> restartSystemUi());
        root.addView(restart);

        Button dump = new Button(this);
        dump.setText("Panel yapısını panoya kopyala (tanılama)");
        dump.setOnClickListener(v -> {
            scheduleNotify(); // önce ayarlar güncellensin
            handler.postDelayed(() -> sendBroadcast(
                    new Intent(Config.ACTION_DUMP).setPackage("com.android.systemui")), 400);
        });
        root.addView(dump);

        Button reset = new Button(this);
        reset.setText("Varsayılana sıfırla");
        reset.setOnClickListener(v -> {
            sp.edit().clear().apply();
            scheduleNotify();
            recreate();
        });
        root.addView(reset);

        if (worldReadableFailed) {
            TextView warn = new TextView(this);
            warn.setText("Uyarı: Ayar dosyası okunabilir yapılamadı. LSPosed'da modülün "
                    + "etkin olduğundan emin ol, aksi halde ayarlar SystemUI'ya ulaşmaz.");
            warn.setPadding(0, dp(12), 0, 0);
            root.addView(warn);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter(Config.ACTION_DUMP_RESULT);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(dumpReceiver, f, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(dumpReceiver, f);
        }
        dumpReceiverOn = true;
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (dumpReceiverOn) {
            unregisterReceiver(dumpReceiver);
            dumpReceiverOn = false;
        }
    }

    private void toggle(LinearLayout parent, String text, final String key, boolean def) {
        Switch sw = new Switch(this);
        sw.setText(text);
        sw.setChecked(sp.getBoolean(key, def));
        sw.setPadding(0, dp(8), 0, dp(8));
        sw.setOnCheckedChangeListener((v, on) -> {
            sp.edit().putBoolean(key, on).apply();
            scheduleNotify();
        });
        parent.addView(sw);
    }

    private void label(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setPadding(0, dp(12), 0, 0);
        parent.addView(tv);
    }

    private void seek(LinearLayout parent, final String label, final String key, int def, final int min) {
        final TextView tv = new TextView(this);
        int v = sp.getInt(key, def);
        tv.setText(label + ": " + v);
        tv.setPadding(0, dp(12), 0, 0);
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(v);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                tv.setText(label + ": " + p);
                if (fromUser) {
                    sp.edit().putInt(key, Math.max(min, p)).apply();
                    scheduleNotify();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        parent.addView(tv);
        parent.addView(sb);
    }

    private void scheduleNotify() {
        handler.removeCallbacks(notifyRunnable);
        handler.postDelayed(notifyRunnable, 200);
    }

    private void restartSystemUi() {
        new Thread(() -> {
            String msg;
            try {
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "killall com.android.systemui"});
                int code = p.waitFor();
                msg = code == 0 ? "SystemUI yeniden başlatılıyor" : "Komut başarısız (kod " + code + ")";
            } catch (Exception e) {
                msg = "Root erişimi alınamadı: " + e.getMessage();
            }
            final String m = msg;
            runOnUiThread(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
        }).start();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
