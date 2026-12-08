package com.novacain.arc.bridge;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.Set;

/**
 * XposedBridge ABI exposed to `.arc` plugins via :arc-sdk.
 */
public final class XposedBridge {
    private XposedBridge() {}

    public static XC_MethodHook.Unhook hookMethod(Member hookMethod, XC_MethodHook callback) {
        return BridgeRegistry.requireBackend().hookMethod(hookMethod, callback);
    }

    public static Set<XC_MethodHook.Unhook> hookAllMethods(Class<?> hookClass, String methodName, XC_MethodHook callback) {
        return BridgeRegistry.requireBackend().hookAllMethods(hookClass, methodName, callback);
    }

    public static Set<XC_MethodHook.Unhook> hookAllConstructors(Class<?> hookClass, XC_MethodHook callback) {
        return BridgeRegistry.requireBackend().hookAllConstructors(hookClass, callback);
    }

    public static Object invokeOriginalMethod(Member method, Object thisObject, Object[] args) throws Throwable {
        BridgeBackend backend = BridgeRegistry.getBackend();
        if (backend != null) {
            return backend.invokeOriginalMethod(method, thisObject, args);
        }
        if (method instanceof Method m) {
            m.setAccessible(true);
            try {
                return m.invoke(thisObject, args);
            } catch (InvocationTargetException e) {
                throw e.getCause() != null ? e.getCause() : e;
            }
        }
        throw new IllegalStateException("invokeOriginalMethod requires initialized backend for non-Method members");
    }

    public static void log(String message) {
        String body = message == null ? "" : message;
        for (String prefix : new String[]{"arc: ", "darc: ", "derealization: ", "ntweaker: "}) {
            if (body.startsWith(prefix)) {
                body = body.substring(prefix.length());
                break;
            }
        }
        BridgeBackend backend = BridgeRegistry.getBackend();
        if (backend != null) {
            backend.log("arc: " + body);
        } else {
            System.out.println("arc: " + body);
        }
    }

    public static void log(Throwable throwable) {
        BridgeBackend backend = BridgeRegistry.getBackend();
        if (backend != null) {
            backend.log(throwable);
        } else if (throwable != null) {
            throwable.printStackTrace(System.err);
        }
    }
}
