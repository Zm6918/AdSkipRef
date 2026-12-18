package com.example.adskip;

import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.IXposedHookZygoteInit;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

import com.example.adskip.core.HookUtil;
import com.example.adskip.core.KillSwitch;
import com.example.adskip.core.Logx;

/**
 * 模块入口。
 *
 * 设计要点（对比两个参考模块）：
 * 1) 不像 FuckMiniappAD 那样在 handleLoadPackage 里直接装全部钩子 —— 那时还没有 Context，
 *    拿不到宿主版本号，只能"盲装"。这里改成先在 Instrumentation.callApplicationOnCreate
 *    上挂一个一次性 bootstrap，拿到版本号再按版本档位决定装什么（Dyvv 的双注入点思路，简化版）。
 * 2) 进程白名单：主进程 + :minigame 都要进，小游戏侧的广告逻辑常跑在子进程里。
 * 3) 全程 try/catch：模块异常绝不能抛回宿主，否则整机抖音崩。
 */
public class ModuleEntry implements IXposedHookZygoteInit, IXposedHookLoadPackage {

    public static final String HOST_PKG = "com.ss.android.ugc.aweme";

    /** 模块自身 apk 路径，YukiHookAPI/HookUtil 需要时可用 */
    public static String modulePath;

    private static volatile boolean bootstrapped = false;

    @Override
    public void initZygote(StartupParam startupParam) {
        if (startupParam == null) return;
        modulePath = startupParam.modulePath;
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpp) {
        if (lpp == null || lpp.packageName == null) return;
        // 进任何被注入的进程都先留一行：这是"模块到底有没有被加载"的第一手证据
        Logx.i("[enter] " + lpp.packageName + "/" + lpp.processName);
        if (!HOST_PKG.equals(lpp.packageName)) return;

        String proc = lpp.processName == null ? "" : lpp.processName;
        if (!isRelatedProcess(proc)) return;

        if (KillSwitch.isOff()) {
            Logx.i("kill switch detected, skip process=" + proc);
            return;
        }

        try {
            XposedHelpers.findAndHookMethod(
                    Instrumentation.class, "callApplicationOnCreate", Application.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (bootstrapped) return;   // 防重入：多 Application 实例 / 多进程回调
                            bootstrapped = true;
                            try {
                                Application app = (Application) param.args[0];
                                int[] v = readVersions(app);
                                HookUtil.processName = proc;
                                HookInstaller.install(app.getClassLoader(), app, v[0], v[1], proc);
                            } catch (Throwable t) {
                                Logx.e("bootstrap failed", t);
                            }
                        }
                    });
            Logx.i("bootstrap hook installed on process=" + proc);
        } catch (Throwable t) {
            Logx.e("hook Instrumentation failed", t);
        }
    }

    /**
     * 41.6.0 实测：小游戏/小程序不在固定的 ":minigame" 里，而是带序号的子进程：
     *   :minigame0 / :minigame1 / :miniappX / :sandboxed_process0
     * 所以按"包含"匹配，而不是等号匹配；同时放过 downloader、push 这类无关进程。
     */
    private static boolean isRelatedProcess(String proc) {
        if (HOST_PKG.equals(proc)) return true;
        if (!proc.startsWith(HOST_PKG + ":")) return false;
        return proc.contains(":minigame")
                || proc.contains(":miniapp")
                || proc.contains(":sandboxed_process");
    }

    /**
     * 读宿主的两套版本号，这两个不是一回事：
     *   versionCode        —— 410601（41.6.0），PackageInfo 里的标准字段
     *   UPDATE_VERSION_CODE —— 41609900（41.6.0.99.00 这种构建号），抖音自己写在 manifest meta-data 里
     *
     * 白名单/灰度判断要用后者：同一个 41.6.0 在不同渠道、灰度里 versionCode 都是 410601，
     * 但 UPDATE_VERSION_CODE 会变（41.6.0 是 41609900，41.3.0 是 41300300）。
     * Dyvv 的 VersionGate 读的就是这个 meta-data。
     */
    private static int[] readVersions(Context ctx) {
        int versionCode = -1;
        int updateCode = -1;
        try {
            PackageManager pm = ctx.getPackageManager();
            PackageInfo pi = pm.getPackageInfo(HOST_PKG, 0);
            versionCode = pi.versionCode;
            ApplicationInfo ai = pm.getApplicationInfo(HOST_PKG, PackageManager.GET_META_DATA);
            if (ai != null && ai.metaData != null) {
                updateCode = ai.metaData.getInt("UPDATE_VERSION_CODE", -1);
            }
        } catch (Throwable t) {
            Logx.w("read versions failed: " + t);
        }
        return new int[]{versionCode, updateCode};
    }
}
