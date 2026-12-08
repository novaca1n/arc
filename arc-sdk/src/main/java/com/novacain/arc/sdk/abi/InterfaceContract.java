package com.novacain.arc.sdk.abi;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/**
 * Verifies real JVM descriptors, including return types and bridge methods,
 * before loading host-child plugin implementations.
 */
public final class InterfaceContract {
    private InterfaceContract() {}

    public static void verify(Class<?> contract, Class<?> implementation) {
        if (!contract.isInterface() || !contract.isAssignableFrom(implementation)
                || Modifier.isAbstract(implementation.getModifiers())) {
            throw new IllegalStateException("Arc ABI: " + implementation.getName()
                    + " is not a concrete implementation of " + contract.getName());
        }
        Method[] actual = implementation.getMethods();
        for (Method required : contract.getMethods()) {
            if (!Modifier.isAbstract(required.getModifiers())) continue;
            boolean found = false;
            for (Method candidate : actual) {
                int flags = candidate.getModifiers();
                if (!Modifier.isAbstract(flags) && !Modifier.isStatic(flags)
                        && candidate.getName().equals(required.getName())
                        && candidate.getReturnType() == required.getReturnType()
                        && Arrays.equals(candidate.getParameterTypes(), required.getParameterTypes())) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                throw new IllegalStateException("Arc ABI: " + implementation.getName()
                        + " lacks " + required);
            }
        }
    }
}
