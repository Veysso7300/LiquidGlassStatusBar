package com.liquidglass.statusbar;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Durum çubuğu penceresinin içine, diğer çocukların ARKASINA eklenen cam katmanı.
 * Gerçek arka plan bulanıklığı pencere seviyesinde (blurBehind) yapılır; bu görünüm
 * üstüne renk tonu, ışık yansıması, kenar çizgisi ve isteğe bağlı parlama çizer.
 * Dokunmaları yakalamaz.
 */
public class GlassView extends View {
    public static final String TAG_NAME = "lg_glass";

    private final Config cfg = new Config();
    private final Paint tintP = new Paint();
    private final Paint hiP = new Paint();
    private final Paint edgeP = new Paint();
    private final Paint sheenP = new Paint();
    private final Matrix m = new Matrix();
    private final float density;
    private final int barH;

    private LinearGradient sheenShader;
    private float sheenW;
    private float phase;
    private ValueAnimator anim;

    public GlassView(Context ctx) {
        super(ctx);
        density = ctx.getResources().getDisplayMetrics().density;
        int id = ctx.getResources().getIdentifier("status_bar_height", "dimen", "android");
        int h = id > 0 ? ctx.getResources().getDimensionPixelSize(id) : 0;
        barH = h > 0 ? h : (int) (28 * density);
        setTag(TAG_NAME);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void applyConfig(Config c) {
        cfg.copyFrom(c);
        rebuild();
        updateAnimator();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        rebuild();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateAnimator();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopAnimator();
    }

    private void rebuild() {
        try {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            int rgb = cfg.tintColor & 0x00FFFFFF;

            int aTop = Math.round(255f * cfg.tintAlpha / 100f);
            int aBot = Math.round(aTop * 0.55f);
            tintP.setShader(new LinearGradient(0, 0, 0, h,
                    (aTop << 24) | rgb, (aBot << 24) | rgb, Shader.TileMode.CLAMP));

            int hiA = Math.round(255f * 0.55f * cfg.highlight / 100f);
            hiP.setShader(new LinearGradient(0, 0, 0, h * 0.65f,
                    (hiA << 24) | 0x00FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));

            int edgeA = Math.round(255f * 0.65f * cfg.edge / 100f);
            int edgeCol = (edgeA << 24) | 0x00FFFFFF;
            edgeP.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{0x00FFFFFF, edgeCol, edgeCol, 0x00FFFFFF},
                    new float[]{0f, 0.18f, 0.82f, 1f}, Shader.TileMode.CLAMP));

            sheenW = w * 0.45f;
            int shA = Math.round(255f * 0.30f * cfg.highlight / 100f);
            sheenShader = new LinearGradient(0, 0, sheenW, 0,
                    new int[]{0x00FFFFFF, (shA << 24) | 0x00FFFFFF, 0x00FFFFFF},
                    null, Shader.TileMode.CLAMP);
            sheenP.setShader(sheenShader);
        } catch (Throwable ignored) {
            // SystemUI'yi asla düşürme
        }
    }

    private void updateAnimator() {
        if (cfg.enabled && cfg.sheen && isAttachedToWindow()) {
            if (anim == null) {
                anim = ValueAnimator.ofFloat(0f, 1f);
                anim.setDuration(7000);
                anim.setRepeatCount(ValueAnimator.INFINITE);
                anim.setInterpolator(new LinearInterpolator());
                anim.addUpdateListener(a -> {
                    phase = (float) a.getAnimatedValue();
                    invalidate();
                });
                anim.start();
            }
        } else {
            stopAnimator();
        }
    }

    private void stopAnimator() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        try {
            if (!cfg.enabled) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            // Bildirim paneli açıkken pencere büyür; o zaman cam çizme.
            if (h > barH * 2) return;

            c.drawRect(0, 0, w, h, tintP);
            c.drawRect(0, 0, w, h, hiP);

            if (cfg.sheen && sheenShader != null) {
                m.setTranslate(-sheenW + (w + sheenW) * phase, 0);
                sheenShader.setLocalMatrix(m);
                c.drawRect(0, 0, w, h, sheenP);
            }

            float line = Math.max(1f, density);
            c.drawRect(0, h - line, w, h, edgeP);
            // üst kenarda çok hafif ikinci ışık çizgisi
            edgeP.setAlpha(90);
            c.drawRect(0, 0, w, Math.max(1f, density * 0.6f), edgeP);
            edgeP.setAlpha(255);
        } catch (Throwable ignored) {
            // SystemUI'yi asla düşürme
        }
    }
}
