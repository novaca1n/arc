package dev.novacain.arc.audioemoji;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Properties;

public final class SonicTargetCache {
    private static final String TAG = "ArcAudioEmoji";
    private static final String CACHE_FILE_NAME = "arc_audioemoji_target.properties";
    private static final String CACHE_SCHEMA_VALUE = "2";

    private static final String KEY_CACHE_SCHEMA = "cacheSchema";
    private static final String KEY_VERSION_CODE = "versionCode";
    private static final String KEY_LAST_UPDATE_TIME = "lastUpdateTime";
    private static final String KEY_READER_CLASS = "readerClassName";
    private static final String KEY_READER_METHOD = "readerMethodName";
    private static final String KEY_HOLDER_CLASS = "holderClassName";
    private static final String KEY_TRUE_FIELD = "trueFieldName";

    private static final String KEY_LOOKUP_CLASS = "keyLookupClassName";
    private static final String KEY_LOOKUP_METHOD = "keyLookupMethodName";
    private static final String KEY_RETURN_CLASS = "keyReturnClassName";
    private static final String KEY_SEALED_CLASS = "keySealedClassName";
    private static final String KEY_BASE_CLASS = "keyBaseClassName";

    private SonicTargetCache() {}

    public static SonicHookTarget resolve(
            Context context,
            String apkPath,
            long versionCode,
            long lastUpdateTime,
            ClassLoader cl) {
        File cacheFile = getCacheFile(context);
        SonicHookTarget cached = loadIfValid(cacheFile, versionCode, lastUpdateTime, cl);
        if (cached != null) {
            return cached;
        }

        SonicHookTarget scanned = SonicDexScanner.scanAndResolve(apkPath, cl);
        if (scanned != null) {
            save(cacheFile, versionCode, lastUpdateTime, scanned);
        }
        return scanned;
    }

    private static File getCacheFile(Context context) {
        File dir = context.getCodeCacheDir();
        if (dir == null) {
            dir = context.getCacheDir();
        }
        return new File(dir, CACHE_FILE_NAME);
    }

    private static SonicHookTarget loadIfValid(
            File cacheFile, long versionCode, long lastUpdateTime, ClassLoader cl) {
        if (!cacheFile.isFile()) {
            return null;
        }
        Properties props = new Properties();
        try (FileInputStream in = new FileInputStream(cacheFile)) {
            props.load(in);
        } catch (IOException e) {
            Log.w(TAG, "Failed to read Sonic target cache", e);
            return null;
        }

        if (!CACHE_SCHEMA_VALUE.equals(props.getProperty(KEY_CACHE_SCHEMA))) {
            return null;
        }

        String cachedVersion = props.getProperty(KEY_VERSION_CODE);
        String cachedUpdate = props.getProperty(KEY_LAST_UPDATE_TIME);
        if (!String.valueOf(versionCode).equals(cachedVersion)
                || !String.valueOf(lastUpdateTime).equals(cachedUpdate)) {
            return null;
        }

        String readerClass = props.getProperty(KEY_READER_CLASS);
        String readerMethod = props.getProperty(KEY_READER_METHOD);
        String holderClass = props.getProperty(KEY_HOLDER_CLASS);
        String trueField = props.getProperty(KEY_TRUE_FIELD);
        if (readerClass == null || readerMethod == null
                || holderClass == null || trueField == null) {
            return null;
        }

        SonicHookTarget candidate = new SonicHookTarget(
                readerClass,
                readerMethod,
                holderClass,
                trueField,
                emptyToNull(props.getProperty(KEY_LOOKUP_CLASS)),
                emptyToNull(props.getProperty(KEY_LOOKUP_METHOD)),
                emptyToNull(props.getProperty(KEY_RETURN_CLASS)),
                emptyToNull(props.getProperty(KEY_SEALED_CLASS)),
                emptyToNull(props.getProperty(KEY_BASE_CLASS)));
        if (!verifyTarget(candidate, cl)) {
            Log.w(TAG, "Cached Sonic target failed reflection verification, rescanning");
            return null;
        }
        return candidate;
    }

    private static boolean verifyTarget(SonicHookTarget target, ClassLoader cl) {
        try {
            Class<?> readerCls = Class.forName(target.readerClassName, false, cl);
            readerCls.getDeclaredMethod(target.readerMethodName, String.class, String.class);
            Class<?> holderCls = Class.forName(target.holderClassName, false, cl);
            Field trueField = holderCls.getDeclaredField(target.trueFieldName);
            int mod = trueField.getModifiers();
            if (!Modifier.isStatic(mod)) {
                return false;
            }
            trueField.setAccessible(true);
            if (trueField.get(null) == null) {
                return false;
            }

            if (target.hasKeyLookup()) {
                Class<?> lookupCls = Class.forName(target.keyLookupClassName, false, cl);
                lookupCls.getDeclaredMethod(target.keyLookupMethodName, String.class);
                Class.forName(target.keyReturnClassName, false, cl);
                Class.forName(target.keySealedClassName, false, cl);
                Class.forName(target.keyBaseClassName, false, cl);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void save(
            File cacheFile, long versionCode, long lastUpdateTime, SonicHookTarget target) {
        Properties props = new Properties();
        props.setProperty(KEY_CACHE_SCHEMA, CACHE_SCHEMA_VALUE);
        props.setProperty(KEY_VERSION_CODE, String.valueOf(versionCode));
        props.setProperty(KEY_LAST_UPDATE_TIME, String.valueOf(lastUpdateTime));
        props.setProperty(KEY_READER_CLASS, target.readerClassName);
        props.setProperty(KEY_READER_METHOD, target.readerMethodName);
        props.setProperty(KEY_HOLDER_CLASS, target.holderClassName);
        props.setProperty(KEY_TRUE_FIELD, target.trueFieldName);
        if (target.hasKeyLookup()) {
            props.setProperty(KEY_LOOKUP_CLASS, target.keyLookupClassName);
            props.setProperty(KEY_LOOKUP_METHOD, target.keyLookupMethodName);
            props.setProperty(KEY_RETURN_CLASS, target.keyReturnClassName);
            props.setProperty(KEY_SEALED_CLASS, target.keySealedClassName);
            props.setProperty(KEY_BASE_CLASS, target.keyBaseClassName);
        }

        File parent = cacheFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (FileOutputStream out = new FileOutputStream(cacheFile)) {
            props.store(out, "Arc AudioEmoji SonicHookTarget cache");
        } catch (IOException e) {
            Log.w(TAG, "Failed to write Sonic target cache", e);
        }
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
