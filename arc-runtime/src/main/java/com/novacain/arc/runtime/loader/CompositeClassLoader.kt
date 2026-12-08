package com.novacain.arc.runtime.loader

/**
 * ClassLoader used for `host-child` mode:
 * routes `com.novacain.arc.sdk.*`, `com.novacain.arc.bridge.*`, and `com.novacain.arc.faces.*`
 * to the Arc SDK/App ClassLoader so plugins share the exact SDK & face types,
 * while delegating host/OEM classes to [hostClassLoader].
 */
class CompositeClassLoader(
    private val sdkClassLoader: ClassLoader,
    private val hostClassLoader: ClassLoader,
) : ClassLoader(hostClassLoader) {

    override fun loadClass(name: String, resolve: Boolean): Class<*> {
        if (name.startsWith("com.novacain.arc.sdk.")
            || name.startsWith("com.novacain.arc.bridge.")
            || name.startsWith("com.novacain.arc.faces.")
            || name.startsWith("kotlin.")
        ) {
            val loaded = sdkClassLoader.loadClass(name)
            if (resolve) resolveClass(loaded)
            return loaded
        }
        return super.loadClass(name, resolve)
    }
}
