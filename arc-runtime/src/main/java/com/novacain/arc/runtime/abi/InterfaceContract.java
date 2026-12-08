package com.novacain.arc.runtime.abi;

/**
 * Verifies real JVM descriptors, including return types and bridge methods,
 * before loading host-child plugin implementations.
 */
public final class InterfaceContract {
    private InterfaceContract() {}

    public static void verify(Class<?> contract, Class<?> implementation) {
        com.novacain.arc.sdk.abi.InterfaceContract.verify(contract, implementation);
    }
}
