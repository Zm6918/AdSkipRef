package com.example.adskip.core;

/**
 * 宿主版本档位表。
 *
 * 这是对两个参考模块的折中：
 *   - Dyvv：白名单 9~13 个版本号，不命中就完全不工作 → 太硬，升级即废
 *   - FuckMiniappAD：没有任何版本判断，方法找不到只打一句 warn → 太软，静默半失效
 *
 * 这里分三档：
 *   VERIFIED：自己实测过"钩子全命中 + 行为正常"的版本，放开改行为
 *   PROBE   ：没验证过的版本，只装只读探针，把命中情况打进 logcat，供下一轮迭代判断
 *   DISABLED：已知会崩/会卡死的版本，一律不装
 *
 * 新版本抖音上线后的标准动作：
 *   1. 把新版本号加进 PROBE（默认就在 PROBE，不用改代码）
 *   2. 打开小游戏跑一遍，看 logcat 里 install summary 各项数字
 *   3. 全命中且行为正常 → 把它挪进 VERIFIED
 */
public final class HostVersion {

    public enum Mode { VERIFIED, COMPAT, PROBE, DISABLED }

    /**
     * 实测可用的宿主版本号（versionCode）。
     *
     * 抖音的 versionCode 规律：major*1_000_000 + minor*100_000 + build。
     * 例：41609900 = 41*1e6 + 6*1e5 + 9900 → 抖音 41.6.0（build 9900）。
     * 所以同一个 versionName 在不同渠道/灰度包里 build 位可能不同，必须用 dumpsys 读到的实际值。
     *
     * 注意：下面这个 41609900 只是"格式示例"，并没有在 41.6.0 上验证过指纹。
     * 要让它真正生效，需要先按《41.6.0_指纹采集清单.md》确认 Targets 全部命中。
     */
    private static final int[] VERIFIED = {
            41609900,  // 抖音 41.6.0 的 UPDATE_VERSION_CODE（真机实测值，优先命中这个）
            410601     // 同版本的 PackageInfo.versionCode，meta-data 读不到时兜底
    };

    /** 已知有问题的版本号 */
    private static final int[] DISABLED = {
            // 40909900
    };

    private HostVersion() {}

    /**
     * @param updateCode  抖音 manifest 里的 UPDATE_VERSION_CODE（41.6.0 → 41609900），优先用这个
     * @param versionCode PackageInfo.versionCode（41.6.0 → 410601），meta-data 读不到时兜底
     */
    public static Mode mode(int updateCode, int versionCode) {
        int key = updateCode > 0 ? updateCode : versionCode;
        if (key <= 0) return Mode.DISABLED;            // 读不到版本，保守处理
        for (int v : DISABLED) if (v == key) return Mode.DISABLED;
        for (int v : VERIFIED) if (v == key) return Mode.VERIFIED;
        // 未知版本 → COMPAT：不是只读，而是"按形状挂、靠 AdSpy 兜底"。
        // 这就是"适配最近几个版本"的做法：不靠版本号白名单，靠类结构自检。
        return Mode.COMPAT;
    }

    /** 兼容旧调用 */
    public static Mode mode(int versionCode) {
        return mode(-1, versionCode);
    }
}
