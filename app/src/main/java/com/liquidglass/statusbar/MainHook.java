package com.liquidglass.statusbar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.lang.ref.WeakReference;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

/**
 * Sadece com.android.systemui içinde çalışır. Sistem dosyalarına dokunmaz, her şey bellekte olur.
 *
 * Yaklaşım:
 *  1) WindowManagerGlobal.addView/updateViewLayout kancalanır. Başlığı "StatusBar" olan pencerenin
 *     LayoutParams'ına FLAG_BLUR_BEHIND + blurBehindRadius eklenir (gerçek arka plan bulanıklığı).
 *  2) Aynı pencerenin kök FrameLayout'una, çocukların arkasına bir GlassView eklenir (renk/ışık/kenar).
 *  3) Ayar uygulaması broadcast gönderince ayarlar yeniden okunur ve anında uygulanır.
 */
public class MainHook implements IXposedHookLoadPackage {
    private static final String LOG = "[LiquidGlass] ";

    private final Config cfg = new Config();
    private XSharedPreferences prefs;
    private WeakReference<View> rootRef = new WeakReference<>(null);
    private WeakReference<GlassView> glassRef = new WeakReference<>(null);
    private boolean receiverRegistered;

    @Override
    public void handleLoadPackage(LoadPackageParam lpp) {
        if (!"com.android.systemui".equals(lpp.packageName)) return;
        try {
            prefs = new XSharedPreferences(Config.MODULE_PKG, Config.PREFS);
            prefs.makeWorldReadable();
            cfg.load(prefs);

            Class<?> wmg = XposedHelpers.findClass("android.view.WindowManagerGlobal", lpp.classLoader);

            XposedBridge.hookAllMethods(wmg, "addView", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        patchParams(p.args);
                    } catch (Throwable t) {
                        XposedBridge.log(LOG + "addView before: " + t);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        onWindowAdded(p.args);
                    } catch (Throwable t) {
                        XposedBridge.log(LOG + "addView after: " + t);
                    }
                }
            });

            XposedBridge.hookAllMethods(wmg, "updateViewLayout", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        patchParams(p.args);
                    } catch (Throwable t) {
                        XposedBridge.log(LOG + "updateViewLayout: " + t);
                    }
                }
            });
            XposedBridge.log(LOG + "hazir");
        } catch (Throwable t) {
            XposedBridge.log(LOG + "baslatma hatasi: " + t);
        }
    }

    private static boolean isStatusBar(WindowManager.LayoutParams lp) {
        CharSequence t = lp.getTitle();
        return t != null && "StatusBar".contentEquals(t);
    }

    private static WindowManager.LayoutParams findStatusBarParams(Object[] args) {
        for (Object a : args) {
            if (a instanceof WindowManager.LayoutParams) {
                WindowManager.LayoutParams lp = (WindowManager.LayoutParams) a;
                if (isStatusBar(lp)) return lp;
            }
        }
        return null;
    }

    private void patchParams(Object[] args) {
        WindowManager.LayoutParams lp = findStatusBarParams(args);
        if (lp == null) return;
        // Panel açılınca pencere MATCH_PARENT olur; o zaman tüm ekranı bulandırma.
        boolean collapsed = lp.height != ViewGroup.LayoutParams.MATCH_PARENT;
        if (cfg.enabled && cfg.blur > 0 && collapsed) {
            lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            lp.setBlurBehindRadius(cfg.blur);
        } else {
            lp.flags &= ~WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            lp.setBlurBehindRadius(0);
        }
    }

    private void onWindowAdded(Object[] args) {
        if (findStatusBarParams(args) == null) return;
        View view = null;
        for (Object a : args) {
            if (a instanceof View) {
                view = (View) a;
                break;
            }
        }
        if (view == null) return;
        rootRef = new WeakReference<>(view);

        if (view instanceof FrameLayout) {
            FrameLayout root = (FrameLayout) view;
            GlassView g = (GlassView) root.findViewWithTag(GlassView.TAG_NAME);
            if (g == null) {
                g = new GlassView(root.getContext());
                g.applyConfig(cfg);
                root.addView(g, 0, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            glassRef = new WeakReference<>(g);
        } else {
            XposedBridge.log(LOG + "kok gorunum FrameLayout degil: " + view.getClass().getName());
        }
        registerReceiver(view.getContext());
    }

    private void registerReceiver(Context ctx) {
        if (receiverRegistered) return;
        receiverRegistered = true;
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                try {
                    prefs.reload();
                    cfg.load(prefs);
                    GlassView g = glassRef.get();
                    if (g != null) g.applyConfig(cfg);
                    View root = rootRef.get();
                    if (root != null) {
                        ViewGroup.LayoutParams lp = root.getLayoutParams();
                        if (lp instanceof WindowManager.LayoutParams) {
                            WindowManager wm = (WindowManager) root.getContext()
                                    .getSystemService(Context.WINDOW_SERVICE);
                            wm.updateViewLayout(root, lp); // kancamız blur ayarını yeniden uygular
                        }
                    }
                } catch (Throwable t) {
                    XposedBridge.log(LOG + "yenileme hatasi: " + t);
                }
            }
        };
        IntentFilter f = new IntentFilter(Config.ACTION_REFRESH);
        if (Build.VERSION.SDK_INT >= 33) {
            ctx.registerReceiver(r, f, Context.RECEIVER_EXPORTED);
        } else {
            ctx.registerReceiver(r, f);
        }
    }
}
