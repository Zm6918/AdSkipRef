package de.robv.android.xposed;

/** 桩：签名与官方 api-82 一致，仅编译期使用。 */
public interface IXposedHookZygoteInit {

    void initZygote(StartupParam startupParam) throws Throwable;

    final class StartupParam {
        public String modulePath;
        public boolean startsSystemServer;
    }
}
