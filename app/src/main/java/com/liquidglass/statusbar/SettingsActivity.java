package com.liquidglass.statusbar;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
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
        title.setText("Liquid Glass Durum Çubuğu");
        title.setTextSize(22);
        title.setGravity(Gravity.START);
        root.addView(title);

        TextView info = new TextView(this);
        info.setText("LSPosed > Modüller > bu modülü etkinleştir > kapsam: Sistem Arayüzü "
                + "(com.android.systemui). Sonra aşağıdaki düğmeyle SystemUI'yı yeniden başlat. "
                + "Ayarlar anında uygulanır.");
        info.setPadding(0, dp(8), 0, dp(16));
        root.addView(info);

        Switch enabled = new Switch(this);
        enabled.setText("Cam efektini etkinleştir");
        enabled.setChecked(sp.getBoolean(Config.K_ENABLED, true));
        enabled.setOnCheckedChangeListener((v, on) -> {
            sp.edit().putBoolean(Config.K_ENABLED, on).apply();
            scheduleNotify();
        });
        root.addView(enabled);

        seek(root, "Bulanıklık", Config.K_BLUR, 200, 60, " px");
        seek(root, "Cam rengi yoğunluğu", Config.K_TINT_ALPHA, 100, 18, " %");
        seek(root, "Üst ışık yansıması", Config.K_HIGHLIGHT, 100, 60, " %");
        seek(root, "Kenar ışık çizgisi", Config.K_EDGE, 100, 50, " %");

        Switch sheen = new Switch(this);
        sheen.setText("Kayan parlama animasyonu");
        sheen.setChecked(sp.getBoolean(Config.K_SHEEN, false));
        sheen.setPadding(0, dp(12), 0, dp(12));
        sheen.setOnCheckedChangeListener((v, on) -> {
            sp.edit().putBoolean(Config.K_SHEEN, on).apply();
            scheduleNotify();
        });
        root.addView(sheen);

        TextView colorLabel = new TextView(this);
        colorLabel.setText("Cam rengi (hex)");
        root.addView(colorLabel);

        hexEdit = new EditText(this);
        hexEdit.setSingleLine();
        hexEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hexEdit.setText(String.format("#%06X", sp.getInt(Config.K_TINT_COLOR, 0xFFFFFFFF) & 0xFFFFFF));
        root.addView(hexEdit);

        Button apply = new Button(this);
        apply.setText("Rengi uygula");
        apply.setOnClickListener(v -> {
            try {
                setColor(Color.parseColor(hexEdit.getText().toString().trim()));
            } catch (IllegalArgumentException e) {
                Toast.makeText(this, "Geçersiz renk. Örnek: #FFFFFF", Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(apply);

        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        addPreset(presets, "Beyaz", 0xFFFFFFFF);
        addPreset(presets, "Siyah", 0xFF000000);
        addPreset(presets, "Mavi", 0xFF4FA3FF);
        addPreset(presets, "Mor", 0xFFB074FF);
        addPreset(presets, "Pembe", 0xFFFF7AB8);
        root.addView(presets);

        Button restart = new Button(this);
        restart.setText("SystemUI'yı yeniden başlat (root izni ister)");
        restart.setOnClickListener(v -> restartSystemUi());
        root.addView(restart);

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

    private void seek(LinearLayout parent, String label, final String key, int max, int def,
                      final String unit) {
        final TextView tv = new TextView(this);
        int v = sp.getInt(key, def);
        tv.setText(label + ": " + v + unit);
        tv.setPadding(0, dp(12), 0, 0);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(v);
        final String lbl = label;
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                tv.setText(lbl + ": " + p + unit);
                if (fromUser) {
                    sp.edit().putInt(key, p).apply();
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

    private void addPreset(LinearLayout row, String name, final int color) {
        Button bt = new Button(this);
        bt.setText(name);
        bt.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bt.setLayoutParams(lp);
        bt.setOnClickListener(v -> setColor(color));
        row.addView(bt);
    }

    private void setColor(int color) {
        int c = color | 0xFF000000;
        sp.edit().putInt(Config.K_TINT_COLOR, c).apply();
        hexEdit.setText(String.format("#%06X", c & 0xFFFFFF));
        scheduleNotify();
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
