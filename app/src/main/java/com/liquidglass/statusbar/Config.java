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
    public static final String K_TILES = "tiles";
    public static final String K_SLIDERS = "sliders";
    public static final String K_MEDIA = "media";
    public static final String K_GLOSS = "gloss";
    public static final String K_SPECULAR = "specular";
    public static final String K_RIM = "rim";
    public static final String K_CHROMA = "chroma";
    public static final String K_DEPTH = "depth";
    public static final String K_TILE_ALPHA = "tileAlpha";
    public static final String K_TINT_ALPHA = "tintAlpha";
    public static final String K_TINT_COLOR = "tintColor";
    public static final String K_BLUR = "blur";
    public static final String K_BLUR_RADIUS = "blurRadius";

    public boolean enabled = true;
    public boolean tiles = true;
    public boolean sliders = true;
    public boolean media = true;
    public int gloss = 55;
    public int specular = 60;
    public int rim = 70;
    public int chroma = 40;
    public int depth = 35;
    /** Tuş arka planının kendi saydamlığı, 100 = değişmez */
    public int tileAlpha = 85;
    public int tintAlpha = 0;
    public int tintColor = 0xFFFFFFFF;
    /** Her kartın arkasını ayrı ayrı bulandır (varsayılan kapalı) */
    public boolean blur = false;
    public int blurRadius = 30;

    public void load(SharedPreferences p) {
        enabled = p.getBoolean(K_ENABLED, true);
        tiles = p.getBoolean(K_TILES, true);
        sliders = p.getBoolean(K_SLIDERS, true);
        media = p.getBoolean(K_MEDIA, true);
        gloss = clamp(p.getInt(K_GLOSS, 55), 0, 100);
        specular = clamp(p.getInt(K_SPECULAR, 60), 0, 100);
        rim = clamp(p.getInt(K_RIM, 70), 0, 100);
        chroma = clamp(p.getInt(K_CHROMA, 40), 0, 100);
        depth = clamp(p.getInt(K_DEPTH, 35), 0, 100);
        tileAlpha = clamp(p.getInt(K_TILE_ALPHA, 85), 10, 100);
        tintAlpha = clamp(p.getInt(K_TINT_ALPHA, 0), 0, 100);
        tintColor = p.getInt(K_TINT_COLOR, 0xFFFFFFFF) | 0xFF000000;
        blur = p.getBoolean(K_BLUR, false);
        blurRadius = clamp(p.getInt(K_BLUR_RADIUS, 30), 0, 100);
    }

    public void copyFrom(Config o) {
        enabled = o.enabled;
        tiles = o.tiles;
        sliders = o.sliders;
        media = o.media;
        gloss = o.gloss;
        specular = o.specular;
        rim = o.rim;
        chroma = o.chroma;
        depth = o.depth;
        tileAlpha = o.tileAlpha;
        tintAlpha = o.tintAlpha;
        tintColor = o.tintColor;
        blur = o.blur;
        blurRadius = o.blurRadius;
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
