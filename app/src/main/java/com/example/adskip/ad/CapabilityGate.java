package com.example.adskip.ad;

import de.robv.android.xposed.XC_MethodHook;

import com.example.adskip.core.HookUtil;
import com.example.adskip.core.Logx;

/**
 * L1：让容器"不创建广告管理器"。
 *
 * 41.6.0 的 AbsBdpAdDependService 里没有 isSupportAd 了，但有一组工厂方法：
 *   createMiniAppAdManager(X/1M75)      -> X/1N2y
 *   createVideoPatchAdManager(X/1MyN)   -> X/1Xx4
 *   createDrawAdManager(X/1Mg4, int)    -> X/1Mfy
 *   createAdSiteDxppManager()           -> X/1M0Z
 * 让它们返回 null，就等于"这个设备没有广告能力"。
 *
 * 注意：这是"去广告"路线，会连"看广告得奖励"的入口一起关掉。
 * 想保留奖励，必须把这几个开关关掉，让 T5 去伪造（两者互斥，见 41.6.0_适配报告.md）。
 */
public final class CapabilityGate {

    /**
     * 是否让容器"没有广告能力"。由 SkipMode 统一决定：
     * 只有 SILENT 档才归零能力；FLASH/FORGE 必须放着广告能力，否则广告不会展示、也就没有"跳过"可言。
     */
    private static boolean disableManagers() {
        return com.example.adskip.SkipMode.silent();
    }

    private static final String[] FACTORIES = {
            "createMiniAppAdManager",
            "createVideoPatchAdManager",
            "createDrawAdManager",
            "createAdSiteDxppManager"
    };

    private CapabilityGate() {}

    public static int install(ClassLoader cl, final boolean active) {
        final Class<?> cls = HookUtil.findClass(cl, Targets.CLS_CAPABILITY);
        if (cls == null) {
            Logx.w("L1: AbsBdpAdDependService not found");
            return 0;
        }
        int n = 0;
        for (final String f : FACTORIES) {
            n += HookUtil.hookAll(cls, f, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (!disableManagers()) {
                            Logx.d("L1 factory " + f + " called (disabled by config, pass through)");
                            return;
                        }
                        if (!active) {
                            Logx.i("[probe] L1 would null " + f);
                            return;
                        }
                        param.setResult(null);
                        Logx.i("L1 blocked " + f + " -> null");
                    } catch (Throwable t) {
                        Logx.e("L1 " + f + " failed", t);
                    }
                }
            });
        }
        return n;
    }
}
