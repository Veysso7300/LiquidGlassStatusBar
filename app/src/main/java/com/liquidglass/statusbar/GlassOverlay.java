package com.liquidglass.statusbar;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableContainer;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewOutlineProvider;

import java.lang.ref.WeakReference;

import de.robv.android.xposed.XposedHelpers;

/**
 * Bir görünümün ViewOverlay'ine eklenen cam katmanı. Görünümün kendi arka planını DEĞİŞTİRMEZ;
 * üstüne ışık yansıması, parlak nokta, renkli kenar ışığı ve derinlik çizer. İsteğe bağlı olarak
 * sadece bu kartın arkasını bulandırır (BackgroundBlurDrawable).
 */
public class GlassOverlay extends Drawable {
    public enum Kind {TILE, SLIDER, MEDIA}

    private final Config cfg = new Config();
    private final WeakReference<View> hostRef;
    private final Kind kind;
    private final float d;
    private GradientDrawable shape;

    private final Paint tintP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glossP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint depthP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim2P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();

    private boolean dirty = true;
    private int builtW = -1;
    private int builtH = -1;

    private Object blurDrawable;
    private Object blurRoot;
    private String blurState = "kapali";

    public String radiusSource = "-";
    public float lastRadius = -1f;

    public GlassOverlay(View host, Kind kind, GradientDrawable shape, Config c) {
        this.hostRef = new WeakReference<>(host);
        this.kind = kind;
        this.shape = shape;
        this.d = host.getResources().getDisplayMetrics().density;
        rimP.setStyle(Paint.Style.STROKE);
        rim2P.setStyle(Paint.Style.STROKE);
        cfg.copyFrom(c);
    }

    public void setShape(GradientDrawable s) {
        if (s != null) shape = s;
    }

    public void applyConfig(Config c) {
        cfg.copyFrom(c);
        dirty = true;
        invalidateSelf();
    }

    public Kind getKind() {
        return kind;
    }

    public String debugInfo() {
        return "radius=" + Math.round(lastRadius / d) + "dp(" + radiusSource + ") blur=" + blurState;
    }

    // ---------- şekil bulma ----------

    public static GradientDrawable findGradient(Drawable dr, int depth) {
        if (dr == null || depth > 5) return null;
        if (dr instanceof GradientDrawable) return (GradientDrawable) dr;
        if (dr instanceof LayerDrawable) {
            LayerDrawable ld = (LayerDrawable) dr;
            for (int i = 0; i < ld.getNumberOfLayers(); i++) {
                GradientDrawable g = findGradient(ld.getDrawable(i), depth + 1);
                if (g != null) return g;
            }
            return null;
        }
        if (dr instanceof DrawableContainer) return findGradient(dr.getCurrent(), depth + 1);
        if (dr instanceof DrawableWrapper) return findGradient(((DrawableWrapper) dr).getDrawable(), depth + 1);
        return null;
    }

    public static boolean containsDrawable(Drawable dr, Drawable target, int depth) {
        if (dr == null || depth > 5) return false;
        if (dr == target) return true;
        if (dr instanceof LayerDrawable) {
            LayerDrawable ld = (LayerDrawable) dr;
            for (int i = 0; i < ld.getNumberOfLayers(); i++) {
                if (containsDrawable(ld.getDrawable(i), target, depth + 1)) return true;
            }
            return false;
        }
        if (dr instanceof DrawableContainer) return containsDrawable(dr.getCurrent(), target, depth + 1);
        if (dr instanceof DrawableWrapper) {
            return containsDrawable(((DrawableWrapper) dr).getDrawable(), target, depth + 1);
        }
        return false;
    }

