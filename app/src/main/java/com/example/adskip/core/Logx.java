package com.example.adskip.core;

import android.util.Log;

import de.robv.android.xposed.XposedBridge;

/**
 * 结构化日志，双通道：
 *   1) android.util.Log  → logcat（TAG = AdSkipRef），配合 adb / Logcat 工具看
 *   2) XposedBridge.log  → LSPosed 模块日志（LSPosed 管理器里直接能看，不用 root 工具）
 *
 * 为什么要双写：LSPosed 的"模块日志"只收 XposedBridge.log，
 * 只写 android.util.Log 的话，在 LSPosed 里永远看不到任何输出 —— 会被误判成"模块没工作"。
 */
public final class Logx {

    public static final String TAG = "AdSkipRef";

    /** 发布时置 false，只保留关键节点日志 */
    public static volatile boolean verbose = com.example.adskip.BuildFlags.VERBOSE;

    private Logx() {}

    public static void i(String msg) {
        try { Log.i(TAG, msg); } catch (Throwable ignored) {}
        x("I/" + msg);
    }

    public static void d(String msg) {
        if (!verbose) return;
        try { Log.d(TAG, msg); } catch (Throwable ignored) {}
        x("D/" + msg);
    }

    public static void w(String msg) {
        try { Log.w(TAG, msg); } catch (Throwable ignored) {}
        x("W/" + msg);
    }

    public static void e(String msg, Throwable t) {
        try { Log.e(TAG, msg, t); } catch (Throwable ignored) {}
        x("E/" + msg);
        if (t != null) {
            try { XposedBridge.log(t); } catch (Throwable ignored) {}
        }
    }

    private static void x(String msg) {
        try { XposedBridge.log(TAG + ": " + msg); } catch (Throwable ignored) {}
    }
}
