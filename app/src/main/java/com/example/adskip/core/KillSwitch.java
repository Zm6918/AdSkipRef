package com.example.adskip.core;

import java.io.File;

/**
 * 一键停（kill switch）。
 *
 * 为什么用文件而不是 SharedPreferences：
 * 模块进程和宿主进程不共享 SharedPreferences，跨进程读宿主私有目录又要额外权限；
 * 一个约定路径的文件最省事，adb 一条命令就能停：
 *
 *   adb shell "su -c 'touch /data/local/tmp/adskip.off'"
 *   adb shell "su -c 'rm /data/local/tmp/adskip.off'"     # 恢复
 *
 * 重新打开抖音即可生效（模块在 bootstrap 时检查一次）。
 */
public final class KillSwitch {

    private static final String[] OFF_FILES = {
            "/data/local/tmp/adskip.off",
            "/sdcard/adskip.off",
            "/storage/emulated/0/adskip.off"
    };

    private KillSwitch() {}

    public static boolean isOff() {
        for (String path : OFF_FILES) {
            try {
                if (new File(path).exists()) return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }
}
