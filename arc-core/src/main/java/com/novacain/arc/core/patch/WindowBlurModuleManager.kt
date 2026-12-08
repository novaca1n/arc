package com.novacain.arc.core.patch

import android.util.Log
import com.novacain.arc.core.root.RootCause
import com.novacain.arc.core.root.RootResult
import com.novacain.arc.core.root.RootShell
import com.novacain.arc.core.root.RootTransport

enum class RootModuleInstaller {
    MAGISK,
    KERNELSU,
    APATCH,
}

data class WindowBlurModuleStatus(
    val blurPropEnabled: Boolean,
    val arcModuleInstalled: Boolean,
    val arcModuleVersion: String?,
    val legacyModuleIds: List<String>,
    val availableInstaller: RootModuleInstaller?,
    val arcSystemPropValid: Boolean = true,
    val arcPendingUpdate: Boolean = false,
) {
    val needsReboot: Boolean
        get() = arcModuleInstalled && (!blurPropEnabled || arcPendingUpdate)
}

/**
 * Checks, installs, migrates, and removes the `arc: Window Blur` Magisk/KernelSU/APatch module.
 */
object WindowBlurModuleManager {
    const val MODULE_ID = "arc-window-blur"
    const val BLUR_PROP = "ro.surface_flinger.supports_background_blur"
    private const val TAG = "ArcPatcher"
    private const val MODULES_DIR = "/data/adb/modules"
    private const val MODULES_UPDATE_DIR = "/data/adb/modules_update"
    private val moduleIdPattern = Regex("^[a-zA-Z0-9._-]+$")

    suspend fun checkStatus(transport: RootTransport? = null): WindowBlurModuleStatus? {
        val cmd = """
            echo '===prop';
            getprop $BLUR_PROP 2>/dev/null || true;
            echo '===arc';
            arc_active=0;
            if [ -d $MODULES_DIR/$MODULE_ID ] && [ ! -e $MODULES_DIR/$MODULE_ID/remove ] && [ ! -e $MODULES_DIR/$MODULE_ID/disable ]; then
              arc_active=1;
            fi;
            if [ -d $MODULES_UPDATE_DIR/$MODULE_ID ] && [ ! -e $MODULES_UPDATE_DIR/$MODULE_ID/remove ] && [ ! -e $MODULES_UPDATE_DIR/$MODULE_ID/disable ]; then
              arc_active=1;
            fi;
            if [ "${'$'}arc_active" = "1" ]; then
              echo installed;
              if [ -e $MODULES_DIR/$MODULE_ID/update ] || [ -d $MODULES_UPDATE_DIR/$MODULE_ID ]; then
                echo pending_update;
              fi;
              sysprop='';
              if [ -f $MODULES_UPDATE_DIR/$MODULE_ID/system.prop ]; then
                sysprop=$MODULES_UPDATE_DIR/$MODULE_ID/system.prop;
              elif [ -f $MODULES_DIR/$MODULE_ID/system.prop ]; then
                sysprop=$MODULES_DIR/$MODULE_ID/system.prop;
              fi;
              if [ -n "${'$'}sysprop" ] && grep -Eq '^[[:space:]]*ro\.surface_flinger\.supports_background_blur=1[[:space:]]*$' "${'$'}sysprop" 2>/dev/null; then
                echo system_prop_ok;
              else
                echo system_prop_missing;
              fi;
              modprop='';
              if [ -f $MODULES_UPDATE_DIR/$MODULE_ID/module.prop ]; then
                modprop=$MODULES_UPDATE_DIR/$MODULE_ID/module.prop;
              elif [ -f $MODULES_DIR/$MODULE_ID/module.prop ]; then
                modprop=$MODULES_DIR/$MODULE_ID/module.prop;
              fi;
              if [ -n "${'$'}modprop" ]; then
                grep '^version=' "${'$'}modprop" | head -n 1 || true;
              fi;
            fi;
            echo '===legacy';
            for base in $MODULES_DIR $MODULES_UPDATE_DIR; do
              for d in "${'$'}base"/*; do
                [ -d "${'$'}d" ] || continue;
                id=${'$'}(basename "${'$'}d");
                [ "${'$'}id" = "$MODULE_ID" ] && continue;
                [ -e "${'$'}d/remove" ] && continue;
                [ -e "${'$'}d/disable" ] && continue;
                matched=0;
                case "${'$'}id" in ntweaker*) matched=1 ;; esac;
                if [ "${'$'}matched" = "0" ] && [ -f "${'$'}d/system.prop" ] && grep -q '$BLUR_PROP' "${'$'}d/system.prop" 2>/dev/null; then
                  matched=1;
                fi;
                if [ "${'$'}matched" = "0" ] && [ -f "${'$'}d/module.prop" ] && grep -q 'supports_background_blur' "${'$'}d/module.prop" 2>/dev/null; then
                  matched=1;
                fi;
                if [ "${'$'}matched" = "1" ]; then
                  echo "${'$'}id";
                fi;
              done;
            done;
            echo '===installer';
            if command -v magisk >/dev/null 2>&1 || [ -x /system_ext/bin/magisk ] || [ -x /sbin/magisk ] || [ -x /system/bin/magisk ] || [ -x /vendor/bin/magisk ]; then echo magisk;
            elif command -v ksud >/dev/null 2>&1 || [ -x /data/adb/ksu/bin/ksud ]; then echo ksud;
            elif command -v apd >/dev/null 2>&1 || [ -x /data/adb/ap/bin/apd ]; then echo apd;
            fi
        """.trimIndent().replace("\n", " ")

        val res = runRoot(cmd, transport, RootShell.DEFAULT_TIMEOUT_MS)
        if (res !is RootResult.Ok || res.rc != 0) {
            safeLogW(TAG, "WindowBlur checkStatus failed: $res")
            return null
        }
        return parseStatus(res.out).also {
            safeLogD(
                TAG,
                "WindowBlur status: prop=${it.blurPropEnabled} installed=${it.arcModuleInstalled} " +
                    "pendingUpdate=${it.arcPendingUpdate} sysPropValid=${it.arcSystemPropValid} " +
                    "version=${it.arcModuleVersion} legacy=${it.legacyModuleIds} installer=${it.availableInstaller}",
            )
        }
    }

