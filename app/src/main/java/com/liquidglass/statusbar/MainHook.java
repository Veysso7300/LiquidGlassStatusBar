package com.liquidglass.statusbar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

/**
 * Sadece com.android.systemui içinde çalışır. Hiçbir sistem dosyasına yazmaz, pencere ayarlarına
 * (blur vb.) dokunmaz. Seçilen pencerelerdeki (varsayılan: bildirim/hızlı ayar paneli) yuvarlak
 * köşeli arka planı olan görünümlerin ViewOverlay'ine cam katmanı ekler.
 */
public class MainHook implements IXposedHookLoadPackage {
    private static final String LOG = "[LiquidGlass] ";

    private static final class WindowRec {
        final String title;
        final WeakReference<View> view;

        WindowRec(String t, View v) {
            title = t;
            view = new WeakReference<>(v);
        }
    }

    private final Config cfg = new Config();
    private XSharedPreferences prefs;
    private String[] filters = new String[0];
    private final WeakHashMap<View, GlassOverlay> overlays = new WeakHashMap<>();
    private final WeakHashMap<View, Boolean> listened = new WeakHashMap<>();
    private final WeakHashMap<View, Boolean> windowMatch = new WeakHashMap<>();
    private final List<WindowRec> windows = new ArrayList<>();
    private boolean receiverRegistered;

