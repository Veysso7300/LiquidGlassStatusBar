package com.liquidglass.statusbar;

import android.content.SharedPreferences;

/** Ayarlar: hem ayar uygulaması hem de SystemUI içindeki hook aynı sınıfı kullanır. */
public final class Config {
    public static final String MODULE_PKG = "com.liquidglass.statusbar";
    public static final String PREFS = "settings";
    public static final String ACTION_REFRESH = "com.liquidglass.statusbar.REFRESH";

    public static final String K_ENABLED = "enabled";
    public static final String K_BLUR = "blur";
    public static final String K_TINT_ALPHA = "tintAlpha";
    public static final String K_TINT_COLOR = "tintColor";
    public static final String K_HIGHLIGHT = "highlight";
    public static final String K_EDGE = "edge";
    public static final String K_SHEEN = "sheen";

    public boolean enabled = true;
    /** Arka plan bulanıklığı yarıçapı (px), 0-200 */
    public int blur = 60;
    /** Cam rengi opaklığı, 0-100 */
    public int tintAlpha = 18;
    public int tintColor = 0xFFFFFFFF;
    /** Üstten ışık yansıması, 0-100 */
    public int highlight = 60;
    /** Kenar ışık çizgisi, 0-100 */
    public int edge = 50;
    /** Yavaşça kayan parlama animasyonu */
    public boolean sheen = false;

    public void load(SharedPreferences p) {
        enabled = p.getBoolean(K_ENABLED, true);
        blur = clamp(p.getInt(K_BLUR, 60), 0, 200);
        tintAlpha = clamp(p.getInt(K_TINT_ALPHA, 18), 0, 100);
        tintColor = p.getInt(K_TINT_COLOR, 0xFFFFFFFF) | 0xFF000000;
        highlight = clamp(p.getInt(K_HIGHLIGHT, 60), 0, 100);
        edge = clamp(p.getInt(K_EDGE, 50), 0, 100);
        sheen = p.getBoolean(K_SHEEN, false);
    }

    public void copyFrom(Config o) {
        enabled = o.enabled;
        blur = o.blur;
        tintAlpha = o.tintAlpha;
        tintColor = o.tintColor;
        highlight = o.highlight;
        edge = o.edge;
        sheen = o.sheen;
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
