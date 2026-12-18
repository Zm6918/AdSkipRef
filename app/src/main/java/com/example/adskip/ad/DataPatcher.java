package com.example.adskip.ad;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Map;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

import com.example.adskip.core.HookUtil;
import com.example.adskip.core.Logx;

/**
 * T1：把广告数据里的"激励时长"改成 0（41.6.0 版）。
 *
 * 41.6.0 的变化：
 *   - BaseAd 上已经没有 adGsonObj 字段了，原始广告 JSON 直接走构造器
 *     BaseAd(com.google.gson.JsonObject)，所以改成 hook 构造器、改 args[0] —— 比原版更干净。
 *   - "effective_inspire_time" 仍然存在（全 app 字符串池可查到），改它依然有效。
 *   - 原版的 T2（X.1BzY 的 Lynx JSON）和 T3（奖励页 Os0(int,int,int)）在 41.6.0 都不成立：
 *     Os0 已消失，奖励页只剩 lJ(IJ)/kJ()/close()，这两条先关掉，见类尾注释。
 *
 * 注：改的是"时长字段"，不是"是否发奖"，所以比 T5 温和 —— 广告还是会走一遍，只是 0 秒。
 */
public final class DataPatcher {

    private DataPatcher() {}

    public static int install(ClassLoader cl, final boolean active) {
        Class<?> cls = HookUtil.findClass(cl, Targets.CLS_BASE_AD);
        if (cls == null) {
            Logx.w("T1: BaseAd not found");
            return 0;
        }
        int n = 0;
        try {
            XposedBridge.hookAllConstructors(cls, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args == null || param.args.length != 1) return;
                        Object a0 = param.args[0];
                        if (!(a0 instanceof JsonObject)) return;
                        JsonObject jo = (JsonObject) a0;
                        int cnt = count(jo);
                        if (cnt <= 0) return;
                        if (!active) {
                            Logx.i("[probe] T1 would patch " + Targets.FIELD_INSPIRE + " x" + cnt);
                            return;
                        }
                        int done = patch(jo);
                        Logx.i("T1 patched " + Targets.FIELD_INSPIRE + " x" + done + " -> 0");
                    } catch (Throwable t) {
                        Logx.d("T1 skipped: " + t);
                    }
                }
            });
            n++;
        } catch (Throwable t) {
            Logx.w("T1 hook ctor failed: " + t);
        }
        Logx.i("T2/T3 在 41.6.0 不可用（Os0 已移除、Lynx 类名变化），本版只启用 T1");
        return n;
    }

    private static int patch(JsonObject obj) {
        int n = 0;
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            JsonElement v = e.getValue();
            if (v != null && v.isJsonObject()) n += patch(v.getAsJsonObject());
            if (Targets.FIELD_INSPIRE.equals(e.getKey())) {
                obj.addProperty(e.getKey(), 0);
                n++;
            }
        }
        if (obj.has(Targets.FIELD_INSPIRE_MAX)) {
            obj.addProperty(Targets.FIELD_INSPIRE_MAX, 0);
            n++;
        }
        return n;
    }

    private static int count(JsonObject obj) {
        int n = 0;
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            JsonElement v = e.getValue();
            if (v != null && v.isJsonObject()) n += count(v.getAsJsonObject());
            if (Targets.FIELD_INSPIRE.equals(e.getKey())) n++;
        }
        if (obj.has(Targets.FIELD_INSPIRE_MAX)) n++;
        return n;
    }
}
