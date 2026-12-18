package de.robv.android.xposed;

import java.lang.reflect.Member;
import java.util.Set;

/** 桩：签名与官方 api-82 一致，方法体一律抛错（编译期占位，运行期由 LSPosed 提供真实现）。 */
public final class XposedBridge {

    private XposedBridge() {}

    public static void log(String text) { throw new RuntimeException("stub"); }

    public static void log(Throwable t) { throw new RuntimeException("stub"); }

    public static Set<XC_MethodHook.Unhook> hookAllMethods(Class<?> hookClass, String methodName, XC_MethodHook callback) {
        throw new RuntimeException("stub");
    }

    public static Set<XC_MethodHook.Unhook> hookAllConstructors(Class<?> hookClass, XC_MethodHook callback) {
        throw new RuntimeException("stub");
    }

    public static XC_MethodHook.Unhook hookMethod(Member hookMethod, XC_MethodHook callback) {
        throw new RuntimeException("stub");
    }
}
