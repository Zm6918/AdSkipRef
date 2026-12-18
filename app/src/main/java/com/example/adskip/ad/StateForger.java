package com.example.adskip.ad;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

import com.example.adskip.SkipMode;
import com.example.adskip.core.HookUtil;
import com.example.adskip.core.Logx;

/**
 * T5：展示入口。三种做法由 SkipMode 决定：
 *
 *   FLASH —— 不阻断原方法（广告真的渲染），500ms 后主动发 close{count:0}，
 *            业务侧当作"用户秒关"，广告自己收起。不发完播、不调成功回调、不给奖励。
 *   FORGE —— 阻断原方法，照抄真机时序分两拍伪造：
 *              0ms   loaded({}) + close({"count":0})
 *              600ms close({"count":1}) + 成功回调
 *   OFF / SILENT —— 只观测，不 emit、不阻断。
 *
 * 41.6.0 真机实测（:minigame0，2026-12-19）：loaded{} -> close{0} -> close{1}；
 * 字符串池里完全没有 isEnded，从老模块照抄必然失效。
 */
public final class StateForger {

    private static final long DEDUP_WINDOW_MS = 3000L;

    /**
     * 全局限流：同一进程内 60 秒最多伪造 3 次。
     *
     * 为什么必须加：日志里出现过 05:05:00 ~ 05:05:27 连续 30 次完播、间隔 0.5 秒的记录。
     * 这是行为层面最刺眼的特征 —— 比任何代码特征都好认，真实用户一局游戏最多看 1~3 次。
     * 按 adObj 去重挡不住这个，因为每次点击业务都会新建一个广告对象实例。
     */
    private static final boolean RATE_ENABLED    = SkipMode.RATE_ENABLED;
    private static final long    GLOBAL_WINDOW_MS = SkipMode.RATE_WINDOW_MS;
    private static final int     GLOBAL_MAX_TIMES = SkipMode.RATE_MAX;
    private static final Object GLOBAL_LOCK = new Object();
    private static long globalWindowStart = 0L;
    private static int  globalCount = 0;
    private static final long FLASH_CLOSE_DELAY_MS = 500L;

    private static final Map<Object, Long> DONE =
            Collections.synchronizedMap(new WeakHashMap<Object, Long>());

    private StateForger() {}

    public static int install(ClassLoader cl, boolean active) {
        int n = 0;
        if (SkipMode.spy()) n += AdSpy.install(cl);
        n += hookManager(cl, Targets.CLS_GAME_AD_MANAGER, "T5-game", active);
        if (SkipMode.withMiniapp()) {
            n += hookManager(cl, Targets.CLS_MINIAPP_AD_MANAGER, "T5-miniapp", active);
        }
        Logx.i("T5 mode=" + SkipMode.LEVEL + " active=" + active + " hooked=" + n);
        return n;
    }

