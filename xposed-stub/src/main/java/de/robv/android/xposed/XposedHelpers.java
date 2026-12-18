package de.robv.android.xposed;

/** 桩：签名与官方 api-82 一致，仅编译期使用。 */
public final class XposedHelpers {

    private XposedHelpers() {}

    public static Class<?> findClass(String className, ClassLoader classLoader) {
        throw new RuntimeException("stub");
    }

    public static Class<?> findClassIfExists(String className, ClassLoader classLoader) {
        throw new RuntimeException("stub");
    }

    public static XC_MethodHook.Unhook findAndHookMethod(Class<?> clazz, String methodName, Object... parameterTypesAndCallback) {
        throw new RuntimeException("stub");
    }

    public static Object getObjectField(Object obj, String fieldName) {
        throw new RuntimeException("stub");
    }

    public static void setObjectField(Object obj, String fieldName, Object value) {
        throw new RuntimeException("stub");
    }

    public static int getIntField(Object obj, String fieldName) {
        throw new RuntimeException("stub");
    }

    public static long getLongField(Object obj, String fieldName) {
        throw new RuntimeException("stub");
    }

    public static boolean getBooleanField(Object obj, String fieldName) {
        throw new RuntimeException("stub");
    }

    public static Object callMethod(Object obj, String methodName, Object... args) {
        throw new RuntimeException("stub");
    }

    public static Object newInstance(Class<?> clazz, Object... args) {
        throw new RuntimeException("stub");
    }
}
