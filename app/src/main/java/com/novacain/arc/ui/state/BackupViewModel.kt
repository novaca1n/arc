package com.novacain.arc.ui.state

import com.novacain.arc.backup.BackupCodec
import com.novacain.arc.backup.BackupCodecException
import com.novacain.arc.backup.BackupGateway
import com.novacain.arc.backup.BackupRestoreResult
import com.novacain.arc.backup.JsonBackupCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class BackupViewModel(
    private val gateway: BackupGateway,
    private val codec: BackupCodec = JsonBackupCodec(),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    fun defaultBackupFilename(): String {
        val stamp = LocalDateTime.now().format(FILENAME_FORMATTER)
        return "arc-backup-$stamp.json"
    }

    fun exportTo(openOutputStream: () -> OutputStream?) {
        if (_state.value.isBusy || _state.value.isApplying) return
        scope.launch {
            _state.update { it.copy(isBusy = true) }
            try {
                val document = gateway.createSnapshot()
                withContext(Dispatchers.IO) {
                    val stream = openOutputStream()
                        ?: throw IOException("Could not open destination file")
                    val json = codec.serialize(document)
                    stream.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                }
                _state.update { it.copy(statusMessage = "Settings exported") }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: IOException) {
                _state.update { it.copy(statusMessage = "Couldn't write backup file") }
            } catch (_: Exception) {
                _state.update { it.copy(statusMessage = "Couldn't export settings") }
            } finally {
                _state.update { it.copy(isBusy = false) }
            }
        }
    }

    fun importFrom(openInputStream: () -> InputStream?) {
        if (_state.value.isBusy || _state.value.isApplying) return
        scope.launch {
            _state.update { it.copy(isBusy = true) }
            try {
                val document = withContext(Dispatchers.IO) {
                    val stream = openInputStream()
                        ?: throw IOException("Could not open backup file")
                    stream.use { input ->
                        codec.deserialize(input, BackupCodec.MAX_BACKUP_BYTES)
                    }
                }
                val preview = gateway.preview(document)
                _state.update { it.copy(preview = preview) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: BackupCodecException) {
                _state.update { it.copy(statusMessage = friendlyCodecError(e)) }
            } catch (_: IOException) {
                _state.update { it.copy(statusMessage = "Couldn't read backup file") }
            } catch (_: Exception) {
                _state.update { it.copy(statusMessage = "Couldn't import backup") }
            } finally {
                _state.update { it.copy(isBusy = false) }
            }
        }
    }

    fun confirmRestore(onRestored: (BackupRestoreResult, Boolean) -> Unit) {
        val preview = _state.value.preview ?: return
        if (_state.value.isApplying) return
        scope.launch {
            _state.update { it.copy(isApplying = true) }
            try {
                val result = withContext(Dispatchers.IO) {
                    gateway.apply(preview.document)
                }
                val count = result.restoredPluginCount
                val message = if (count == 1) {
                    "Restored settings for 1 plugin"
                } else {
                    "Restored settings for $count plugins"
                }
                _state.update {
                    it.copy(
                        preview = null,
                        isApplying = false,
                        statusMessage = message,
                    )
                }
                onRestored(result, preview.document.appSettings.autoCheckEnabled)
            } catch (ce: CancellationException) {
                _state.update { it.copy(isApplying = false) }
                throw ce
            } catch (_: Exception) {
                _state.update {
                    it.copy(
                        isApplying = false,
                        statusMessage = "Couldn't restore backup",
                    )
                }
            }
        }
    }

    fun dismissPreview() {
        if (_state.value.isApplying) return
        _state.update { it.copy(preview = null) }
    }

    fun clearStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }

    private fun friendlyCodecError(error: BackupCodecException): String = when (error) {
        is BackupCodecException.FileTooLarge -> {
            val maxMb = (error.maxBytes / (1024 * 1024)).coerceAtLeast(1)
            "Backup file is too large (max $maxMb MB)"
        }
        is BackupCodecException.UnsupportedSchemaVersion ->
            "Unsupported backup version (v${error.version})"
        is BackupCodecException.InvalidJson ->
            "Invalid backup file: not valid JSON"
        is BackupCodecException.InvalidEntry -> {
            val detail = error.message?.takeIf { it.isNotBlank() }
            if (detail != null) "Invalid backup file: $detail" else "Invalid backup file"
        }
    }

    companion object {
        private val FILENAME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US)
    }
}
