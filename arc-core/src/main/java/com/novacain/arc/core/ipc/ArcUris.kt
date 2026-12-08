package com.novacain.arc.core.ipc

import android.net.Uri

object ArcUris {
    const val AUTHORITY = "com.novacain.arc.prefs"
    val BASE_URI: Uri = Uri.parse("content://$AUTHORITY")

    fun prefsUri(pluginId: String): Uri =
        BASE_URI.buildUpon().appendPath("prefs").appendPath(pluginId).build()

    fun blobUri(pluginId: String, key: String): Uri =
        BASE_URI.buildUpon().appendPath("blob").appendPath(pluginId).appendPath(key).build()

    fun pluginPackageUri(pluginId: String): Uri =
        BASE_URI.buildUpon().appendPath("arc-plugin").appendPath(pluginId).build()

    fun arcOptionsUri(): Uri =
        BASE_URI.buildUpon().appendPath("arc-options").build()
}
