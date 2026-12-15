package com.novacain.arc.ui.state

import com.novacain.arc.backup.BackupImportPreview

data class BackupUiState(
    val isBusy: Boolean = false,
    val isApplying: Boolean = false,
    val preview: BackupImportPreview? = null,
    val statusMessage: String? = null,
)
