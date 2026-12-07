package com.liquidglass.statusbar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

/**
 * Sadece com.android.systemui içinde çalışır. Sistem dosyalarına ve pencere ayarlarına dokunmaz.
 * RedMagic OS (ZTE/Nubia) kontrol merkezinin kendi sınıflarına bağlanır (SystemUI_MFV.apk'dan doğrulandı):
 *  - com.zte.qs.tileimpl.QSTileViewBase        : tuşlar (arka plan: getColorBackgroundDrawable())
 *  - com.zte.controlcenter.view.CCToggleSliderView : parlaklık kaydırıcısı
 *  - com.zte.controlcenter.view.CCVolumeSliderView : ses kaydırıcısı
 *  - com.zte.controlcenter.view.ControlCenterMediaPlayerView : medya kartı
 */
public class MainHook implements IXposedHookLoadPackage {
    private static final String LOG = "[LiquidGlass] ";

    private static final String C_TILE = "com.zte.qs.tileimpl.QSTileViewBase";
    private static final String C_TILE_WIDE = "com.zte.qs.tileimpl.QSTileViewWide";
    private static final String C_TILE_CIRCLE = "com.zte.qs.tileimpl.QSTileViewCircle";
    private static final String C_BRIGHT = "com.zte.controlcenter.view.CCToggleSliderView";
    private static final String C_VOLUME = "com.zte.controlcenter.view.CCVolumeSliderView";
    private static final String C_MEDIA = "com.zte.controlcenter.view.ControlCenterMediaPlayerView";

    private final Config cfg = new Config();
    private XSharedPreferences prefs;
    private final StringBuilder startLog = new StringBuilder();

    private Class<?> tileCls, brightCls, volumeCls, mediaCls;

    private final WeakHashMap<View, GlassOverlay.Kind> tracked = new WeakHashMap<>();
    private final WeakHashMap<View, View> hostOf = new WeakHashMap<>();
    private final WeakHashMap<View, GlassOverlay> overlays = new WeakHashMap<>();
    private final WeakHashMap<View, Boolean> listened = new WeakHashMap<>();
    private boolean receiverRegistered;

