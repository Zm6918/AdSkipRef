package de.robv.android.xposed.callbacks;

/** 桩：只保留本项目用到的字段，签名与官方 api-82 一致。 */
public abstract class XC_LoadPackage {

    public static final class LoadPackageParam {
        public String packageName;
        public String processName;
        public ClassLoader classLoader;
        public boolean isFirstApplication;
    }
}