    internal fun parseStatus(raw: String): WindowBlurModuleStatus {
        val propSection = section(raw, "===prop", "===arc").trim()
        val arcSection = section(raw, "===arc", "===legacy")
        val legacySection = section(raw, "===legacy", "===installer")
        val installerSection = section(raw, "===installer", null).trim().lowercase()

        val blurPropEnabled = propSection == "1" || propSection.equals("true", ignoreCase = true)
        val arcLines = arcSection.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        val arcInstalled = arcLines.any { it == "installed" }
        val arcPendingUpdate = arcLines.any { it == "pending_update" }
        val arcSystemPropValid = arcLines.any { it == "system_prop_ok" } ||
            (arcInstalled && arcLines.none { it == "system_prop_missing" })
        val arcVersion = arcLines
            .firstOrNull { it.startsWith("version=") }
            ?.removePrefix("version=")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        val legacyIds = legacySection.lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() && it != MODULE_ID && moduleIdPattern.matches(it) }
            .distinct()
            .toList()

        val installer = when (installerSection) {
            "magisk" -> RootModuleInstaller.MAGISK
            "ksud" -> RootModuleInstaller.KERNELSU
            "apd" -> RootModuleInstaller.APATCH
            else -> null
        }

        return WindowBlurModuleStatus(
            blurPropEnabled = blurPropEnabled,
            arcModuleInstalled = arcInstalled,
            arcModuleVersion = arcVersion,
            legacyModuleIds = legacyIds,
            availableInstaller = installer,
            arcSystemPropValid = arcSystemPropValid,
            arcPendingUpdate = arcPendingUpdate,
        )
    }

    fun installCommand(
        zipPath: String,
        installer: RootModuleInstaller,
        legacyModuleIdsToRemove: List<String> = emptyList(),
    ): String {
        val cleanZip = zipPath.trim()
        require(cleanZip.isNotEmpty()) { "zipPath must not be blank" }
        val quotedZip = shellQuote(cleanZip)
        val installStep = when (installer) {
            RootModuleInstaller.MAGISK ->
                "if command -v magisk >/dev/null 2>&1; then magisk --install-module $quotedZip; " +
                    "elif [ -x /system_ext/bin/magisk ]; then /system_ext/bin/magisk --install-module $quotedZip; " +
                    "elif [ -x /sbin/magisk ]; then /sbin/magisk --install-module $quotedZip; " +
                    "elif [ -x /vendor/bin/magisk ]; then /vendor/bin/magisk --install-module $quotedZip; " +
                    "else /system/bin/magisk --install-module $quotedZip; fi"
            RootModuleInstaller.KERNELSU ->
                "if command -v ksud >/dev/null 2>&1; then ksud module install $quotedZip; " +
                    "else /data/adb/ksu/bin/ksud module install $quotedZip; fi"
            RootModuleInstaller.APATCH ->
                "if command -v apd >/dev/null 2>&1; then apd module install $quotedZip; " +
                    "else /data/adb/ap/bin/apd module install $quotedZip; fi"
        }
        val legacyRemovals = legacyModuleIdsToRemove
            .filter { it.isNotBlank() }
            .map { id -> removeCommand(id) }
        return if (legacyRemovals.isEmpty()) {
            installStep
        } else {
            (listOf(installStep) + legacyRemovals).joinToString(" && ")
        }
    }

    fun removeCommand(moduleId: String = MODULE_ID): String {
        val cleanId = moduleId.trim()
        require(cleanId.isNotEmpty() && moduleIdPattern.matches(cleanId) && ".." !in cleanId) {
            "Invalid moduleId '$moduleId'"
        }
        return "if [ -d $MODULES_DIR/$cleanId ]; then touch $MODULES_DIR/$cleanId/remove; fi; " +
            "if [ -d $MODULES_UPDATE_DIR/$cleanId ]; then rm -rf $MODULES_UPDATE_DIR/$cleanId; fi"
    }

    suspend fun install(
        zipPath: String,
        migrateLegacy: Boolean = true,
        transport: RootTransport? = null,
    ): RootResult {
        val status = checkStatus(transport)
            ?: return RootResult.Fail(RootCause.DENIED, "Unable to inspect root module environment")
        val installer = status.availableInstaller
            ?: return RootResult.Fail(
                RootCause.COMMAND_FAILED,
                "No supported root module installer found (magisk, ksud, or apd)",
            )
        val legacy = if (migrateLegacy) status.legacyModuleIds else emptyList()
        val cmd = installCommand(zipPath = zipPath, installer = installer, legacyModuleIdsToRemove = legacy)
        safeLogD(TAG, "WindowBlur install via $installer legacy=$legacy")
        return runRoot(cmd, transport, RootShell.MODULE_INSTALL_TIMEOUT_MS).also {
            safeLogD(TAG, "WindowBlur install result: $it")
        }
    }

    suspend fun remove(
        moduleId: String = MODULE_ID,
        transport: RootTransport? = null,
    ): RootResult {
        safeLogD(TAG, "WindowBlur remove moduleId=$moduleId")
        return runRoot(removeCommand(moduleId), transport, RootShell.DEFAULT_TIMEOUT_MS)
    }

    private suspend fun runRoot(cmd: String, transport: RootTransport?, timeoutMs: Long): RootResult =
        if (transport != null) transport.execute(cmd, timeoutMs) else RootShell.su(cmd, timeoutMs)

    private fun section(raw: String, startMarker: String, endMarker: String?): String {
        val startIdx = raw.indexOf(startMarker)
        if (startIdx < 0) return ""
        val afterStart = startIdx + startMarker.length
        val endIdx = if (endMarker != null) raw.indexOf(endMarker, afterStart) else -1
        return if (endIdx > afterStart) {
            raw.substring(afterStart, endIdx)
        } else if (endMarker == null) {
            raw.substring(afterStart)
        } else {
            ""
        }
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

    private fun safeLogD(tag: String, msg: String) {
        runCatching { Log.d(tag, msg) }
    }

    private fun safeLogW(tag: String, msg: String) {
        runCatching { Log.w(tag, msg) }
    }
}
