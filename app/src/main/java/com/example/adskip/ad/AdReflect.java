package com.example.adskip.ad;

import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.example.adskip.core.Logx;

/**
 * 广告对象的反射桥（对应 FuckMiniappAD 的 c2，但加了两点改进：方法缓存、类型宽容）。
 *
 * 为什么全是反射：抖音小游戏的广告对象是宿主内部类，编译期根本拿不到；
 * 而且它的方法名是混淆的（LIZIZ / LIZJ / LJ / onError），只能按名字去找。
 *
 * 性能提醒：一局小游戏里 show 可能被调几十次，每次 getMethods() 会掉帧，
 * 所以这里用 CACHE 缓存 Method，命中率接近 100%。
 */
public final class AdReflect {

    private static final Map<String, Method> CACHE = new ConcurrentHashMap<String, Method>();

    private AdReflect() {}

    /* ================= 状态事件 ================= */

    /**
     * 发一条状态事件，例如 emit(ad, "show", json)。
     * 目标方法：名字 LIZIZ 或 LIZJ，两个参数且第一个是 String。
     */
    public static boolean emit(Object adObj, String state, JSONObject data) {
        if (adObj == null) return false;
        Method m = findMethod(adObj.getClass(), new String[]{"LIZIZ", "LIZJ"}, 2, String.class);
        if (m == null) {
            Logx.w("emit: state method not found on " + adObj.getClass().getName());
            return false;
        }
        try {
            m.invoke(adObj, state, data);
            Logx.d("emit state=" + state + " via " + m.getName());
            return true;
        } catch (Throwable t) {
            Logx.w("emit state=" + state + " failed: " + t);
            return false;
        }
    }

    /* ================= 回调 ================= */

    /**
     * 成功回调：优先找 1 参的 LJ()（参数传 null），没有再找 0 参。
     * 这与原始实现一致——它也是先试 1 参再试 0 参。
     */
    public static boolean success(Object callback) {
        if (callback == null) return false;
        Method one = findMethod(callback.getClass(), new String[]{"LJ"}, 1, null);
        if (one != null) {
            try {
                one.invoke(callback, new Object[]{null});
                Logx.d("success callback via LJ(1)");
                return true;
            } catch (Throwable t) {
                Logx.w("success callback failed: " + t);
            }
        }
        Method zero = findMethod(callback.getClass(), new String[]{"LJ"}, 0, null);
        if (zero != null) {
            try {
                zero.invoke(callback);
                Logx.d("success callback via LJ()");
                return true;
            } catch (Throwable t) {
                Logx.w("success callback failed: " + t);
            }
        }
        Logx.w("success: LJ not found on " + callback.getClass().getName());
        return false;
    }

    /**
     * 失败回调：onError(int, String)。
     * 拦截广告请求后必须调用它，否则业务侧会卡在 loading。
     * 错误码用 SDK 自己的（原始模块用 16），不要自造。
     */
    public static boolean error(Object obj, int code, String msg) {
        if (obj == null) return false;
        Method m = findMethod(obj.getClass(), new String[]{"onError"}, 2, null);
        if (m == null) return false;
        try {
            m.invoke(obj, code, msg);
            Logx.d("error callback " + code + " " + msg);
            return true;
        } catch (Throwable t) {
            Logx.w("error callback failed: " + t);
            return false;
        }
    }

    /* ================= 读当前状态 ================= */

    /**
     * 读广告对象上的 LIZIZ 字段（沿父类链找），toString 后返回。
     * 典型值："show" / "close" / 广告位名。
     */
    public static String readState(Object obj) {
        if (obj == null) return null;
        try {
            for (Class<?> c = obj.getClass(); c != null; c = c.getSuperclass()) {
                Field f;
                try {
                    f = c.getDeclaredField("LIZIZ");
                } catch (NoSuchFieldException e) {
                    continue;
                }
                f.setAccessible(true);
                Object v = f.get(obj);
                return v == null ? null : v.toString();
            }
        } catch (Throwable t) {
            Logx.w("readState failed: " + t);
        }
        return null;
    }

    /* ================= 反射查找（带缓存） ================= */

    /**
     * @param names      候选方法名（混淆名）
     * @param argc       参数个数
     * @param firstParam 第一个参数的期望类型（null 表示不校验）
     */
    public static Method findMethod(Class<?> cls, String[] names, int argc, Class<?> firstParam) {
        if (cls == null || names == null || names.length == 0) return null;
        String key = cls.getName() + '#' + names[0] + '#' + argc;
        if (CACHE.containsKey(key)) return CACHE.get(key);

        Method hit = null;
        outer:
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            Method[] all;
            try {
                all = c.getMethods();      // public + 继承的
            } catch (Throwable t) {
                continue;
            }
            for (String n : names) {
                for (Method m : all) {
                    if (!n.equals(m.getName())) continue;
                    if (m.getParameterTypes().length != argc) continue;
                    if (firstParam != null) {
                        Class<?> p0 = m.getParameterTypes()[0];
                        // 宽容匹配：声明类型是 Object 也算命中（宿主常用 Object 接 JSONObject）
                        if (!p0.isAssignableFrom(firstParam) && !p0.equals(Object.class)) continue;
                    }
                    try { m.setAccessible(true); } catch (Throwable ignored) {}
                    hit = m;
                    break outer;
                }
            }
        }
        CACHE.put(key, hit);   // 找不到也缓存（值为 null），下次直接返回
        if (hit != null) Logx.d("resolved " + key + " -> " + hit);
        return hit;
    }
}