    private static boolean isOval(GradientDrawable g) {
        try {
            Object st = XposedHelpers.getObjectField(g, "mGradientState");
            return XposedHelpers.getIntField(st, "mShape") == GradientDrawable.OVAL;
        } catch (Throwable ignored) {
        }
        try {
            Object s = XposedHelpers.callMethod(g, "getShape");
            if (s instanceof Integer) return ((Integer) s) == GradientDrawable.OVAL;
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static float cornerOf(GradientDrawable g) {
        try {
            float r = g.getCornerRadius();
            if (r > 0) return r;
            float[] radii = g.getCornerRadii();
            if (radii != null) {
                float m = 0;
                for (float v : radii) m = Math.max(m, v);
                return m;
            }
        } catch (Throwable ignored) {
        }
        return 0f;
    }

    private static float outlineRadius(View v) {
        try {
            ViewOutlineProvider p = v.getOutlineProvider();
            if (p == null) return -1f;
            Outline o = new Outline();
            p.getOutline(v, o);
            Object r = XposedHelpers.callMethod(o, "getRadius");
            if (r instanceof Float && ((Float) r) > 0) return (Float) r;
        } catch (Throwable ignored) {
        }
        return -1f;
    }

    /** Dökümde okunabilir arka plan açıklaması. */
    public static String describe(Drawable dr, float density, int depth) {
        if (dr == null) return "null";
        String n = dr.getClass().getSimpleName();
        if (depth > 4) return n;
        if (dr instanceof GradientDrawable) {
            GradientDrawable g = (GradientDrawable) dr;
            return n + "(r=" + Math.round(cornerOf(g) / density) + "dp" + (isOval(g) ? ",oval" : "") + ")";
        }
        if (dr instanceof LayerDrawable) {
            LayerDrawable ld = (LayerDrawable) dr;
            StringBuilder sb = new StringBuilder(n).append('[');
            for (int i = 0; i < ld.getNumberOfLayers() && i < 4; i++) {
                if (i > 0) sb.append(',');
                sb.append(describe(ld.getDrawable(i), density, depth + 1));
            }
            return sb.append(']').toString();
        }
        if (dr instanceof DrawableContainer) return n + ">" + describe(dr.getCurrent(), density, depth + 1);
        if (dr instanceof DrawableWrapper) {
            return n + ">" + describe(((DrawableWrapper) dr).getDrawable(), density, depth + 1);
        }
        return n;
    }

    private float resolveRadius(View host, int w, int h) {
        float half = Math.min(w, h) / 2f;
        if (shape != null) {
            if (isOval(shape)) {
                radiusSource = "shape-oval";
                return half;
            }
            float r = cornerOf(shape);
            if (r > 0) {
                radiusSource = "shape";
                return Math.min(r, half);
            }
        }
        float o = outlineRadius(host);
        if (o > 0) {
            radiusSource = "outline";
            return Math.min(o, half);
        }
        GradientDrawable g = findGradient(host.getBackground(), 0);
        if (g != null) {
            if (isOval(g)) {
                radiusSource = "bg-oval";
                return half;
            }
            float r = cornerOf(g);
            if (r > 0) {
                radiusSource = "bg";
                return Math.min(r, half);
            }
        }
        if (kind == Kind.SLIDER) {
            radiusSource = "hap(varsayim)";
            return half;
        }
        if (kind == Kind.MEDIA) {
            radiusSource = "26dp(varsayim)";
            return Math.min(26 * d, half);
        }
        radiusSource = "yok";
        return -1f;
    }

    // ---------- çizim ----------

    private void build(int w, int h) {
        int white = 0x00FFFFFF;

        int tA = Math.round(255f * 0.5f * cfg.tintAlpha / 100f);
        tintP.setColor((tA << 24) | (cfg.tintColor & 0x00FFFFFF));

        int gA = Math.round(255f * 0.35f * cfg.gloss / 100f);
        glossP.setShader(new LinearGradient(0, 0, 0, h * 0.55f,
                (gA << 24) | white, white, Shader.TileMode.CLAMP));

        int sA = Math.round(255f * 0.45f * cfg.specular / 100f);
        specP.setShader(new RadialGradient(w * 0.2f, h * 0.15f, Math.max(w, h) * 0.6f,
                (sA << 24) | white, white, Shader.TileMode.CLAMP));

        int dA = Math.round(255f * 0.35f * cfg.depth / 100f);
        depthP.setShader(new LinearGradient(0, h * 0.45f, 0, h,
                0x00000000, (dA << 24), Shader.TileMode.CLAMP));

        int rA = Math.round(255f * 0.85f * cfg.rim / 100f);
        rimP.setStrokeWidth(Math.max(1f, 1.2f * d));
        rimP.setShader(new LinearGradient(0, 0, w, h,
                new int[]{(rA << 24) | white, ((rA / 6) << 24) | white,
                        ((rA / 8) << 24) | white, ((rA * 3 / 5) << 24) | white},
                new float[]{0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP));

        // renkli kenar ışığı (kırılma hissi): sol üst camgöbeği, sağ alt pembe
        int cA = Math.round(255f * 0.7f * cfg.chroma / 100f);
        rim2P.setStrokeWidth(Math.max(1f, 1.6f * d));
        rim2P.setShader(new LinearGradient(0, 0, w, h,
                new int[]{(cA << 24) | 0x0080D8FF, 0x0080D8FF, 0x00FF9AE0, (cA << 24) | 0x00FF9AE0},
                new float[]{0f, 0.4f, 0.6f, 1f}, Shader.TileMode.CLAMP));

        builtW = w;
        builtH = h;
        dirty = false;
    }

    private void drawBlur(Canvas c, View host, int w, int h, float r) {
        if (!cfg.blur || cfg.blurRadius <= 0) {
            blurState = "kapali";
            return;
        }
        try {
            Object root = XposedHelpers.callMethod(host, "getViewRootImpl");
            if (root == null) {
                blurState = "root-yok";
                return;
            }
            if (blurDrawable == null || blurRoot != root) {
                blurDrawable = XposedHelpers.callMethod(root, "createBackgroundBlurDrawable");
                blurRoot = root;
            }
            if (blurDrawable == null) {
                blurState = "olusmadi";
                return;
            }
            XposedHelpers.callMethod(blurDrawable, "setBlurRadius", cfg.blurRadius);
            XposedHelpers.callMethod(blurDrawable, "setCornerRadius", r);
            Drawable bd = (Drawable) blurDrawable;
            bd.setBounds(0, 0, w, h);
            bd.draw(c);
            blurState = "acik";
        } catch (Throwable t) {
            blurState = "hata:" + t.getClass().getSimpleName();
            blurDrawable = null;
        }
    }

    @Override
    public void draw(Canvas c) {
        try {
            View host = hostRef.get();
            if (host == null) return;
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w < 20 * d || h < 20 * d) return;
            if (h > host.getResources().getDisplayMetrics().heightPixels * 0.8f) return;

            float r = resolveRadius(host, w, h);
            lastRadius = r;
            if (r < 0) return;

            if (dirty || builtW != w || builtH != h) build(w, h);

            int sv = c.save();
            c.translate(b.left, b.top);
            drawBlur(c, host, w, h, r);
            rf.set(0, 0, w, h);
            if (cfg.tintAlpha > 0) c.drawRoundRect(rf, r, r, tintP);
            if (cfg.depth > 0) c.drawRoundRect(rf, r, r, depthP);
            if (cfg.gloss > 0) c.drawRoundRect(rf, r, r, glossP);
            if (cfg.specular > 0) c.drawRoundRect(rf, r, r, specP);
            if (cfg.chroma > 0) {
                float sw = rim2P.getStrokeWidth();
                float inset = Math.max(1f, 1.2f * d) + sw / 2f;
                rf.set(inset, inset, w - inset, h - inset);
                float rr = Math.max(0f, r - inset);
                c.drawRoundRect(rf, rr, rr, rim2P);
            }
            if (cfg.rim > 0) {
                float sw = rimP.getStrokeWidth();
                rf.set(sw / 2f, sw / 2f, w - sw / 2f, h - sw / 2f);
                float rr = Math.max(0f, r - sw / 2f);
                c.drawRoundRect(rf, rr, rr, rimP);
            }
            c.restoreToCount(sv);
        } catch (Throwable ignored) {
            // SystemUI'yi asla düşürme
        }
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
