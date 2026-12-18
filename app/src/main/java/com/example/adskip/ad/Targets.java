package com.example.adskip.ad;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 41.6.0（versionCode 410601）实测清单。
 *
 * 全部结论来自对抖音 41.6.0 的 54 个 dex（580,410 个类）直接扫描，不是猜的：
 *   目标类都在 classes37.dex（广告 SDK / 小程序广告管理层），广告对象在 classes8.dex。
 *
 * 与 FuckMiniappAD 1.0 的假设相比，41.6.0 有五处变化（重要）：
 *   1. GameAdManagerService 的 3 参 LJJLIIIIJ 现在只有 1 个参数 → 老名字失效；
 *      现存的展示方法是 6 个 (LX/0UN0; LX/1MsO;)V 重载
 *   2. MiniAppAdManagerServiceImpl 是 3 个 (LX/0UUy; LX/0UV9;)V 重载
 *   3. BaseAd 上没有 adGsonObj 字段了，原始 JSON 走构造参数 / X/1MKo(adParser)
 *   4. 奖励 Lynx 页没有 Os0 了（现在只有 lJ(IJ)/kJ()/close()）
 *   5. JSON key "isEnded" 在整个 41.6.0 里已不存在 → T5 的 payload 必须重新观察
 *
 * 好消息：状态字段 LIZIZ、发事件方法 LIZIZ/LIZJ(String,JSONObject)、成功回调 LJ() 都还在，
 * 所以 T5 的思路不变，只是不能再用"写死的方法名 + isEnded"。
 */
public final class Targets {

    private Targets() {}

    /* ============ 已验证存在的类（41.6.0 / 410601） ============ */

    /** 广告能力/工厂类：createMiniAppAdManager / createVideoPatchAdManager / createDrawAdManager */
    public static final String[] CLS_CAPABILITY = {
            "com.tt.miniapphost.ad.AbsBdpAdDependService"
    };

    /** 小游戏广告管理器：6 个 (LX/0UN0; LX/1MsO;)V 展示重载 */
    public static final String[] CLS_GAME_AD_MANAGER = {
            "com.minigame.merge.miniapp.ad.GameAdManagerService"
    };

    /** 小程序广告管理器：3 个 (LX/0UUy; LX/0UV9;)V 展示重载 */
    public static final String[] CLS_MINIAPP_AD_MANAGER = {
            "com.tt.miniapphost.ad.manager.impl.MiniAppAdManagerServiceImpl"
    };

    /** 小游戏广告对象：LIZIZ:String 状态字段 + LIZIZ(String,JSONObject) 发事件 */
    public static final String[] CLS_GAME_AD_OBJ = {
            "X.0UN0"
    };

    /** 小程序广告对象：LIZIZ:String 状态字段 + LIZJ(String,JSONObject) 发事件 */
    public static final String[] CLS_MINIAPP_AD_OBJ = {
            "X.0UUy"
    };

    /** 激励视频广告模型：字段 adParser:LX/1MKo;，构造器 (Lcom/google/gson/JsonObject;)V */
    public static final String[] CLS_BASE_AD = {
            "com.ss.android.excitingvideo.model.BaseAd"
    };

    /** 广告解析器：持有 rawAdModel / dynamicAdModel / oneStopAdModel */
    public static final String[] CLS_AD_PARSER = {
            "X.1MKo"
    };

    /** 奖励 Lynx 页（41.6.0 已无 Os0(int,int,int)） */
    public static final String[] CLS_REWARD_LYNX = {
            "com.bytedance.android.ad.reward.dynamicad.AbsRewardLynxFragment"
    };

    /* ============ 字段 / 方法名（反射用） ============ */

    /** 广告对象上的状态字符串字段：show / close / ... */
    public static final String FIELD_STATE = "LIZIZ";

    /** 发状态事件的方法名候选：小游戏 LIZIZ，小程序 LIZJ */
    public static final String[] METHOD_EMIT = {"LIZIZ", "LIZJ"};

    /** 成功回调方法名：小程序 X/0UV9.LJ() 无参；小游戏 X/1MsO.LJ(Object) 一参 */
    public static final String METHOD_SUCCESS = "LJ";

    /** 失败回调 */
    public static final String METHOD_ERROR = "onError";

    /** 激励时长字段（41.6.0 仍存在） */
    public static final String FIELD_INSPIRE = "effective_inspire_time";
    public static final String FIELD_INSPIRE_MAX = "inspire_time_max";

    /* ============ 广告位常量（41.6.0 仍存在，可作过滤） ============ */

    public static final String[] ALL_SLOTS = {
            "APP_EXCITING_VIDEO", "APP_INTERSTITIAL", "APP_DRAW_AD", "APP_FLOW_AD",
            "APP_FLOW_AD_FORCE", "APP_OPEN_SCREEN", "APP_VIDEO_PATCH_AD_PRE",
            "APP_VIDEO_PATCH_AD_POST", "APP_BANNER", "APP_FEED",
            "GAME_INTERSTITIAL", "GAME_BANNER"
    };

    /** 激励型：不能走"关能力"，否则连奖励一起没了 */
    private static final Set<String> INCENTIVE = new HashSet<String>(Arrays.asList(
            "APP_EXCITING_VIDEO"
    ));

    /** 展示型：关掉只有好处 */
    private static final Set<String> DISPLAY = new HashSet<String>(Arrays.asList(
            "APP_BANNER", "APP_FEED", "APP_OPEN_SCREEN", "APP_INTERSTITIAL",
            "APP_FLOW_AD", "APP_FLOW_AD_FORCE", "APP_VIDEO_PATCH_AD_PRE",
            "APP_VIDEO_PATCH_AD_POST", "APP_DRAW_AD", "GAME_BANNER"
    ));

    public static boolean isDisplaySlot(String slot) {
        return slot != null && DISPLAY.contains(slot);
    }

    public static boolean isIncentiveSlot(String slot) {
        return slot != null && INCENTIVE.contains(slot);
    }

    /* ============ 探测 ============ */

    public static void probe(ClassLoader cl) {
        logProbe(cl, "capability", CLS_CAPABILITY);
        logProbe(cl, "game_mgr", CLS_GAME_AD_MANAGER);
        logProbe(cl, "miniapp_mgr", CLS_MINIAPP_AD_MANAGER);
        logProbe(cl, "game_ad_obj", CLS_GAME_AD_OBJ);
        logProbe(cl, "miniapp_ad_obj", CLS_MINIAPP_AD_OBJ);
        logProbe(cl, "base_ad", CLS_BASE_AD);
        logProbe(cl, "ad_parser", CLS_AD_PARSER);
        logProbe(cl, "reward_lynx", CLS_REWARD_LYNX);
    }

    private static void logProbe(ClassLoader cl, String tag, String[] names) {
        for (String n : names) {
            boolean found;
            try {
                found = de.robv.android.xposed.XposedHelpers.findClassIfExists(n, cl) != null;
            } catch (Throwable t) {
                found = false;
            }
            com.example.adskip.core.Logx.i("[probe] " + tag + " " + n + " -> " + (found ? "FOUND" : "missing"));
        }
    }
}
