package dev.novacain.arc.audioemoji;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.util.Log;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Objects;
import java.util.Set;

/**
 * Entry point for {@code dev.novacain.arc.audio-emoji}.
 * Unlocks Pixel Audio Emoji (Sonic) in Google Phone by overriding the
 * directboot Phenotype flag reader for the Sonic feature flags and
 * guarding the Sonic key lookup against null static-init entries.
 */
public final class AudioEmojiPlugin implements ArcPlugin {
    private static final String TAG = "ArcAudioEmoji";
    private static final String DIALER_PACKAGE = "com.google.android.dialer";
    private static final String DIRECTBOOT_NAMESPACE = "com.google.android.dialer.directboot";

    private static final String FLAG_SONIC_ENABLED = "45408594";
    private static final String FLAG_SONIC_GATE_2 = "45711086";
    private static final String FLAG_SEASONAL_EMOJIS = "45887382";
    private static final String PREF_SEASONAL_EMOJIS = "seasonal_emojis";

    private volatile boolean seasonalEnabled = true;
    private volatile boolean prefsWarned = false;
    private volatile boolean keyLookupWarned = false;

    @Override
    public void install(ArcContext context) {
        if (!DIALER_PACKAGE.equals(context.getHostPackage())) {
            return;
        }

        Context hostContext = context.getHostContext();
        ClassLoader classLoader = context.getHostClassLoader();
        if (hostContext == null || classLoader == null) {
            Log.w(TAG, "Host context or classLoader unavailable; skipping Audio Emoji hook");
            return;
        }

        seasonalEnabled = readSeasonalPref(context.getPrefs());

        try {
            PackageManager pm = hostContext.getPackageManager();
            PackageInfo pkgInfo = pm.getPackageInfo(
                    DIALER_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
            );
            String apkPath = hostContext.getApplicationInfo().sourceDir;
            long versionCode = pkgInfo.getLongVersionCode();
            long lastUpdateTime = pkgInfo.lastUpdateTime;

            SonicHookTarget target = SonicTargetCache.resolve(
                    hostContext,
                    apkPath,
                    versionCode,
                    lastUpdateTime,
                    classLoader
            );
            if (target == null) {
                Log.w(TAG, "Could not resolve Sonic Phenotype target for Dialer v" + versionCode);
                return;
            }

            Class<?> holderClass = classLoader.loadClass(target.holderClassName);
            Field trueField = holderClass.getField(target.trueFieldName);
            trueField.setAccessible(true);
            final Object trueHolder = trueField.get(null);
            if (trueHolder == null) {
                Log.w(TAG, "FlagValueHolder TRUE instance was null for " + target.holderClassName);
                return;
            }

            Class<?> readerClass = classLoader.loadClass(target.readerClassName);
            Method readerMethod = readerClass.getDeclaredMethod(
                    target.readerMethodName,
                    String.class,
                    String.class
            );
            readerMethod.setAccessible(true);

            XposedBridge.hookMethod(readerMethod, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object[] args = param.args;
                        if (args == null || args.length < 2) return;
                        if (!DIRECTBOOT_NAMESPACE.equals(args[0])) return;
                        if (!(args[1] instanceof String flagId)) return;

                        if (FLAG_SONIC_ENABLED.equals(flagId) || FLAG_SONIC_GATE_2.equals(flagId)) {
                            param.setResult(trueHolder);
                        } else if (FLAG_SEASONAL_EMOJIS.equals(flagId) && seasonalEnabled) {
                            param.setResult(trueHolder);
                        }
                    } catch (Throwable t) {
                        Log.w(TAG, "Error in Sonic Phenotype hook", t);
                    }
                }
            });

            installKeyLookupGuard(classLoader, target);

            Log.i(TAG, "Bound Audio Emoji hook on Dialer v" + versionCode
                    + " -> " + target.readerClassName + "#" + target.readerMethodName
                    + (target.hasKeyLookup()
                    ? ", keyLookup=" + target.keyLookupClassName + "#" + target.keyLookupMethodName
                    : ""));
        } catch (Throwable t) {
            Log.w(TAG, "Failed to install Audio Emoji hook", t);
        }
    }

    private void installKeyLookupGuard(ClassLoader classLoader, SonicHookTarget target) {
        if (!target.hasKeyLookup()) {
            return;
        }
        try {
            Class<?> lookupClass = classLoader.loadClass(target.keyLookupClassName);
            Method lookupMethod = lookupClass.getDeclaredMethod(
                    target.keyLookupMethodName,
                    String.class
            );
            lookupMethod.setAccessible(true);

            Class<?> returnClass = classLoader.loadClass(target.keyReturnClassName);
            final Object emptyOptional = returnClass.getMethod("empty").invoke(null);
            final Method ofNullableMethod = returnClass.getMethod("ofNullable", Object.class);

            Class<?> sealedClass = classLoader.loadClass(target.keySealedClassName);
            Class<?> baseClass = classLoader.loadClass(target.keyBaseClassName);
            final Field staticSetField = findStaticSetField(sealedClass);
            final Field keyStringField = findInstanceStringField(baseClass);

            XposedBridge.hookMethod(lookupMethod, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (staticSetField == null || keyStringField == null) {
                        return;
                    }
                    try {
                        Object rawSet = staticSetField.get(null);
                        if (!(rawSet instanceof Set<?> keys)) {
                            return;
                        }
                        Object requestedKey = (param.args != null && param.args.length > 0)
                                ? param.args[0]
                                : null;
                        for (Object elem : keys) {
                            if (elem == null) {
                                continue;
                            }
                            Object elemKey = keyStringField.get(elem);
                            if (Objects.equals(elemKey, requestedKey)) {
                                param.setResult(ofNullableMethod.invoke(null, elem));
                                return;
                            }
                        }
                        param.setResult(emptyOptional);
                    } catch (Throwable t) {
                        logKeyLookupWarningOnce(t);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Throwable throwable = param.getThrowable();
                    if (throwable != null) {
                        logKeyLookupWarningOnce(throwable);
                        param.setThrowable(null);
                        param.setResult(emptyOptional);
                    }
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "Could not install Sonic key lookup guard", t);
        }
    }

    private void logKeyLookupWarningOnce(Throwable t) {
        if (!keyLookupWarned) {
            keyLookupWarned = true;
            Log.w(TAG, "Guarded Sonic key lookup NPE/error", t);
        }
    }

    private static Field findStaticSetField(Class<?> cls) {
        for (Field f : cls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) && Set.class.isAssignableFrom(f.getType())) {
                f.setAccessible(true);
                return f;
            }
        }
        return null;
    }

    private static Field findInstanceStringField(Class<?> cls) {
        for (Field f : cls.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                f.setAccessible(true);
                return f;
            }
        }
        return null;
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (key == null || PREF_SEASONAL_EMOJIS.equals(key)) {
            seasonalEnabled = readSeasonalPref(prefs);
        }
    }

    private boolean readSeasonalPref(PluginPrefs prefs) {
        if (prefs == null) return true;
        try {
            return prefs.getBoolean(PREF_SEASONAL_EMOJIS, true);
        } catch (Throwable t) {
            if (!prefsWarned) {
                prefsWarned = true;
                Log.w(TAG, "Could not read seasonal_emojis pref; defaulting to true", t);
            }
            return true;
        }
    }
}
