package dev.novacain.arc.audioemoji;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class SonicDexScanner {
    private static final String TAG = "ArcAudioEmoji";
    private static final String ANCHOR_NO_KNOWN_FLAG = "No known flag ";
    private static final String ANCHOR_KNOWN_FLAGS = ", known flags: ";
    private static final String ANCHOR_SONIC_KEY_APPLAUSE = "SONIC_KEY_APPLAUSE";
    private static final String ANCHOR_OF_NULLABLE = "ofNullable(...)";
    private static final String STRING_TYPE_DESCRIPTOR = "Ljava/lang/String;";
    private static final String DESUGARED_OPTIONAL_DESCRIPTOR = "Lj$/util/Optional;";
    private static final String JAVA_OPTIONAL_DESCRIPTOR = "Ljava/util/Optional;";

    private SonicDexScanner() {}

    public static final class DexMatch {
        public final String readerClassName;
        public final String readerMethodName;
        public final String holderClassName;

        public final String keyLookupClassName;
        public final String keyLookupMethodName;
        public final String keyReturnClassName;
        public final String keySealedClassName;
        public final String keyBaseClassName;

        public DexMatch(String readerClassName, String readerMethodName, String holderClassName) {
            this(readerClassName, readerMethodName, holderClassName, null, null, null, null, null);
        }

        public DexMatch(
                String readerClassName,
                String readerMethodName,
                String holderClassName,
                String keyLookupClassName,
                String keyLookupMethodName,
                String keyReturnClassName,
                String keySealedClassName,
                String keyBaseClassName) {
            this.readerClassName = Objects.requireNonNull(readerClassName, "readerClassName");
            this.readerMethodName = Objects.requireNonNull(readerMethodName, "readerMethodName");
            this.holderClassName = Objects.requireNonNull(holderClassName, "holderClassName");
            this.keyLookupClassName = keyLookupClassName;
            this.keyLookupMethodName = keyLookupMethodName;
            this.keyReturnClassName = keyReturnClassName;
            this.keySealedClassName = keySealedClassName;
            this.keyBaseClassName = keyBaseClassName;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof DexMatch other)) return false;
            return readerClassName.equals(other.readerClassName)
                    && readerMethodName.equals(other.readerMethodName)
                    && holderClassName.equals(other.holderClassName)
                    && Objects.equals(keyLookupClassName, other.keyLookupClassName)
                    && Objects.equals(keyLookupMethodName, other.keyLookupMethodName)
                    && Objects.equals(keyReturnClassName, other.keyReturnClassName)
                    && Objects.equals(keySealedClassName, other.keySealedClassName)
                    && Objects.equals(keyBaseClassName, other.keyBaseClassName);
        }

        @Override
        public int hashCode() {
            return Objects.hash(
                    readerClassName,
                    readerMethodName,
                    holderClassName,
                    keyLookupClassName,
                    keyLookupMethodName,
                    keyReturnClassName,
                    keySealedClassName,
                    keyBaseClassName);
        }

        @Override
        public String toString() {
            return "DexMatch{"
                    + "reader=" + readerClassName + "#" + readerMethodName
                    + ", holder=" + holderClassName
                    + ", keyLookup=" + keyLookupClassName + "#" + keyLookupMethodName
                    + "}";
        }
    }

    private static final class MethodRef {
        final String classDescriptor;
        final String methodName;
        final String returnTypeDescriptor;

        MethodRef(String classDescriptor, String methodName, String returnTypeDescriptor) {
            this.classDescriptor = classDescriptor;
            this.methodName = methodName;
            this.returnTypeDescriptor = returnTypeDescriptor;
        }
    }

    private static final class KeyHierarchy {
        final String sealedDescriptor;
        final String baseDescriptor;

        KeyHierarchy(String sealedDescriptor, String baseDescriptor) {
            this.sealedDescriptor = sealedDescriptor;
            this.baseDescriptor = baseDescriptor;
        }
    }

    private static final class KeyLookupMatch {
        final String className;
        final String methodName;
        final String returnClassName;

        KeyLookupMatch(String className, String methodName, String returnClassName) {
            this.className = className;
            this.methodName = methodName;
            this.returnClassName = returnClassName;
        }
    }

    public static SonicHookTarget scanAndResolve(String apkPath, ClassLoader cl) {
        try {
            DexMatch match = scanApk(apkPath);
            if (match == null) {
                Log.w(TAG, "SonicDexScanner: no Phenotype flag reader match found in " + apkPath);
                return null;
            }
            String trueField = resolveTrueFieldName(cl, match.holderClassName);
            if (trueField == null) {
                Log.w(TAG, "SonicDexScanner: could not resolve TRUE field on " + match.holderClassName);
                return null;
            }
            return new SonicHookTarget(
                    match.readerClassName,
                    match.readerMethodName,
                    match.holderClassName,
                    trueField,
                    match.keyLookupClassName,
                    match.keyLookupMethodName,
                    match.keyReturnClassName,
                    match.keySealedClassName,
                    match.keyBaseClassName);
        } catch (Throwable t) {
            Log.e(TAG, "SonicDexScanner failed for " + apkPath, t);
            return null;
        }
    }

    public static DexMatch scanApk(String apkPath) throws IOException {
        List<byte[]> dexFiles = new ArrayList<>();
        try (ZipFile zip = new ZipFile(apkPath)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            List<ZipEntry> dexEntries = new ArrayList<>();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!entry.isDirectory() && name.startsWith("classes") && name.endsWith(".dex")
                        && !name.contains("/")) {
                    dexEntries.add(entry);
                }
            }
            dexEntries.sort((a, b) -> a.getName().compareTo(b.getName()));
            for (ZipEntry entry : dexEntries) {
                dexFiles.add(readEntryBytes(zip, entry));
            }
        }

        DexMatch readerMatch = null;
        MethodRef anchorMethod = null;
        KeyHierarchy keyHierarchy = null;

        for (byte[] dexBytes : dexFiles) {
            DexParser parser = new DexParser(dexBytes);
            if (!parser.isValidDex()) continue;

            if (readerMatch == null) {
                readerMatch = parser.findReaderMatch();
                if (readerMatch == null && anchorMethod == null) {
                    anchorMethod = parser.findAnchorMethodRef();
                }
            }
            if (keyHierarchy == null) {
                keyHierarchy = parser.findKeyHierarchy();
            }
        }

        if (readerMatch == null && anchorMethod != null) {
            for (byte[] dexBytes : dexFiles) {
                DexParser parser = new DexParser(dexBytes);
                if (!parser.isValidDex()) continue;
                readerMatch = parser.findReaderCallingMethodRef(anchorMethod);
                if (readerMatch != null) break;
            }
        }

        if (readerMatch == null) {
            return null;
        }

        KeyLookupMatch keyLookup = null;
        if (keyHierarchy != null) {
            for (byte[] dexBytes : dexFiles) {
                DexParser parser = new DexParser(dexBytes);
                if (!parser.isValidDex()) continue;
                keyLookup = parser.findKeyLookupMethod(
                        keyHierarchy.sealedDescriptor, keyHierarchy.baseDescriptor);
                if (keyLookup != null) break;
            }
        }

        if (keyHierarchy != null && keyLookup != null) {
            return new DexMatch(
                    readerMatch.readerClassName,
                    readerMatch.readerMethodName,
                    readerMatch.holderClassName,
                    keyLookup.className,
                    keyLookup.methodName,
                    keyLookup.returnClassName,
                    descriptorToClassName(keyHierarchy.sealedDescriptor),
                    descriptorToClassName(keyHierarchy.baseDescriptor));
        }
        return readerMatch;
    }

    public static DexMatch scanDexBytes(byte[] dexBytes) {
        if (dexBytes == null || dexBytes.length < 0x70) {
            return null;
        }
        DexParser parser = new DexParser(dexBytes);
        if (!parser.isValidDex()) {
            return null;
        }
        DexMatch readerMatch = parser.findReaderMatch();
        if (readerMatch == null) {
            return null;
        }
        KeyHierarchy keyHierarchy = parser.findKeyHierarchy();
        if (keyHierarchy != null) {
            KeyLookupMatch keyLookup = parser.findKeyLookupMethod(
                    keyHierarchy.sealedDescriptor, keyHierarchy.baseDescriptor);
            if (keyLookup != null) {
                return new DexMatch(
                        readerMatch.readerClassName,
                        readerMatch.readerMethodName,
                        readerMatch.holderClassName,
                        keyLookup.className,
                        keyLookup.methodName,
                        keyLookup.returnClassName,
                        descriptorToClassName(keyHierarchy.sealedDescriptor),
                        descriptorToClassName(keyHierarchy.baseDescriptor));
            }
        }
        return readerMatch;
    }

    public static String resolveTrueFieldName(ClassLoader cl, String holderClassName) {
        try {
            Class<?> holderClass = Class.forName(holderClassName, false, cl);
            List<Method> boolMethods = new ArrayList<>();
            for (Method m : holderClass.getDeclaredMethods()) {
                if (m.getParameterCount() == 0
                        && (m.getReturnType() == boolean.class || m.getReturnType() == Boolean.class)) {
                    m.setAccessible(true);
                    boolMethods.add(m);
                }
            }
            if (boolMethods.isEmpty()) {
                return null;
            }
            for (Field f : holderClass.getDeclaredFields()) {
                int mod = f.getModifiers();
                if (!Modifier.isStatic(mod) || !Modifier.isFinal(mod)) continue;
                if (f.getType() != holderClass) continue;
                f.setAccessible(true);
                Object instance = f.get(null);
                if (instance == null) continue;
                for (Method m : boolMethods) {
                    try {
                        Object result = m.invoke(instance);
                        if (Boolean.TRUE.equals(result)) {
                            return f.getName();
                        }
                    } catch (Throwable ignored) {
                        // Other static instances (e.g. non-boolean default holders) may throw.
                    }
                }
            }
            return null;
        } catch (Throwable t) {
            Log.w(TAG, "resolveTrueFieldName failed for " + holderClassName, t);
            return null;
        }
    }

    private static byte[] readEntryBytes(ZipFile zip, ZipEntry entry) throws IOException {
        long size = entry.getSize();
        ByteArrayOutputStream out = size > 0 && size <= Integer.MAX_VALUE
                ? new ByteArrayOutputStream((int) size)
                : new ByteArrayOutputStream(65536);
        byte[] buf = new byte[16384];
        try (InputStream in = zip.getInputStream(entry)) {
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
        }
        return out.toByteArray();
    }

    private static String descriptorToClassName(String descriptor) {
        if (descriptor != null && descriptor.length() >= 2
                && descriptor.charAt(0) == 'L'
                && descriptor.charAt(descriptor.length() - 1) == ';') {
            return descriptor.substring(1, descriptor.length() - 1).replace('/', '.');
        }
        return descriptor;
    }

    private static final class DexParser {
        private final byte[] data;
        private final int stringIdsSize;
        private final int stringIdsOff;
        private final int typeIdsSize;
        private final int typeIdsOff;
        private final int protoIdsSize;
        private final int protoIdsOff;
        private final int fieldIdsSize;
        private final int fieldIdsOff;
        private final int methodIdsSize;
        private final int methodIdsOff;
        private final int classDefsSize;
        private final int classDefsOff;

        DexParser(byte[] data) {
            this.data = data;
            if (data.length < 0x70) {
                stringIdsSize = stringIdsOff = 0;
                typeIdsSize = typeIdsOff = 0;
                protoIdsSize = protoIdsOff = 0;
                fieldIdsSize = fieldIdsOff = 0;
                methodIdsSize = methodIdsOff = 0;
                classDefsSize = classDefsOff = 0;
                return;
            }
            this.stringIdsSize = readInt(0x38);
            this.stringIdsOff = readInt(0x3C);
            this.typeIdsSize = readInt(0x40);
            this.typeIdsOff = readInt(0x44);
            this.protoIdsSize = readInt(0x48);
            this.protoIdsOff = readInt(0x4C);
            this.fieldIdsSize = readInt(0x50);
            this.fieldIdsOff = readInt(0x54);
            this.methodIdsSize = readInt(0x58);
            this.methodIdsOff = readInt(0x5C);
            this.classDefsSize = readInt(0x60);
            this.classDefsOff = readInt(0x64);
        }

        boolean isValidDex() {
            return data.length >= 0x70
                    && data[0] == 'd' && data[1] == 'e' && data[2] == 'x' && data[3] == '\n';
        }

        DexMatch findReaderMatch() {
            int anchorMethodIdx = findAnchorMethodIdx();
            if (anchorMethodIdx < 0) return null;
            int returnTypeIdx = getMethodReturnTypeIdx(anchorMethodIdx);
            if (returnTypeIdx < 0) return null;
            return findReaderCallingMethodIdx(anchorMethodIdx, returnTypeIdx);
        }

        KeyHierarchy findKeyHierarchy() {
            int applauseStrIdx = findStringId(ANCHOR_SONIC_KEY_APPLAUSE);
            if (applauseStrIdx < 0) return null;

            for (int i = 0; i < classDefsSize; i++) {
                int defOff = classDefsOff + i * 32;
                int classDataOff = readInt(defOff + 24);
                if (classDataOff == 0) continue;

                int[] pos = new int[]{classDataOff};
                int staticFieldsSize = readUleb128(pos);
                int instanceFieldsSize = readUleb128(pos);
                int directMethodsSize = readUleb128(pos);
                int virtualMethodsSize = readUleb128(pos);

                skipFields(pos, staticFieldsSize);
                skipFields(pos, instanceFieldsSize);

                int dMatch = scanMethodsForStrings(pos, directMethodsSize, applauseStrIdx, -1);
                int vMatch = dMatch >= 0 ? dMatch : scanMethodsForStrings(pos, virtualMethodsSize, applauseStrIdx, -1);
                if (vMatch >= 0) {
                    int baseTypeIdx = readInt(defOff + 8); // superclass_idx -> uoz
                    String baseDesc = getTypeDescriptor(baseTypeIdx);
                    if (baseDesc == null) return null;
                    int sealedTypeIdx = findSuperclassTypeIdx(baseTypeIdx);
                    String sealedDesc = getTypeDescriptor(sealedTypeIdx);
                    if (sealedDesc == null) return null;
                    return new KeyHierarchy(sealedDesc, baseDesc);
                }
            }
            return null;
        }

        KeyLookupMatch findKeyLookupMethod(String sealedDescriptor, String baseDescriptor) {
            int ofNullableStrIdx = findStringId(ANCHOR_OF_NULLABLE);
            int stringTypeIdx = findTypeId(STRING_TYPE_DESCRIPTOR);
            if (ofNullableStrIdx < 0 || stringTypeIdx < 0) return null;

            int desugaredOptIdx = findTypeId(DESUGARED_OPTIONAL_DESCRIPTOR);
            int javaOptIdx = findTypeId(JAVA_OPTIONAL_DESCRIPTOR);
            if (desugaredOptIdx < 0 && javaOptIdx < 0) return null;

            int sealedTypeIdx = findTypeId(sealedDescriptor);
            int baseTypeIdx = findTypeId(baseDescriptor);
            if (sealedTypeIdx < 0 && baseTypeIdx < 0) return null;

            for (int i = 0; i < classDefsSize; i++) {
                int classDataOff = readInt(classDefsOff + i * 32 + 24);
                if (classDataOff == 0) continue;

                int[] pos = new int[]{classDataOff};
                int staticFieldsSize = readUleb128(pos);
                int instanceFieldsSize = readUleb128(pos);
                int directMethodsSize = readUleb128(pos);
                int virtualMethodsSize = readUleb128(pos);

                skipFields(pos, staticFieldsSize);
                skipFields(pos, instanceFieldsSize);

                KeyLookupMatch dMatch = scanMethodsForKeyLookup(
                        pos, directMethodsSize, ofNullableStrIdx, stringTypeIdx,
                        desugaredOptIdx, javaOptIdx, sealedTypeIdx, baseTypeIdx);
                if (dMatch != null) return dMatch;

                KeyLookupMatch vMatch = scanMethodsForKeyLookup(
                        pos, virtualMethodsSize, ofNullableStrIdx, stringTypeIdx,
                        desugaredOptIdx, javaOptIdx, sealedTypeIdx, baseTypeIdx);
                if (vMatch != null) return vMatch;
            }
            return null;
        }

        private KeyLookupMatch scanMethodsForKeyLookup(
                int[] pos,
                int methodCount,
                int ofNullableStrIdx,
                int stringTypeIdx,
                int desugaredOptIdx,
                int javaOptIdx,
                int sealedTypeIdx,
                int baseTypeIdx) {
            int methodIdx = 0;
            for (int m = 0; m < methodCount; m++) {
                methodIdx += readUleb128(pos);
                readUleb128(pos); // access_flags
                int codeOff = readUleb128(pos);
                if (codeOff == 0) continue;

                int optTypeIdx = matchingStringToOptionalReturnType(
                        methodIdx, stringTypeIdx, desugaredOptIdx, javaOptIdx);
                if (optTypeIdx < 0) continue;

                if ((scanCodeForStrings(codeOff, ofNullableStrIdx, -1) & 1) == 0) continue;
                if (!codeReferencesFieldOwner(codeOff, sealedTypeIdx, baseTypeIdx)) continue;

                String classDesc = getMethodClassDescriptor(methodIdx);
                String methodName = getMethodName(methodIdx);
                String retDesc = getTypeDescriptor(optTypeIdx);
                if (classDesc != null && methodName != null && retDesc != null) {
                    return new KeyLookupMatch(
                            descriptorToClassName(classDesc),
                            methodName,
                            descriptorToClassName(retDesc));
                }
            }
            return null;
        }

        private int matchingStringToOptionalReturnType(
                int methodIdx, int stringTypeIdx, int desugaredOptIdx, int javaOptIdx) {
            if (methodIdx < 0 || methodIdx >= methodIdsSize) return -1;
            int protoIdx = readUShort(methodIdsOff + methodIdx * 8 + 2);
            if (protoIdx < 0 || protoIdx >= protoIdsSize) return -1;
            int protoOff = protoIdsOff + protoIdx * 12;
            int retTypeIdx = readInt(protoOff + 4);
            if (retTypeIdx != desugaredOptIdx && retTypeIdx != javaOptIdx) return -1;
            int paramsOff = readInt(protoOff + 8);
            if (paramsOff == 0) return -1;
            if (readInt(paramsOff) != 1) return -1;
            if (readUShort(paramsOff + 4) != stringTypeIdx) return -1;
            return retTypeIdx;
        }

        private boolean codeReferencesFieldOwner(int codeOff, int sealedTypeIdx, int baseTypeIdx) {
            int insnsSize = readInt(codeOff + 12);
            int insnsByteOff = codeOff + 16;
            int pc = 0;
            while (pc < insnsSize) {
                int unit = readUShort(insnsByteOff + pc * 2);
                int opcode = unit & 0xFF;
                if (opcode >= 0x52 && opcode <= 0x6d && pc + 1 < insnsSize) {
                    int fieldIdx = readUShort(insnsByteOff + (pc + 1) * 2);
                    if (fieldIdx >= 0 && fieldIdx < fieldIdsSize) {
                        int ownerTypeIdx = readUShort(fieldIdsOff + fieldIdx * 8);
                        if (ownerTypeIdx == sealedTypeIdx || ownerTypeIdx == baseTypeIdx) {
                            return true;
                        }
                    }
                }
                int width = instructionWidth(insnsByteOff, pc, insnsSize, unit);
                if (width <= 0) break;
                pc += width;
            }
            return false;
        }

        private int findSuperclassTypeIdx(int classTypeIdx) {
            for (int i = 0; i < classDefsSize; i++) {
                int defOff = classDefsOff + i * 32;
                if (readInt(defOff) == classTypeIdx) {
                    return readInt(defOff + 8);
                }
            }
            return -1;
        }

        int findAnchorMethodIdx() {
            int noKnownFlagStrIdx = findStringId(ANCHOR_NO_KNOWN_FLAG);
            if (noKnownFlagStrIdx < 0) {
                return -1;
            }
            int knownFlagsStrIdx = findStringId(ANCHOR_KNOWN_FLAGS);
            int fallbackMatch = -1;

            for (int i = 0; i < classDefsSize; i++) {
                int classDataOff = readInt(classDefsOff + i * 32 + 24);
                if (classDataOff == 0) continue;

                int[] pos = new int[]{classDataOff};
                int staticFieldsSize = readUleb128(pos);
                int instanceFieldsSize = readUleb128(pos);
                int directMethodsSize = readUleb128(pos);
                int virtualMethodsSize = readUleb128(pos);

                skipFields(pos, staticFieldsSize);
                skipFields(pos, instanceFieldsSize);

                int match = scanMethodsForStrings(pos, directMethodsSize, noKnownFlagStrIdx, knownFlagsStrIdx);
                if (match >= 0) {
                    return match;
                }
                int vMatch = scanMethodsForStrings(pos, virtualMethodsSize, noKnownFlagStrIdx, knownFlagsStrIdx);
                if (vMatch >= 0) {
                    return vMatch;
                }
            }
            return fallbackMatch;
        }

        private int scanMethodsForStrings(
                int[] pos, int methodCount, int primaryStrIdx, int secondaryStrIdx) {
            int methodIdx = 0;
            int fallback = -1;
            for (int m = 0; m < methodCount; m++) {
                methodIdx += readUleb128(pos);
                readUleb128(pos); // access_flags
                int codeOff = readUleb128(pos);
                if (codeOff == 0) continue;

                int flags = scanCodeForStrings(codeOff, primaryStrIdx, secondaryStrIdx);
                if ((flags & 1) != 0) {
                    if (secondaryStrIdx < 0 || (flags & 2) != 0) {
                        return methodIdx;
                    }
                    if (fallback < 0) {
                        fallback = methodIdx;
                    }
                }
            }
            return fallback;
        }

        MethodRef findAnchorMethodRef() {
            int idx = findAnchorMethodIdx();
            if (idx < 0) return null;
            return getMethodRef(idx);
        }

        DexMatch findReaderCallingMethodIdx(int targetMethodIdx, int holderTypeIdx) {
            int stringTypeIdx = findTypeId(STRING_TYPE_DESCRIPTOR);
            if (stringTypeIdx < 0) return null;
            String holderDescriptor = getTypeDescriptor(holderTypeIdx);
            if (holderDescriptor == null) return null;

            for (int i = 0; i < classDefsSize; i++) {
                int classDataOff = readInt(classDefsOff + i * 32 + 24);
                if (classDataOff == 0) continue;

                int[] pos = new int[]{classDataOff};
                int staticFieldsSize = readUleb128(pos);
                int instanceFieldsSize = readUleb128(pos);
                int directMethodsSize = readUleb128(pos);
                int virtualMethodsSize = readUleb128(pos);

                skipFields(pos, staticFieldsSize);
                skipFields(pos, instanceFieldsSize);

                DexMatch dMatch = scanMethodsForReader(
                        pos, directMethodsSize, targetMethodIdx, holderTypeIdx, stringTypeIdx, holderDescriptor);
                if (dMatch != null) return dMatch;

                DexMatch vMatch = scanMethodsForReader(
                        pos, virtualMethodsSize, targetMethodIdx, holderTypeIdx, stringTypeIdx, holderDescriptor);
                if (vMatch != null) return vMatch;
            }
            return null;
        }

        DexMatch findReaderCallingMethodRef(MethodRef targetRef) {
            int targetMethodIdx = findMethodIdxByRef(targetRef);
            if (targetMethodIdx < 0) return null;
            int holderTypeIdx = getMethodReturnTypeIdx(targetMethodIdx);
            if (holderTypeIdx < 0) return null;
            return findReaderCallingMethodIdx(targetMethodIdx, holderTypeIdx);
        }

        private DexMatch scanMethodsForReader(
                int[] pos,
                int methodCount,
                int targetMethodIdx,
                int holderTypeIdx,
                int stringTypeIdx,
                String holderDescriptor) {
            int methodIdx = 0;
            for (int m = 0; m < methodCount; m++) {
                methodIdx += readUleb128(pos);
                readUleb128(pos); // access_flags
                int codeOff = readUleb128(pos);
                if (codeOff == 0) continue;

                if (hasStringStringHolderProto(methodIdx, stringTypeIdx, holderTypeIdx)
                        && codeInvokesMethod(codeOff, targetMethodIdx)) {
                    String classDesc = getMethodClassDescriptor(methodIdx);
                    String methodName = getMethodName(methodIdx);
                    if (classDesc != null && methodName != null) {
                        return new DexMatch(
                                descriptorToClassName(classDesc),
                                methodName,
                                descriptorToClassName(holderDescriptor));
                    }
                }
            }
            return null;
        }

        private int scanCodeForStrings(int codeOff, int primaryStrIdx, int secondaryStrIdx) {
            int insnsSize = readInt(codeOff + 12);
            int insnsByteOff = codeOff + 16;
            int found = 0;
            int pc = 0;
            while (pc < insnsSize) {
                int unit = readUShort(insnsByteOff + pc * 2);
                int opcode = unit & 0xFF;
                if (opcode == 0x1a && pc + 1 < insnsSize) { // const-string
                    int strIdx = readUShort(insnsByteOff + (pc + 1) * 2);
                    if (strIdx == primaryStrIdx) found |= 1;
                    if (strIdx == secondaryStrIdx) found |= 2;
                } else if (opcode == 0x1b && pc + 2 < insnsSize) { // const-string/jumbo
                    int strIdx = readInt(insnsByteOff + (pc + 1) * 2);
                    if (strIdx == primaryStrIdx) found |= 1;
                    if (strIdx == secondaryStrIdx) found |= 2;
                }
                int width = instructionWidth(insnsByteOff, pc, insnsSize, unit);
                if (width <= 0) break;
                pc += width;
            }
            return found;
        }

        private boolean codeInvokesMethod(int codeOff, int targetMethodIdx) {
            int insnsSize = readInt(codeOff + 12);
            int insnsByteOff = codeOff + 16;
            int pc = 0;
            while (pc < insnsSize) {
                int unit = readUShort(insnsByteOff + pc * 2);
                int opcode = unit & 0xFF;
                if (((opcode >= 0x6e && opcode <= 0x72) || (opcode >= 0x74 && opcode <= 0x78))
                        && pc + 1 < insnsSize) {
                    int invokedIdx = readUShort(insnsByteOff + (pc + 1) * 2);
                    if (invokedIdx == targetMethodIdx) {
                        return true;
                    }
                }
                int width = instructionWidth(insnsByteOff, pc, insnsSize, unit);
                if (width <= 0) break;
                pc += width;
            }
            return false;
        }

        private int instructionWidth(int insnsByteOff, int pc, int insnsSize, int unit) {
            if (unit == 0x0100 && pc + 1 < insnsSize) { // packed-switch-payload
                int size = readUShort(insnsByteOff + (pc + 1) * 2);
                return size * 2 + 4;
            }
            if (unit == 0x0200 && pc + 1 < insnsSize) { // sparse-switch-payload
                int size = readUShort(insnsByteOff + (pc + 1) * 2);
                return size * 4 + 2;
            }
            if (unit == 0x0300 && pc + 3 < insnsSize) { // fill-array-data-payload
                int elemWidth = readUShort(insnsByteOff + (pc + 1) * 2);
                int size = readInt(insnsByteOff + (pc + 2) * 2);
                return (size * elemWidth + 1) / 2 + 4;
            }
            int op = unit & 0xFF;
            if (op == 0x18) return 5; // const-wide
            if (op == 0xfa || op == 0xfb) return 4; // invoke-polymorphic(/range)
            if (op == 0x03 || op == 0x06 || op == 0x09
                    || op == 0x14 || op == 0x17 || op == 0x1b
                    || (op >= 0x24 && op <= 0x26)
                    || (op >= 0x2a && op <= 0x2c)
                    || (op >= 0x6e && op <= 0x72)
                    || (op >= 0x74 && op <= 0x78)
                    || op == 0xfc || op == 0xfd) {
                return 3;
            }
            if (op == 0x02 || op == 0x05 || op == 0x08
                    || op == 0x13 || op == 0x15 || op == 0x16 || op == 0x19 || op == 0x1a
                    || op == 0x1c || op == 0x1f || op == 0x20 || op == 0x22 || op == 0x23
                    || op == 0x29
                    || (op >= 0x2d && op <= 0x3d)
                    || (op >= 0x44 && op <= 0x6d)
                    || (op >= 0x90 && op <= 0xaf)
                    || (op >= 0xd0 && op <= 0xe2)) {
                return 2;
            }
            return 1;
        }

        private boolean hasStringStringHolderProto(
                int methodIdx, int stringTypeIdx, int holderTypeIdx) {
            if (methodIdx < 0 || methodIdx >= methodIdsSize) return false;
            int protoIdx = readUShort(methodIdsOff + methodIdx * 8 + 2);
            if (protoIdx < 0 || protoIdx >= protoIdsSize) return false;
            int protoOff = protoIdsOff + protoIdx * 12;
            int returnTypeIdx = readInt(protoOff + 4);
            if (returnTypeIdx != holderTypeIdx) return false;
            int paramsOff = readInt(protoOff + 8);
            if (paramsOff == 0) return false;
            int paramCount = readInt(paramsOff);
            if (paramCount != 2) return false;
            int p0 = readUShort(paramsOff + 4);
            int p1 = readUShort(paramsOff + 6);
            return p0 == stringTypeIdx && p1 == stringTypeIdx;
        }

        int getMethodReturnTypeIdx(int methodIdx) {
            if (methodIdx < 0 || methodIdx >= methodIdsSize) return -1;
            int protoIdx = readUShort(methodIdsOff + methodIdx * 8 + 2);
            if (protoIdx < 0 || protoIdx >= protoIdsSize) return -1;
            return readInt(protoIdsOff + protoIdx * 12 + 4);
        }

        private MethodRef getMethodRef(int methodIdx) {
            String classDesc = getMethodClassDescriptor(methodIdx);
            String name = getMethodName(methodIdx);
            String retDesc = getTypeDescriptor(getMethodReturnTypeIdx(methodIdx));
            if (classDesc == null || name == null || retDesc == null) return null;
            return new MethodRef(classDesc, name, retDesc);
        }

        private int findMethodIdxByRef(MethodRef ref) {
            int classIdx = findTypeId(ref.classDescriptor);
            int nameIdx = findStringId(ref.methodName);
            int retIdx = findTypeId(ref.returnTypeDescriptor);
            if (classIdx < 0 || nameIdx < 0 || retIdx < 0) return -1;
            for (int i = 0; i < methodIdsSize; i++) {
                int off = methodIdsOff + i * 8;
                if (readUShort(off) == classIdx
                        && readInt(off + 4) == nameIdx
                        && getMethodReturnTypeIdx(i) == retIdx) {
                    return i;
                }
            }
            return -1;
        }

        private String getMethodClassDescriptor(int methodIdx) {
            if (methodIdx < 0 || methodIdx >= methodIdsSize) return null;
            int classIdx = readUShort(methodIdsOff + methodIdx * 8);
            return getTypeDescriptor(classIdx);
        }

        private String getMethodName(int methodIdx) {
            if (methodIdx < 0 || methodIdx >= methodIdsSize) return null;
            int nameIdx = readInt(methodIdsOff + methodIdx * 8 + 4);
            return readString(nameIdx);
        }

        private int findTypeId(String descriptor) {
            int strIdx = findStringId(descriptor);
            if (strIdx < 0) return -1;
            for (int i = 0; i < typeIdsSize; i++) {
                if (readInt(typeIdsOff + i * 4) == strIdx) {
                    return i;
                }
            }
            return -1;
        }

        private String getTypeDescriptor(int typeIdx) {
            if (typeIdx < 0 || typeIdx >= typeIdsSize) return null;
            int strIdx = readInt(typeIdsOff + typeIdx * 4);
            return readString(strIdx);
        }

        private int findStringId(String target) {
            byte[] targetBytes = target.getBytes(StandardCharsets.UTF_8);
            int lo = 0;
            int hi = stringIdsSize - 1;
            while (lo <= hi) {
                int mid = (lo + hi) >>> 1;
                String midStr = readString(mid);
                if (midStr == null) return -1;
                int cmp = midStr.compareTo(target);
                if (cmp == 0) {
                    return mid;
                } else if (cmp < 0) {
                    lo = mid + 1;
                } else {
                    hi = mid - 1;
                }
            }
            for (int i = 0; i < stringIdsSize; i++) {
                int strOff = readInt(stringIdsOff + i * 4);
                int[] pos = new int[]{strOff};
                int utf16Len = readUleb128(pos);
                if (utf16Len == target.length() && matchesAsciiBytes(pos[0], targetBytes)) {
                    return i;
                }
            }
            return -1;
        }

        private boolean matchesAsciiBytes(int offset, byte[] targetBytes) {
            if (offset + targetBytes.length >= data.length) return false;
            for (int i = 0; i < targetBytes.length; i++) {
                if (data[offset + i] != targetBytes[i]) return false;
            }
            return data[offset + targetBytes.length] == 0;
        }

        private String readString(int stringIdx) {
            if (stringIdx < 0 || stringIdx >= stringIdsSize) return null;
            int strDataOff = readInt(stringIdsOff + stringIdx * 4);
            int[] pos = new int[]{strDataOff};
            int utf16Len = readUleb128(pos);
            char[] out = new char[utf16Len];
            int idx = pos[0];
            int outIdx = 0;
            while (outIdx < utf16Len && idx < data.length) {
                int a = data[idx++] & 0xFF;
                if (a == 0) break;
                if (a < 0x80) {
                    out[outIdx++] = (char) a;
                } else if ((a & 0xE0) == 0xC0) {
                    int b = data[idx++] & 0xFF;
                    out[outIdx++] = (char) (((a & 0x1F) << 6) | (b & 0x3F));
                } else if ((a & 0xF0) == 0xE0) {
                    int b = data[idx++] & 0xFF;
                    int c = data[idx++] & 0xFF;
                    out[outIdx++] = (char) (((a & 0x0F) << 12) | ((b & 0x3F) << 6) | (c & 0x3F));
                } else {
                    break;
                }
            }
            return new String(out, 0, outIdx);
        }

        private void skipFields(int[] pos, int count) {
            for (int i = 0; i < count; i++) {
                readUleb128(pos); // field_idx_diff
                readUleb128(pos); // access_flags
            }
        }

        private int readUleb128(int[] pos) {
            int result = 0;
            int shift = 0;
            int p = pos[0];
            while (p < data.length) {
                int b = data[p++] & 0xFF;
                result |= (b & 0x7F) << shift;
                if ((b & 0x80) == 0) break;
                shift += 7;
            }
            pos[0] = p;
            return result;
        }

        private int readUShort(int offset) {
            return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
        }

        private int readInt(int offset) {
            return (data[offset] & 0xFF)
                    | ((data[offset + 1] & 0xFF) << 8)
                    | ((data[offset + 2] & 0xFF) << 16)
                    | ((data[offset + 3] & 0xFF) << 24);
        }
    }
}
