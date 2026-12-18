package com.example.adskip;

/** release 包：同样立即跳过，但日志收敛、探针关闭。 */
public final class BuildFlags {
    public static final boolean INSTANT = true;
    public static final boolean VERBOSE = false;
    private BuildFlags() {}
}
