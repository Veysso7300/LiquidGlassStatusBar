package com.liquidglass.statusbar;

import android.content.SharedPreferences;

/** Ayarlar: hem ayar uygulaması hem de SystemUI içindeki hook aynı sınıfı kullanır. */
public final class Config {
    public static final String MODULE_PKG = "com.liquidglass.statusbar";
    public static final String PREFS = "settings";
    public static final String ACTION_REFRESH = "com.liquidglass.statusbar.REFRESH";
    public static final String ACTION_DUMP = "com.liquidglass.statusbar.DUMP";
    public static final String ACTION_DUMP_RESULT = "com.liquidglass.statusbar.DUMP_RESULT";

    public static final String K_ENABLED = "enabled";
    public static final String K_GLOSS = "gloss";
    public static final String K_SPECULAR = "specular";
    public static final String K_RIM = "rim";
    public static final String K_DEPTH = "depth";
    public static final String K_TINT_ALPHA = "tintAlpha";
    public static final String K_TINT_COLOR = "tintColor";
    public static final String K_FILTER = "windowFilter";

    public static final String DEFAULT_FILTER = "shade,controlcenter,quicksettings";

    public boolean enabled = true;
    /** Üstten gelen ışık yansıması 0-100 */
    public int gloss = 55;
    /** Sol üst köşedeki parlak nokta 0-100 */
    public int specular = 60;
    /** Kenar ışık çizgisi 0-100 */
    public int rim = 70;
    /** Alt kısımda hafif koyulaşma (derinlik) 0-100 */
    public int depth = 35;
    /** Cam rengi opaklığı 0-100 */
    public int tintAlpha = 0;
    public int tintColor = 0xFFFFFFFF;
    /** Hangi pencerelere uygulanacağı: pencere başlığında geçen küçük harfli parçalar, virgülle. "*" = hepsi. */
    public String windowFilter = DEFAULT_FILTER;

    public void load(SharedPreferences p) {
        enabled = p.getBoolean(K_ENABLED, true);
        gloss = clamp(p.getInt(K_GLOSS, 55), 0, 100);
        specular = clamp(p.getInt(K_SPECULAR, 60), 0, 100);
        rim = clamp(p.getInt(K_RIM, 70), 0, 100);
        depth = clamp(p.getInt(K_DEPTH, 35), 0, 100);
        tintAlpha = clamp(p.getInt(K_TINT_ALPHA, 0), 0, 100);
        tintColor = p.getInt(K_TINT_COLOR, 0xFFFFFFFF) | 0xFF000000;
        String f = p.getString(K_FILTER, DEFAULT_FILTER);
        windowFilter = (f == null || f.trim().isEmpty()) ? DEFAULT_FILTER : f.trim();
    }

    public void copyFrom(Config o) {
        enabled = o.enabled;
        gloss = o.gloss;
        specular = o.specular;
        rim = o.rim;
        depth = o.depth;
        tintAlpha = o.tintAlpha;
        tintColor = o.tintColor;
        windowFilter = o.windowFilter;
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
