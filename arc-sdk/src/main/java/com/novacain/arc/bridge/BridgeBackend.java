package com.novacain.arc.bridge;

import java.lang.reflect.Member;
import java.util.Set;

/**
 * Internal SPI implemented by :app using the host Xposed API.
 * Plugins must NEVER depend on this interface directly; they use XposedBridge/XposedHelpers.
 */
public interface BridgeBackend {
    XC_MethodHook.Unhook hookMethod(Member hookMethod, XC_MethodHook callback);

    Set<XC_MethodHook.Unhook> hookAllMethods(Class<?> hookClass, String methodName, XC_MethodHook callback);

    Set<XC_MethodHook.Unhook> hookAllConstructors(Class<?> hookClass, XC_MethodHook callback);

    Object invokeOriginalMethod(Member method, Object thisObject, Object[] args) throws Throwable;

    void log(String message);

    void log(Throwable throwable);
}
