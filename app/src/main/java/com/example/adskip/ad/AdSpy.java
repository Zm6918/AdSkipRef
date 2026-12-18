package com.example.adskip.ad;

import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

import com.example.adskip.core.HookUtil;
import com.example.adskip.core.Logx;

/**
 * 纯观测模块：只读，不 emit、不 setResult、不改任何宿主状态。
 *
 * 用途：把"广告 SDK 到底发了哪些事件、每个 key 长什么样"记录下来。
 * 41.6.0 真机实测得到的结论就是这里产出的：
 *   loaded -> {}
 *   close  -> {"count":0}
 *   close  -> {"count":1}
 *
 * 两种挂法：
 *   1) 按类名（Targets.CLS_GAME_AD_OBJ / CLS_MINIAPP_AD_OBJ）—— 类能被主 classloader 找到时最省事
 *   2) 按实例（watch(adObj.getClass())）—— excitingvideo 那批类按名字查不到，但实例一定有
 */
public final class AdSpy {

    /** 已经装过动态探针的类 */
    private static final Set<Class<?>> WATCHED =
            Collections.newSetFromMap(new WeakHashMap<Class<?>, Boolean>());

    private AdSpy() {}

    public static int install(ClassLoader cl) {
        int n = 0;
        n += hookByName(cl, Targets.CLS_GAME_AD_OBJ, "spy-game");
        n += hookByName(cl, Targets.CLS_MINIAPP_AD_OBJ, "spy-miniapp");
        Logx.i("[spy] by-name hooked=" + n);
        return n;
    }

    /** 对一个"手头已有的对象"的类挂事件探针，不管它叫什么名字 */
    public static void watch(Class<?> c) {
        if (c == null) return;
        synchronized (WATCHED) {
            if (!WATCHED.add(c)) return;
        }
        int n = 0;
        try {
            for (final Method m : c.getDeclaredMethods()) {
                Class<?>[] ps = m.getParameterTypes();
                if (ps.length != 2 || ps[0] != String.class) continue;
                if (!JSONObject.class.isAssignableFrom(ps[1])) continue;
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            try {
                                Object j = param.args[1];
                                Logx.i("[spy] " + m.getDeclaringClass().getSimpleName() + "." + m.getName()
                                        + " state=" + param.args[0]
                                        + " payload=" + (j == null ? "null" : j.toString()));
                            } catch (Throwable ignored) {}
                        }
                    });
                    n++;
                } catch (Throwable t) {
                    Logx.d("hookMethod failed: " + m + " : " + t);
                }
            }
        } catch (Throwable t) {
            Logx.w("[spy] enumerate failed: " + t);
        }
        Logx.i("[spy] dynamic hooked " + c.getName() + " x" + n);
    }

    private static int hookByName(ClassLoader cl, String[] names, final String label) {
        Class<?> cls = HookUtil.findClass(cl, names);
        if (cls == null) return 0;
        int n = 0;
        for (String m : Targets.METHOD_EMIT) {
            n += HookUtil.hookAll(cls, m, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args == null || param.args.length != 2) return;
                        Object j = param.args[1];
                        Logx.i("[spy] " + label + " " + param.method.getName()
                                + " state=" + param.args[0]
                                + " payload=" + (j == null ? "null" : j.toString()));
                    } catch (Throwable ignored) {}
                }
            });
        }
        return n;
    }
}
