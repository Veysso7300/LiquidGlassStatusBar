package com.liquidglass.statusbar;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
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

import java.lang.ref.WeakReference;

import de.robv.android.xposed.XposedHelpers;

/**
 * Bir görünümün ViewOverlay'ine eklenen cam katmanı. Görünümün kendi arka planına DOKUNMAZ,
 * sadece üstüne ışık yansıması, parlak nokta, kenar çizgisi ve hafif derinlik çizer.
 * Köşe yuvarlaklığı görünümün mevcut GradientDrawable arka planından okunur.
 */
public class GlassOverlay extends Drawable {
    private final Config cfg = new Config();
    private final WeakReference<View> hostRef;
    private final float d;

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
    private Drawable lastBg;
    private float cachedRadius = -1f;
    private boolean cachedOval;

    public GlassOverlay(View host, Config c) {
        hostRef = new WeakReference<>(host);
        d = host.getResources().getDisplayMetrics().density;
        rimP.setStyle(Paint.Style.STROKE);
        rim2P.setStyle(Paint.Style.STROKE);
        cfg.copyFrom(c);
    }

    public void applyConfig(Config c) {
        cfg.copyFrom(c);
        dirty = true;
        invalidateSelf();
    }

    // ---------- arka plandan şekil bulma ----------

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

    private static boolean isOval(GradientDrawable g) {
        try {
            Object s = XposedHelpers.callMethod(g, "getShape");
            if (s instanceof Integer) return ((Integer) s) == GradientDrawable.OVAL;
        } catch (Throwable ignored) {
        }
        try {
            Object st = XposedHelpers.getObjectField(g, "mGradientState");
            return XposedHelpers.getIntField(st, "mShape") == GradientDrawable.OVAL;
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

    // ---------- çizim ----------

    private void resolveShape(View host) {
        Drawable bg = host.getBackground();
        if (bg == lastBg && cachedRadius >= 0) return;
        lastBg = bg;
        GradientDrawable g = findGradient(bg, 0);
        if (g == null) {
            cachedRadius = -1f;
            cachedOval = false;
            return;
        }
        cachedOval = isOval(g);
        cachedRadius = cornerOf(g);
    }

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
        rim2P.setStrokeWidth(Math.max(1f, 0.9f * d));
        rim2P.setShader(new LinearGradient(0, 0, w, h,
                new int[]{((rA / 4) << 24) | white, 0x00FFFFFF, 0x00FFFFFF, ((rA / 5) << 24) | white},
                new float[]{0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP));

        builtW = w;
        builtH = h;
        dirty = false;
    }

    @Override
    public void draw(Canvas c) {
        try {
            if (!cfg.enabled) return;
            View host = hostRef.get();
            if (host == null) return;
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w < 28 * d || h < 28 * d) return;
            if (h > host.getResources().getDisplayMetrics().heightPixels * 0.5f) return;

            resolveShape(host);
            if (cachedRadius < 0) return;
            boolean square = Math.abs(w - h) < 3 && cachedRadius <= 0f;
            float r = (cachedOval || square) ? Math.min(w, h) / 2f : cachedRadius;
            if (!cachedOval && !square && r < 8 * d) return; // keskin köşeli şeyleri camlaştırma
            r = Math.min(r, Math.min(w, h) / 2f);

            if (dirty || builtW != w || builtH != h) build(w, h);

            int sv = c.save();
            c.translate(b.left, b.top);
            rf.set(0, 0, w, h);
            if (cfg.tintAlpha > 0) c.drawRoundRect(rf, r, r, tintP);
            if (cfg.depth > 0) c.drawRoundRect(rf, r, r, depthP);
            if (cfg.gloss > 0) c.drawRoundRect(rf, r, r, glossP);
            if (cfg.specular > 0) c.drawRoundRect(rf, r, r, specP);
            if (cfg.rim > 0) {
                float sw = rimP.getStrokeWidth();
                rf.set(sw / 2f, sw / 2f, w - sw / 2f, h - sw / 2f);
                float rr = Math.max(0f, r - sw / 2f);
                c.drawRoundRect(rf, rr, rr, rimP);
                float inset = sw * 1.8f;
                rf.set(inset, inset, w - inset, h - inset);
                float r2 = Math.max(0f, r - inset);
                c.drawRoundRect(rf, r2, r2, rim2P);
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
