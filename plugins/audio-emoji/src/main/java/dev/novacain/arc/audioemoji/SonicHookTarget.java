package dev.novacain.arc.audioemoji;

import java.util.Objects;

public final class SonicHookTarget {
    public final String readerClassName;
    public final String readerMethodName;
    public final String holderClassName;
    public final String trueFieldName;

    public final String keyLookupClassName;
    public final String keyLookupMethodName;
    public final String keyReturnClassName;
    public final String keySealedClassName;
    public final String keyBaseClassName;

    public SonicHookTarget(
            String readerClassName,
            String readerMethodName,
            String holderClassName,
            String trueFieldName) {
        this(
                readerClassName,
                readerMethodName,
                holderClassName,
                trueFieldName,
                null,
                null,
                null,
                null,
                null);
    }

    public SonicHookTarget(
            String readerClassName,
            String readerMethodName,
            String holderClassName,
            String trueFieldName,
            String keyLookupClassName,
            String keyLookupMethodName,
            String keyReturnClassName,
            String keySealedClassName,
            String keyBaseClassName) {
        this.readerClassName = Objects.requireNonNull(readerClassName, "readerClassName");
        this.readerMethodName = Objects.requireNonNull(readerMethodName, "readerMethodName");
        this.holderClassName = Objects.requireNonNull(holderClassName, "holderClassName");
        this.trueFieldName = Objects.requireNonNull(trueFieldName, "trueFieldName");
        this.keyLookupClassName = keyLookupClassName;
        this.keyLookupMethodName = keyLookupMethodName;
        this.keyReturnClassName = keyReturnClassName;
        this.keySealedClassName = keySealedClassName;
        this.keyBaseClassName = keyBaseClassName;
    }

    public boolean hasKeyLookup() {
        return keyLookupClassName != null
                && keyLookupMethodName != null
                && keyReturnClassName != null
                && keySealedClassName != null
                && keyBaseClassName != null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SonicHookTarget other)) return false;
        return readerClassName.equals(other.readerClassName)
                && readerMethodName.equals(other.readerMethodName)
                && holderClassName.equals(other.holderClassName)
                && trueFieldName.equals(other.trueFieldName)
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
                trueFieldName,
                keyLookupClassName,
                keyLookupMethodName,
                keyReturnClassName,
                keySealedClassName,
                keyBaseClassName);
    }

    @Override
    public String toString() {
        return "SonicHookTarget{"
                + "reader=" + readerClassName + "#" + readerMethodName
                + ", holder=" + holderClassName + "." + trueFieldName
                + ", keyLookup=" + keyLookupClassName + "#" + keyLookupMethodName
                + "}";
    }
}
