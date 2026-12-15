package dev.novacain.arc.audioemoji;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.ContextWrapper;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Properties;

public class SonicDexScannerTest {

    @Rule
    public final TemporaryFolder tempFolder = new TemporaryFolder();

    public static final class FakeFlagHolder {
        public static final FakeFlagHolder UNSET = new FakeFlagHolder(Mode.THROW);
        public static final FakeFlagHolder FALSE_VAL = new FakeFlagHolder(Mode.FALSE);
        public static final FakeFlagHolder TRUE_VAL = new FakeFlagHolder(Mode.TRUE);

        private enum Mode { THROW, FALSE, TRUE }

        private final Mode mode;

        private FakeFlagHolder(Mode mode) {
            this.mode = mode;
        }

        public boolean asBoolean() {
            switch (mode) {
                case THROW:
                    throw new IllegalStateException("Flag is unset");
                case FALSE:
                    return false;
                case TRUE:
                    return true;
                default:
                    throw new AssertionError();
            }
        }
    }

    public static final class FakeReader {
        public FakeFlagHolder readFlag(String namespace, String flagId) {
            return FakeFlagHolder.FALSE_VAL;
        }
    }

    @Test
    public void scanApkFindsPhenotypeReaderInDialer249() throws IOException {
        File dialerApk = new File("/tmp/dialer-recon/base.apk");
        assumeTrue("Dialer APK not present at /tmp/dialer-recon/base.apk", dialerApk.isFile());

        SonicDexScanner.DexMatch match = SonicDexScanner.scanApk(dialerApk.getAbsolutePath());
        assertNotNull(match);
        assertEquals("aqcf", match.readerClassName);
        assertEquals("b", match.readerMethodName);
        assertEquals("ahuw", match.holderClassName);
        assertEquals("tcv", match.keyLookupClassName);
        assertEquals("ah", match.keyLookupMethodName);
        assertEquals("j$.util.Optional", match.keyReturnClassName);
        assertEquals("upb", match.keySealedClassName);
        assertEquals("uoz", match.keyBaseClassName);
    }

    @Test
    public void resolveTrueFieldNameSelectsOnlyTrueInstance() {
        String fieldName = SonicDexScanner.resolveTrueFieldName(
                FakeFlagHolder.class.getClassLoader(),
                FakeFlagHolder.class.getName());
        assertEquals("TRUE_VAL", fieldName);
    }

    @Test
    public void targetCacheHitsOnMatchingMetadataAndInvalidatesOnMismatch() throws IOException {
        File cacheDir = tempFolder.newFolder("code_cache");
        Context fakeContext = new ContextWrapper(null) {
            @Override
            public File getCodeCacheDir() {
                return cacheDir;
            }

            @Override
            public File getCacheDir() {
                return cacheDir;
            }
        };

        Properties props = new Properties();
        props.setProperty("cacheSchema", "2");
        props.setProperty("versionCode", "20291908");
        props.setProperty("lastUpdateTime", "1700000000000");
        props.setProperty("readerClassName", FakeReader.class.getName());
        props.setProperty("readerMethodName", "readFlag");
        props.setProperty("holderClassName", FakeFlagHolder.class.getName());
        props.setProperty("trueFieldName", "TRUE_VAL");

        File cacheFile = new File(cacheDir, "arc_audioemoji_target.properties");
        try (FileOutputStream out = new FileOutputStream(cacheFile)) {
            props.store(out, "test cache");
        }

        ClassLoader cl = FakeReader.class.getClassLoader();
        SonicHookTarget hit = SonicTargetCache.resolve(
                fakeContext,
                "/nonexistent/base.apk",
                20291908L,
                1700000000000L,
                cl);
        assertNotNull(hit);
        assertEquals(FakeReader.class.getName(), hit.readerClassName);
        assertEquals("readFlag", hit.readerMethodName);
        assertEquals(FakeFlagHolder.class.getName(), hit.holderClassName);
        assertEquals("TRUE_VAL", hit.trueFieldName);

        SonicHookTarget versionMismatch = SonicTargetCache.resolve(
                fakeContext,
                "/nonexistent/base.apk",
                20291909L,
                1700000000000L,
                cl);
        assertNull(versionMismatch);

        SonicHookTarget timestampMismatch = SonicTargetCache.resolve(
                fakeContext,
                "/nonexistent/base.apk",
                20291908L,
                1700000000001L,
                cl);
        assertNull(timestampMismatch);

        props.setProperty("readerMethodName", "missingMethod");
        try (FileOutputStream out = new FileOutputStream(cacheFile)) {
            props.store(out, "invalidated method");
        }
        SonicHookTarget reflectionFailure = SonicTargetCache.resolve(
                fakeContext,
                "/nonexistent/base.apk",
                20291908L,
                1700000000000L,
                cl);
        assertNull(reflectionFailure);
    }
}
