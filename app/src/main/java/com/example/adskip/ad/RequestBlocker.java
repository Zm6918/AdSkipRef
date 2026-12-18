package com.example.adskip.ad;

import de.robv.android.xposed.XC_MethodHook;

import com.example.adskip.core.HookUtil;
import com.example.adskip.core.Logx;

/**
 * L2：最后一道保险丝 —— 真正去"拉广告"的调用直接不执行。
 *
 * 41.6.0 实测：com.ss.android.excitingvideo.interstitial.InterstitialAdFactory 仍然存在（classes37.dex），
 * 所以插屏这条可以按名字直接拦。激励视频的 requestExcitingVideo / createRewardVideoAdFragment
 * 在 41.6.0 的类名还没定位到，先留空数组，等 PROBE 日志里出现再补。
 *
 * 拦掉之后必须回 onError，否则业务侧会卡在 loading（比看广告还难受）。
 */
public final class RequestBlocker {

    /** SDK 自己定义过的内部错误码，别自造 */
    private static final int ERR_INTERNAL = 16;

    /** 插屏工厂（已验证存在） */
    private static final String CLS_INTERSTITIAL_FACTORY = "com.ss.android.excitingvideo.interstitial.InterstitialAdFactory";

    /** 激励视频入口类：41.6.0 待定位，填类名后自动生效 */
    private static final String[] CLS_AD_REQUEST = {
            // "com.ss.android.excitingvideo.XXX"
    };

    private RequestBlocker() {}

    public static int install(ClassLoader cl, final boolean active) {
        int n = 0;

        Class<?> factory = HookUtil.findClass(cl, CLS_INTERSTITIAL_FACTORY);
        if (factory != null) {
            n += HookUtil.hookAll(factory, "create", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (!active) {
                            Logx.i("[probe] L2 would block InterstitialAdFactory.create");
                            return;
                        }
                        param.setResult(null);
                        Logx.i("L2 blocked InterstitialAdFactory.create");
                    } catch (Throwable t) {
                        Logx.e("L2 interstitial failed", t);
                    }
                }
            });
        } else {
            Logx.w("L2: InterstitialAdFactory not found");
        }

        for (String className : CLS_AD_REQUEST) {
            Class<?> cls = HookUtil.findClass(cl, className);
            if (cls == null) continue;
            n += blockByName(cls, "requestExcitingVideo", active);
            n += blockByName(cls, "createRewardVideoAdFragment", active);
        }

        return n;
    }

    private static int blockByName(Class<?> cls, final String method, final boolean active) {
        return HookUtil.hookAll(cls, method, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (!active) {
                        Logx.i("[probe] L2 would block " + method);
                        return;
                    }
                    Object target = param.thisObject != null ? param.thisObject
                            : (param.args != null && param.args.length > 0 ? param.args[0] : null);
                    param.setResult(null);
                    AdReflect.error(target, ERR_INTERNAL, "blocked by AdSkipRef");
                    Logx.i("L2 blocked " + method + " on " + cls.getName());
                } catch (Throwable t) {
                    Logx.e("L2 " + method + " failed", t);
                }
            }
        });
    }
}
