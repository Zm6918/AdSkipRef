package com.example.adskip;

/**
 * 【唯一的开关】整台手机只改这一行，下面四个模块全部跟随。
 *
 * OFF    —— 只读。挂钩子只为写日志，不改任何返回值。广告照常播放，行为与未安装一致。
 * SILENT —— 广告不出现。让容器认为"本设备无广告能力"，广告请求根本不会发出。
 *           不产生任何虚假曝光、不发任何伪造事件。代价："看广告得奖励"入口同时消失。
 * FLASH  —— 广告闪一下就被关掉。不阻断原方法（广告真的会渲染），500ms 后主动发一次
 *           close{count:0} 让业务侧提前收起，不发完播、不给奖励。
 * FORGE  —— 伪造完播拿奖励。最高一档，仅为验证例题链路。
 *           时间轴固定：800ms 发 loaded，再 1.2s 发 close{0}，再 0.2s 发 close{1} + 成功回调。
 */
public final class SkipMode {

    public enum Level { OFF, SILENT, FLASH, FORGE }

    /** ====== 改这里 ====== */
    public static final Level LEVEL = Level.FORGE;

    /** 只挂小游戏（6 个方法）还是连小程序一起（9 个）。只测小游戏就用 GAME_ONLY。 */
    public enum Scope { GAME_ONLY, GAME_AND_MINIAPP }
    public static final Scope SCOPE = Scope.GAME_ONLY;

    /**
     * 观测探针。debug 包自动打开，release 自动关闭。
     * 注意：探针只读，打开它不影响跳过功能，只是多挂 1~2 个方法。
     */
    public static final boolean SPY = BuildFlags.VERBOSE;

    /**
     * true = 立即跳过（v5 式）：收到 show 后同步把 loaded / close0 / close1 / 回调 一次发完，0 延迟。
     * false = 按 800ms / 1.2s / 0.2s 的节奏发。
     * debug 包 = true，release 包 = false。
     */
    public static final boolean INSTANT = BuildFlags.INSTANT;

    /**
     * FORGE 的两种演法：
     *   INSTANT —— 0 延迟，同步发完，广告完全不出现。回调通，但业务侧看不到播放器实例。
     *   PLAYER  —— 不阻断原方法，让广告真的创建并渲染，1.5s 后主动 close{0}、
     *              再 0.2s close{1} + 回调。播放器实例存在，进度/时长都有值，
     *              业务侧"看完判定"更容易通过。代价：广告会真出现 1.5 秒。
     */
    public enum ForgeMode { INSTANT, PLAYER }
    public static final ForgeMode FORGE_MODE = ForgeMode.INSTANT;

    /** PLAYER 档：广告渲染多久后主动关闭 */
    public static final long PLAYER_CLOSE_MS = 1500L;

    /**
     * 全局限流：按你的要求默认关闭（false = 每次都伪造，日志里不会再出现"限流"那行）。
     * 想恢复保护就改成 true，并把 RATE_MAX 设成 3。
     */
    public static final boolean RATE_ENABLED = false;
    public static final int  RATE_MAX        = 3;
    public static final long RATE_WINDOW_MS  = 60_000L;

    /** FORGE 的时间轴（毫秒，固定值）。跳过只依赖最后那次回调，与时长无关。 */
    public static final long LOAD_DELAY_MS = 800L;   // 点按钮 -> loaded
    public static final long PLAY_MS       = 1200L;  // loaded -> close{0}
    public static final long CLOSE_GAP_MS  = 200L;   // close{0} -> close{1} + 回调

    public static boolean off()    { return LEVEL == Level.OFF; }
    public static boolean silent() { return LEVEL == Level.SILENT; }
    public static boolean flash()  { return LEVEL == Level.FLASH; }
    public static boolean forge()  { return LEVEL == Level.FORGE; }
    public static boolean spy()    { return SPY; }
    public static boolean withMiniapp() { return SCOPE == Scope.GAME_AND_MINIAPP; }

    private SkipMode() {}
}
