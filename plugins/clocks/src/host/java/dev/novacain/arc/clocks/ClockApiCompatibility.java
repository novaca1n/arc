package dev.novacain.arc.clocks;

import com.novacain.arc.sdk.abi.InterfaceContract;

/**
 * Preflight ABI verification against SystemUI's clock interfaces before injecting into ClockRegistry.
 */
final class ClockApiCompatibility {
    private static final String CLOCKS_PKG = "com.android.systemui.plugins.clocks.";
    private static final String IMPL_PKG = "dev.novacain.arc.clocks.";

    static final String[][] PAIRS = {
            {"ClockProvider", "NcProvider"},
            {"ClockController", "NcController"},
            {"ClockEvents", "NcController$Events"},
            {"ClockFaceController", "NcFace"},
            {"ClockFaceEvents", "NcFace$Events"},
            {"ClockAnimations", "NcFace$Animations"},
            {"ClockFaceLayout", "NcLayout"},
    };

    private ClockApiCompatibility() {}

    static void verify(ClassLoader hostClassLoader) throws ReflectiveOperationException {
        ClassLoader implLoader = ClockApiCompatibility.class.getClassLoader();
        verifyPairs(hostClassLoader, implLoader, PAIRS);
    }

    static void verifyPairs(ClassLoader apiLoader, ClassLoader implLoader, String[][] pairs)
            throws ReflectiveOperationException {
        for (String[] pair : pairs) {
            String apiName = pair[0].contains(".") ? pair[0] : CLOCKS_PKG + pair[0];
            String implName = pair[1].contains(".") ? pair[1] : IMPL_PKG + pair[1];
            InterfaceContract.verify(
                    Class.forName(apiName, false, apiLoader),
                    Class.forName(implName, false, implLoader)
            );
        }
    }
}
