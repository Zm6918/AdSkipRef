package com.example.adskip;

import android.content.Context;

import com.example.adskip.SkipMode;
import com.example.adskip.ad.CapabilityGate;
import com.example.adskip.ad.DataPatcher;
import com.example.adskip.ad.RequestBlocker;
import com.example.adskip.ad.StateForger;
import com.example.adskip.ad.Targets;
import com.example.adskip.core.HookUtil;
import com.example.adskip.core.HostVersion;
import com.example.adskip.core.Logx;

/**
 * 安装器：决定"装哪些、能不能改行为"。
 *
 * 三档模式（这是比 Dyvv 的硬白名单、FuckMiniappAD 的静默反射都更好用的地方）：
 *   VERIFIED —— 版本已验证，钩子生效，真的改行为
 *   PROBE    —— 版本未验证，钩子照装但只写日志、不改行为（等于只读探针）
 *   DISABLED —— 已知会崩的版本，一律不装
 */
public final class HookInstaller {

    private HookInstaller() {}

    public static void install(ClassLoader cl, Context ctx, int versionCode, int updateCode, String process) {
        HostVersion.Mode mode = HostVersion.mode(updateCode, versionCode);
        Logx.i("host versionCode=" + versionCode + " UPDATE_VERSION_CODE=" + updateCode
                + " mode=" + mode + " process=" + process);

        if (mode == HostVersion.Mode.DISABLED) {
            Logx.i("version disabled, nothing installed");
            return;
        }

        boolean active = (mode == HostVersion.Mode.VERIFIED || mode == HostVersion.Mode.COMPAT);

        // 未知版本（COMPAT）也先把"类在不在"打出来 —— 换抖音版本时这几行就是第一手诊断
        if (!active || mode == HostVersion.Mode.COMPAT) {
            Targets.probe(cl);
        }

        // 按档位只装"最少够用"的那一组：不用的模块连钩子都不挂，暴露面最小。
        int gate = 0, patch = 0, forge = 0, block = 0;
        switch (SkipMode.LEVEL) {
            case OFF:
                forge = StateForger.install(cl, active);          // 纯只读观测
                break;
            case SILENT:
                gate = CapabilityGate.install(cl, active);        // 只关 4 个工厂
                break;
            case FLASH:
                forge = StateForger.install(cl, active);          // 只挂展示入口
                block = RequestBlocker.install(cl, active);
                break;
            case FORGE:
                // 只挂展示入口这一组。DataPatcher / RequestBlocker 一律不装 ——
                // 它们每个都是一组额外 hook，41.6.0 上还大多失效，纯粹在放大暴露面。
                gate = 0;    // 必须留着广告能力，否则没有 show 可拦
                forge = StateForger.install(cl, active);
                break;
        }
        Logx.i("skip mode = " + SkipMode.LEVEL);

        Logx.i("=== install summary === "
                + "active=" + active
                + " L1_gate=" + gate
                + " T1T2T3_patch=" + patch
                + " T5_forge=" + forge
                + " L2_block=" + block
                + " | " + HookUtil.summary());
    }
}