    @Override
    public void handleLoadPackage(LoadPackageParam lpp) {
        if (!"com.android.systemui".equals(lpp.packageName)) return;
        try {
            prefs = new XSharedPreferences(Config.MODULE_PKG, Config.PREFS);
            prefs.makeWorldReadable();
            cfg.load(prefs);
            startLog.append("prefs okunabilir=").append(prefs.getFile().canRead())
                    .append(" enabled=").append(cfg.enabled).append('\n');

            ClassLoader cl = lpp.classLoader;
            tileCls = XposedHelpers.findClassIfExists(C_TILE, cl);
            brightCls = XposedHelpers.findClassIfExists(C_BRIGHT, cl);
            volumeCls = XposedHelpers.findClassIfExists(C_VOLUME, cl);
            mediaCls = XposedHelpers.findClassIfExists(C_MEDIA, cl);
            Class<?> wide = XposedHelpers.findClassIfExists(C_TILE_WIDE, cl);
            Class<?> circle = XposedHelpers.findClassIfExists(C_TILE_CIRCLE, cl);
            startLog.append("sinif tuş=").append(tileCls != null)
                    .append(" parlaklik=").append(brightCls != null)
                    .append(" ses=").append(volumeCls != null)
                    .append(" medya=").append(mediaCls != null).append('\n');

            XC_MethodHook after = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        final View v = (View) p.thisObject;
                        consider(v);
                        v.post(() -> consider(v));
                    } catch (Throwable ignored) {
                    }
                }
            };

            Class<?>[] tileClasses = {tileCls, wide, circle};
            for (Class<?> c : tileClasses) {
                if (c == null) continue;
                XposedBridge.hookAllConstructors(c, after);
                XposedBridge.hookAllMethods(c, "handleStateChanged", after);
                XposedBridge.hookAllMethods(c, "onSetSpec", after);
                XposedBridge.hookAllMethods(c, "updateResources", after);
            }
            Class<?>[] others = {brightCls, volumeCls, mediaCls};
            for (Class<?> c : others) {
                if (c == null) continue;
                XposedBridge.hookAllConstructors(c, after);
                XposedBridge.hookAllMethods(c, "onFinishInflate", after);
                XposedBridge.hookAllMethods(c, "onAttachedToWindow", after);
            }

            // güvenlik ağı: herhangi bir görünüm pencereye eklenince sınıfını kontrol et
            XposedHelpers.findAndHookMethod(View.class, "onAttachedToWindow", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        consider((View) p.thisObject);
                    } catch (Throwable ignored) {
                    }
                }
            });
            startLog.append("hook kuruldu\n");
            XposedBridge.log(LOG + "hazir\n" + startLog);
        } catch (Throwable t) {
            startLog.append("BASLATMA HATASI: ").append(t).append('\n');
            XposedBridge.log(LOG + "baslatma hatasi: " + t);
        }
    }

    // ---------- sınıflandırma ----------

    private GlassOverlay.Kind kindOf(View v) {
        if (tileCls != null && tileCls.isInstance(v)) return GlassOverlay.Kind.TILE;
        if (brightCls != null && brightCls.isInstance(v)) return GlassOverlay.Kind.SLIDER;
        if (volumeCls != null && volumeCls.isInstance(v)) return GlassOverlay.Kind.SLIDER;
        if (mediaCls != null && mediaCls.isInstance(v)) return GlassOverlay.Kind.MEDIA;
        return null;
    }

    private boolean kindEnabled(GlassOverlay.Kind k) {
        switch (k) {
            case TILE:
                return cfg.tiles;
            case SLIDER:
                return cfg.sliders;
            default:
                return cfg.media;
        }
    }

    private static GradientDrawable tileShape(View v) {
        try {
            Object o = XposedHelpers.callMethod(v, "getColorBackgroundDrawable");
            return o instanceof GradientDrawable ? (GradientDrawable) o : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Tuşun arka plan drawable'ını gerçekten taşıyan görünümü bulur (yuvarlak tuşta iç FrameLayout). */
    private static View findBackgroundHost(View root, Drawable target) {
        ArrayDeque<View> q = new ArrayDeque<>();
        q.add(root);
        int guard = 0;
        while (!q.isEmpty() && guard++ < 60) {
            View v = q.poll();
            if (GlassOverlay.containsDrawable(v.getBackground(), target, 0)) return v;
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) q.add(g.getChildAt(i));
            }
        }
        return null;
    }

    // ---------- cam katmanı ----------

    private void consider(View v) {
        GlassOverlay.Kind k = kindOf(v);
        if (k == null) return;
        tracked.put(v, k);
        registerReceiver(v.getContext());

        boolean want = cfg.enabled && kindEnabled(k);
        View host = v;
        GradientDrawable shape = null;
        if (k == GlassOverlay.Kind.TILE) {
            shape = tileShape(v);
            if (shape != null) {
                shape.setAlpha(want ? Math.round(255f * cfg.tileAlpha / 100f) : 255);
                host = findBackgroundHost(v, shape);
            } else {
                host = null;
            }
            if (host == null && v.getClass().getName().endsWith("QSTileViewWide")) host = v;
        }
        if (host == null) return;
        hostOf.put(v, host);

        GlassOverlay ex = overlays.get(host);
        if (!want) {
            if (ex != null) {
                host.getOverlay().remove(ex);
                overlays.remove(host);
            }
            return;
        }
        if (ex == null) {
            GlassOverlay o = new GlassOverlay(host, k, shape, cfg);
            o.setBounds(0, 0, host.getWidth(), host.getHeight());
            host.getOverlay().add(o);
            overlays.put(host, o);
            if (listened.put(host, Boolean.TRUE) == null) {
                host.addOnLayoutChangeListener((vv, l, t, r, b, ol, ot, or, ob) -> {
                    GlassOverlay x = overlays.get(vv);
                    if (x != null) x.setBounds(0, 0, r - l, b - t);
                });
            }
        } else {
            ex.setShape(shape);
        }
    }

    private void refresh() {
        prefs.reload();
        cfg.load(prefs);
        for (GlassOverlay o : new ArrayList<>(overlays.values())) o.applyConfig(cfg);
        for (View v : new ArrayList<>(tracked.keySet())) consider(v);
        for (View v : new ArrayList<>(overlays.keySet())) v.invalidate();
    }

    // ---------- yayın alıcısı (ayar uygulamasından) ----------

    private void registerReceiver(Context ctx) {
        if (receiverRegistered || ctx == null) return;
        receiverRegistered = true;
        try {
            BroadcastReceiver r = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    try {
                        if (Config.ACTION_DUMP.equals(i.getAction())) {
                            sendDump(c);
                        } else {
                            refresh();
                        }
                    } catch (Throwable t) {
                        XposedBridge.log(LOG + "alici hatasi: " + t);
                    }
                }
            };
            IntentFilter f = new IntentFilter();
            f.addAction(Config.ACTION_REFRESH);
            f.addAction(Config.ACTION_DUMP);
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(r, f, Context.RECEIVER_EXPORTED);
            } else {
                ctx.registerReceiver(r, f);
            }
        } catch (Throwable t) {
            receiverRegistered = false;
            XposedBridge.log(LOG + "alici kaydi: " + t);
        }
    }

    // ---------- tanılama dökümü ----------

    private void sendDump(Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append("LiquidGlass dokumu | SDK ").append(Build.VERSION.SDK_INT).append(' ')
                .append(Build.MODEL).append(" | ").append(Build.DISPLAY).append('\n');
        sb.append(startLog);
        sb.append("ayar: enabled=").append(cfg.enabled).append(" tiles=").append(cfg.tiles)
                .append(" sliders=").append(cfg.sliders).append(" media=").append(cfg.media)
                .append(" tileAlpha=").append(cfg.tileAlpha).append(" blur=").append(cfg.blur)
                .append('/').append(cfg.blurRadius).append('\n');
        sb.append("izlenen gorunum=").append(tracked.size()).append(" cam katmani=").append(overlays.size())
                .append('\n');

        List<View> views = new ArrayList<>(tracked.keySet());
        int tiles = 0;
        for (View v : views) {
            GlassOverlay.Kind k = tracked.get(v);
            if (k == null) continue;
            if (k == GlassOverlay.Kind.TILE && tiles++ >= 6) continue; // dökümü kısa tut
            float d = v.getResources().getDisplayMetrics().density;
            View host = hostOf.get(v);
            GlassOverlay o = host == null ? null : overlays.get(host);
            sb.append("- ").append(k).append(' ').append(v.getClass().getSimpleName())
                    .append(' ').append(Math.round(v.getWidth() / d)).append('x')
                    .append(Math.round(v.getHeight() / d))
                    .append(" vis=").append(v.getVisibility())
                    .append(" attached=").append(v.isAttachedToWindow())
                    .append(" bg=").append(GlassOverlay.describe(v.getBackground(), d, 0));
            if (host == null) {
                sb.append(" HOST-YOK");
            } else {
                sb.append(" host=").append(host == v ? "kendisi" : host.getClass().getSimpleName())
                        .append(" hostbg=").append(GlassOverlay.describe(host.getBackground(), d, 0));
            }
            sb.append(o == null ? " KATMAN-YOK" : " " + o.debugInfo()).append('\n');
        }
        c.sendBroadcast(new Intent(Config.ACTION_DUMP_RESULT).setPackage(Config.MODULE_PKG)
                .putExtra("text", sb.toString()));
    }
}
