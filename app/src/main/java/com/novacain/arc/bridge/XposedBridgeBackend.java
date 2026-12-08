package com.novacain.arc.bridge;

import java.lang.reflect.Member;
import java.util.HashSet;
import java.util.Set;

/**
 * Connects :arc-sdk's BridgeRegistry to the host Xposed API (Vector/LSPosed).
 */
public final class XposedBridgeBackend implements BridgeBackend {
    private static final XposedBridgeBackend INSTANCE = new XposedBridgeBackend();

    public static void install() {
        BridgeRegistry.installIfAbsent(INSTANCE);
    }

    private static de.robv.android.xposed.XC_MethodHook wrap(XC_MethodHook callback) {
        return new de.robv.android.xposed.XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam platform) throws Throwable {
                XC_MethodHook.MethodHookParam param = new XC_MethodHook.MethodHookParam(
                        platform.method, platform.thisObject, platform.args);
                callback.dispatchBefore(param);
                if (param.returnEarly) {
                    if (param.hasThrowable()) {
                        platform.setThrowable(param.getThrowable());
                    } else {
                        platform.setResult(param.getResult());
                    }
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam platform) throws Throwable {
                XC_MethodHook.MethodHookParam param = new XC_MethodHook.MethodHookParam(
                        platform.method, platform.thisObject, platform.args);
                if (platform.hasThrowable()) {
                    param.setThrowable(platform.getThrowable());
                } else {
                    param.setResult(platform.getResult());
                }
                param.returnEarly = false;
                callback.dispatchAfter(param);
                if (param.returnEarly) {
                    if (param.hasThrowable()) {
                        platform.setThrowable(param.getThrowable());
                    } else {
                        platform.setResult(param.getResult());
                    }
                }
            }
        };
    }

    private static XC_MethodHook.Unhook wrapUnhook(
            de.robv.android.xposed.XC_MethodHook.Unhook platformUnhook,
            XC_MethodHook callback) {
        return new XC_MethodHook.Unhook() {
            @Override
            public Member getHookedMethod() {
                return platformUnhook.getHookedMethod();
            }

            @Override
            public XC_MethodHook getCallback() {
                return callback;
            }

            @Override
            public void unhook() {
                platformUnhook.unhook();
            }
        };
    }

    @Override
    public XC_MethodHook.Unhook hookMethod(Member hookMethod, XC_MethodHook callback) {
        return wrapUnhook(de.robv.android.xposed.XposedBridge.hookMethod(hookMethod, wrap(callback)), callback);
    }

    @Override
    public Set<XC_MethodHook.Unhook> hookAllMethods(Class<?> hookClass, String methodName, XC_MethodHook callback) {
        Set<de.robv.android.xposed.XC_MethodHook.Unhook> raw =
                de.robv.android.xposed.XposedBridge.hookAllMethods(hookClass, methodName, wrap(callback));
        Set<XC_MethodHook.Unhook> out = new HashSet<>(raw.size());
        for (de.robv.android.xposed.XC_MethodHook.Unhook item : raw) {
            out.add(wrapUnhook(item, callback));
        }
        return out;
    }

    @Override
    public Set<XC_MethodHook.Unhook> hookAllConstructors(Class<?> hookClass, XC_MethodHook callback) {
        Set<de.robv.android.xposed.XC_MethodHook.Unhook> raw =
                de.robv.android.xposed.XposedBridge.hookAllConstructors(hookClass, wrap(callback));
        Set<XC_MethodHook.Unhook> out = new HashSet<>(raw.size());
        for (de.robv.android.xposed.XC_MethodHook.Unhook item : raw) {
            out.add(wrapUnhook(item, callback));
        }
        return out;
    }

    @Override
    public Object invokeOriginalMethod(Member method, Object thisObject, Object[] args) throws Throwable {
        return de.robv.android.xposed.XposedBridge.invokeOriginalMethod(method, thisObject, args);
    }

    @Override
    public void log(String message) {
        de.robv.android.xposed.XposedBridge.log(message);
    }

    @Override
    public void log(Throwable throwable) {
        de.robv.android.xposed.XposedBridge.log(throwable);
    }
}