    private static int hookManager(ClassLoader cl, String[] classNames, final String label, final boolean active) {
        Class<?> cls = HookUtil.findClass(cl, classNames);
        if (cls == null) {
            Logx.w(label + ": class not found -> " + classNames[0]);
            return 0;
        }
        final XC_MethodHook cb = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (param.args == null || param.args.length < 2) return;
                    final Object adObj = param.args[0];
                    final Object callback = param.args[1];
                    if (adObj == null || callback == null) return;

                    String state = AdReflect.readState(adObj);
                    if (state == null) return;

                    if (SkipMode.spy()) AdSpy.watch(adObj.getClass());

                    final boolean forge = SkipMode.forge() && active;
                    final boolean flash = SkipMode.flash() && active;

                    if (!forge && !flash) {
                        Logx.i("[observe] " + label + " " + param.method.getName()
                                + " state=" + state + " adObj=" + adObj.getClass().getName());
                        return;
                    }
                    if (!"show".equals(state)) return;

                    long now = SystemClock.uptimeMillis();

                    // 全局限流（跨广告对象实例），默认关闭
                    if (RATE_ENABLED) {
                        synchronized (GLOBAL_LOCK) {
                            if (now - globalWindowStart > GLOBAL_WINDOW_MS) {
                                globalWindowStart = now;
                                globalCount = 0;
                            }
                            if (globalCount >= GLOBAL_MAX_TIMES) {
                                Logx.w(label + " 限流：窗口内已伪造 " + globalCount + " 次，本次跳过");
                                return;
                            }
                            globalCount++;
                        }
                    }

                    Long last = DONE.get(adObj);
                    if (last != null && now - last < DEDUP_WINDOW_MS) return;
                    DONE.put(adObj, now);

                    final Handler h = new Handler(Looper.getMainLooper());

                    if (forge && SkipMode.FORGE_MODE == SkipMode.ForgeMode.PLAYER) {
                        // 不阻断：广告照常创建/渲染，我们只负责"提前关闭 + 报完播"
                        Logx.i(label + " PLAYER armed, " + SkipMode.PLAYER_CLOSE_MS + "ms 后关闭");
                        h.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                boolean b1 = AdReflect.emit(adObj, "close", buildPayload(1));
                                boolean c  = AdReflect.success(callback);
                                Logx.i(label + " PLAYER close1=" + b1 + " cb=" + c);
                            }
                        }, SkipMode.PLAYER_CLOSE_MS);
                        return;
                    }

                    if (forge && SkipMode.INSTANT) {
                        // v5 序列：show -> close{count:1} -> LJ()
                        // 关键是没有 close{count:0}。业务侧一收到 count=0 就会打"未看完"标记，
                        // 之后再发 count=1 也撤销不掉 —— 这就是之前那个标签的来源。
                        param.setResult(null);
                        JSONObject data = buildPayload(1);
                        boolean a = AdReflect.emit(adObj, "show", data);
                        boolean b = AdReflect.emit(adObj, "close", data);
                        boolean c = AdReflect.success(callback);
                        Logx.i(label + " INSTANT show=" + a + " close=" + b + " cb=" + c);
                        if (!c) {
                            h.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    boolean c2 = AdReflect.success(callback);
                                    Logx.i(label + " INSTANT retry300 cb=" + c2);
                                }
                            }, 300L);
                        }
                        return;
                    }

                    if (flash) {
                        // 不阻断：广告真的会出来，500ms 后被"用户关闭"
                        h.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                boolean c = AdReflect.emit(adObj, "close", buildPayload(0));
                                Logx.i(label + " flash close0=" + c + " (广告应已收起)");
                            }
                        }, FLASH_CLOSE_DELAY_MS);
                        Logx.i(label + " flash armed, " + FLASH_CLOSE_DELAY_MS + "ms 后关闭");
                        return;
                    }

                    // FORGE：阻断原方法，按"真实激励视频"的节奏演一遍。
                    // loaded 不是立刻发的 —— 真机上是"点按钮 → 请求 → 加载完成(约 0.5~1.5s) → 播放 10~20s → 关闭"。
                    // 之前 600ms 全走完是整个方案里最刺眼的特征，这里改成随机 10~20s。
                    // 固定时长：跳过只取决于最后那次 LJ() 回调被调用，与时长无关。
                    // 想要"看起来更像真播放"，把这三行换成 10~20s 的随机版本即可。
                    final long loadDelay = SkipMode.LOAD_DELAY_MS;
                    final long playMs    = SkipMode.PLAY_MS;
                    final long closeGap  = SkipMode.CLOSE_GAP_MS;
                    param.setResult(null);
                    h.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            boolean a = AdReflect.emit(adObj, "loaded", new JSONObject());
                            Logx.i(label + " forged loaded=" + a);
                        }
                    }, loadDelay);
                    h.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            boolean b0 = AdReflect.emit(adObj, "close", buildPayload(0));
                            Logx.i(label + " forged close0=" + b0);
                        }
                    }, loadDelay + playMs);
                    h.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            boolean b1 = AdReflect.emit(adObj, "close", buildPayload(1));
                            boolean c = AdReflect.success(callback);
                            Logx.i(label + " forged close1=" + b1 + " cb=" + c);
                        }
                    }, loadDelay + playMs + closeGap);
                } catch (Throwable t) {
                    Logx.e(label + " body failed", t);
                }
            }
        };

        // 只挂"看起来就是展示入口"的方法：2~3 参、都不是基本类型、第二个参数有 LJ() 回调。
        // 41.6.0 实测：小游戏 6 个、小程序 3 个，共 9 个。
        int n = 0;
        for (Method m : cls.getDeclaredMethods()) {
            Class<?>[] ps = m.getParameterTypes();
            if (ps.length < 2 || ps.length > 3) continue;
            if (ps[0].isPrimitive() || ps[1].isPrimitive()) continue;
            if (!hasMethodNamed(ps[1], "LJ")) continue;
            try {
                XposedBridge.hookMethod(m, cb);
                n++;
            } catch (Throwable t) {
                Logx.d("hookMethod failed: " + m + " : " + t);
            }
        }
        if (n == 0) {
            Logx.w(label + ": 形状筛选没命中，降级为挂全部方法");
            n = HookUtil.hookEveryMethod(cls, cb);
        }
        Logx.i(label + ": 按形状挂上 " + n + " 个展示入口");
        return n;
    }

    private static boolean hasMethodNamed(Class<?> c, String name) {
        try {
            for (Method m : c.getMethods()) {
                if (name.equals(m.getName())) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static JSONObject buildPayload(int count) {
        JSONObject o = new JSONObject();
        try {
            o.put("count", count);
        } catch (Throwable ignored) {}
        return o;
    }
}