    @Override
    public void handleLoadPackage(LoadPackageParam lpp) {
        if (!"com.android.systemui".equals(lpp.packageName)) return;
        try {
            prefs = new XSharedPreferences(Config.MODULE_PKG, Config.PREFS);
            prefs.makeWorldReadable();
            reloadConfig(false);

            Class<?> wmg = XposedHelpers.findClass("android.view.WindowManagerGlobal", lpp.classLoader);
            XposedBridge.hookAllMethods(wmg, "addView", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        onWindowAdded(p.args);
                    } catch (Throwable t) {
                        XposedBridge.log(LOG + "addView: " + t);
                    }
                }
            });

            XposedHelpers.findAndHookMethod(View.class, "onAttachedToWindow", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        consider((View) p.thisObject);
                    } catch (Throwable ignored) {
                    }
                }
            });

            XposedHelpers.findAndHookMethod(View.class, "setBackgroundDrawable", Drawable.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam p) {
                            try {
                                View v = (View) p.thisObject;
                                if (v.isAttachedToWindow()) consider(v);
                            } catch (Throwable ignored) {
                            }
                        }
                    });
            XposedBridge.log(LOG + "hazir, filtre=" + cfg.windowFilter);
        } catch (Throwable t) {
            XposedBridge.log(LOG + "baslatma hatasi: " + t);
        }
    }

    // ---------- ayarlar ----------

    private void reloadConfig(boolean reloadFile) {
        if (reloadFile) prefs.reload();
        cfg.load(prefs);
        String[] parts = cfg.windowFilter.toLowerCase(Locale.ROOT).split(",");
        List<String> f = new ArrayList<>();
        for (String s : parts) {
            s = s.trim();
            if (!s.isEmpty()) f.add(s);
        }
        filters = f.toArray(new String[0]);
        windowMatch.clear();
    }

    private boolean titleMatches(String title) {
        String s = title.toLowerCase(Locale.ROOT);
        if (s.contains("statusbar") || s.contains("navigationbar")) return false;
        for (String f : filters) {
            if (f.equals("*") || s.contains(f)) return true;
        }
        return false;
    }

    // ---------- pencereler ----------

    private static String titleOf(WindowManager.LayoutParams lp) {
        CharSequence t = lp.getTitle();
        return t == null ? "" : t.toString();
    }

    private void onWindowAdded(Object[] args) {
        View view = null;
        WindowManager.LayoutParams lp = null;
        for (Object a : args) {
            if (a instanceof View && view == null) view = (View) a;
            if (a instanceof WindowManager.LayoutParams && lp == null) lp = (WindowManager.LayoutParams) a;
        }
        if (view == null || lp == null) return;
        windows.add(new WindowRec(titleOf(lp), view));
        for (int i = windows.size() - 1; i >= 0; i--) {
            if (windows.get(i).view.get() == null) windows.remove(i);
        }
        windowMatch.remove(view);
        registerReceiver(view.getContext());
    }

    private boolean inTargetWindow(View v) {
        View root = v.getRootView();
        Boolean cached = windowMatch.get(root);
        if (cached != null) return cached;
        boolean m = false;
        ViewGroup.LayoutParams lp = root.getLayoutParams();
        if (lp instanceof WindowManager.LayoutParams) {
            m = titleMatches(titleOf((WindowManager.LayoutParams) lp));
        }
        windowMatch.put(root, m);
        return m;
    }

    // ---------- cam katmanı ----------

    private void consider(View v) {
        if (!cfg.enabled) return;
        Drawable bg = v.getBackground();
        boolean want = bg != null && GlassOverlay.findGradient(bg, 0) != null && inTargetWindow(v);
        GlassOverlay existing = overlays.get(v);
        if (want && existing == null) {
            GlassOverlay o = new GlassOverlay(v, cfg);
            o.setBounds(0, 0, v.getWidth(), v.getHeight());
            v.getOverlay().add(o);
            overlays.put(v, o);
            if (listened.put(v, Boolean.TRUE) == null) {
                v.addOnLayoutChangeListener((vv, l, t, r, b, ol, ot, or, ob) -> {
                    GlassOverlay x = overlays.get(vv);
                    if (x != null) x.setBounds(0, 0, r - l, b - t);
                });
            }
        } else if (!want && existing != null) {
            v.getOverlay().remove(existing);
            overlays.remove(v);
        }
    }

    private void sweep(View v) {
        consider(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) sweep(g.getChildAt(i));
        }
    }

    // ---------- yayın alıcısı (ayar uygulamasından) ----------

    private void registerReceiver(Context ctx) {
        if (receiverRegistered) return;
        receiverRegistered = true;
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
    }

    private void refresh() {
        reloadConfig(true);
        for (GlassOverlay o : new ArrayList<>(overlays.values())) o.applyConfig(cfg);
        for (WindowRec w : new ArrayList<>(windows)) {
            View root = w.view.get();
            if (root != null && titleMatches(w.title)) sweep(root);
        }
    }

    // ---------- tanılama dökümü ----------

    private void sendDump(Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append("SDK ").append(Build.VERSION.SDK_INT).append(' ').append(Build.MANUFACTURER)
                .append(' ').append(Build.MODEL).append(" | ").append(Build.DISPLAY).append('\n');
        sb.append("filtre=").append(cfg.windowFilter).append(" overlay=").append(overlays.size()).append('\n');
        sb.append("PENCERELER:\n");
        for (WindowRec w : windows) {
            View r = w.view.get();
            if (r == null) continue;
            sb.append(" - \"").append(w.title).append("\" ").append(r.getClass().getName())
                    .append(titleMatches(w.title) ? "  [HEDEF]" : "").append('\n');
        }
        for (WindowRec w : windows) {
            View r = w.view.get();
            if (r != null && titleMatches(w.title)) {
                sb.append("AGAC \"").append(w.title).append("\"\n");
                dumpView(sb, r, 0);
            }
        }
        c.sendBroadcast(new Intent(Config.ACTION_DUMP_RESULT).setPackage(Config.MODULE_PKG)
                .putExtra("text", sb.toString()));
    }

    private void dumpView(StringBuilder sb, View v, int depth) {
        if (sb.length() > 60000 || depth > 40) return;
        float d = v.getResources().getDisplayMetrics().density;
        Drawable bg = v.getBackground();
        boolean group = v instanceof ViewGroup;
        if (group || bg != null) {
            for (int i = 0; i < Math.min(depth, 30); i++) sb.append(' ');
            String cn = v.getClass().getName();
            if (cn.startsWith("com.android.systemui.")) cn = cn.substring("com.android.systemui.".length());
            sb.append(cn);
            if (v.getId() != View.NO_ID) {
                String idn;
                try {
                    idn = v.getResources().getResourceEntryName(v.getId());
                } catch (Throwable t) {
                    idn = Integer.toHexString(v.getId());
                }
                sb.append(" #").append(idn);
            }
            sb.append(' ').append(Math.round(v.getWidth() / d)).append('x')
                    .append(Math.round(v.getHeight() / d));
            if (v.getVisibility() != View.VISIBLE) sb.append(" vis=").append(v.getVisibility());
            if (bg != null) sb.append(" bg=").append(GlassOverlay.describe(bg, d, 0));
            if (overlays.containsKey(v)) sb.append(" *CAM*");
            sb.append('\n');
        }
        if (group) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) dumpView(sb, g.getChildAt(i), depth + 1);
        }
    }
}
