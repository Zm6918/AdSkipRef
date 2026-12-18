package com.example.adskip.core;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 安装工具：按类名候选找类、按方法名 hook 全部重载。
 *
 * 两个关键取舍：
 * 1) 用 hookAllMethods 而不是 findAndHookMethod —— 抖音里的方法签名随版本变，
 *    按名字挂全部重载，再在回调里用 args.length 过滤，比精确匹配参数类型稳得多。
 * 2) 所有 hook 都记录到 SUMMARY，安装结束打一行汇总，一眼看出"哪一组没装上"，
 *    从而避免 FuckMiniappAD 那种"失效了但没人知道"。
 */
public final class HookUtil {

    /** 当前进程名，仅用于日志 */
    public static String processName = "";

    private static final Map<String, Integer> SUMMARY = new ConcurrentHashMap<String, Integer>();

    private HookUtil() {}

    /**
     * XposedHelpers.findClassIfExists 内部走 Class.forName，只认 "X.0UN0" 这种点号写法；
     * 从 dex 里抄出来的 "LX/0UN0;" 是 JNI 描述符，直接传进去必然 missing —— 这里统一转一次。
     */
    public static String normalize(String name) {
        if (name == null) return null;
        if (name.length() > 2 && name.charAt(0) == 'L' && name.endsWith(";")) {
            return name.substring(1, name.length() - 1).replace('/', '.');
        }
        return name.replace('/', '.');
    }

    /** 按候选名依次找类，返回第一个存在的；都不存在返回 null */
    public static Class<?> findClass(ClassLoader cl, String... names) {
        if (names == null) return null;
        for (String n : names) {
            try {
                Class<?> c = XposedHelpers.findClassIfExists(normalize(n), cl);
                if (c != null) {
                    Logx.d("class found: " + n);
                    return c;
                }
                Logx.d("class missing: " + n);
            } catch (Throwable ignored) {}
        }
        return null;
    }

    /** 给某个类的某个方法名挂全部重载，返回挂上的个数 */
    public static int hookAll(Class<?> cls, String method, XC_MethodHook hook) {
        if (cls == null || method == null) return 0;
        try {
            int n = XposedBridge.hookAllMethods(cls, method, hook).size();
            if (n == 0) {
                Logx.w("method not found: " + cls.getName() + "." + method);
            } else {
                Logx.d("hooked " + cls.getName() + "." + method + " x" + n);
            }
            bump(cls.getSimpleName() + "." + method, n);
            return n;
        } catch (Throwable t) {
            Logx.w("hook failed: " + cls.getName() + "." + method + " : " + t);
            return 0;
        }
    }

    /**
     * 给一个类的所有方法挂同一个回调（不按名字）。
     * 用途：混淆方法名每版都变，但"参数形状"和"运行时状态"稳定 —— 见 StateForger。
     */
    public static int hookEveryMethod(Class<?> cls, XC_MethodHook hook) {
        if (cls == null) return 0;
        int n = 0;
        for (java.lang.reflect.Method m : cls.getDeclaredMethods()) {
            try {
                XposedBridge.hookMethod(m, hook);
                n++;
            } catch (Throwable t) {
                Logx.d("hookMethod failed: " + m + " : " + t);
            }
        }
        Logx.d("hooked every method of " + cls.getName() + " x" + n);
        bump(cls.getSimpleName() + ".*", n);
        return n;
    }

    private static void bump(String key, int n) {
        Integer old = SUMMARY.get(key);
        SUMMARY.put(key, (old == null ? 0 : old) + n);
    }

    /** 安装汇总，例如 A.isSupportAd=2, B.Os0=1 */
    public static String summary() {
        if (SUMMARY.isEmpty()) return "nothing hooked";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : SUMMARY.entrySet()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }
}
