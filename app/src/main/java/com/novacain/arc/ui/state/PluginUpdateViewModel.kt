package com.novacain.arc.ui.state

import com.novacain.arc.update.PluginUpdateCheckResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class PluginUpdateViewModel(
    private val gateway: PluginUpdateGateway,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(
        PluginUpdateUiState(
            availableUpdates = gateway.getCachedUpdates(),
        ),
    )
    val state: StateFlow<PluginUpdateUiState> = _state.asStateFlow()

    private val checking = AtomicBoolean(false)

    fun checkOnStartupIfDue() {
        if (!checking.compareAndSet(false, true)) return
        scope.launch {
            _state.update { it.copy(isChecking = true) }
            try {
                when (val result = gateway.checkInBackgroundIfDue()) {
                    is PluginUpdateCheckResult.Success -> {
                        _state.update {
                            it.copy(
                                availableUpdates = result.updates,
                                lastError = null,
                            )
                        }
                    }
                    is PluginUpdateCheckResult.Skipped -> Unit
                    is PluginUpdateCheckResult.Error -> {
                        _state.update { it.copy(lastError = result.message) }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _state.update {
                    it.copy(lastError = e.message ?: "Couldn't check for plugin updates")
                }
            } finally {
                checking.set(false)
                _state.update { it.copy(isChecking = false) }
            }
        }
    }

    fun checkNow() {
        if (!checking.compareAndSet(false, true)) return
        scope.launch {
            _state.update { it.copy(isChecking = true, lastError = null) }
            try {
                when (val result = gateway.checkNow()) {
                    is PluginUpdateCheckResult.Success -> {
                        _state.update {
                            it.copy(
                                availableUpdates = result.updates,
                                lastError = null,
                            )
                        }
                    }
                    is PluginUpdateCheckResult.Skipped -> Unit
                    is PluginUpdateCheckResult.Error -> {
                        _state.update { it.copy(lastError = result.message) }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _state.update {
                    it.copy(lastError = e.message ?: "Couldn't check for plugin updates")
                }
            } finally {
                checking.set(false)
                _state.update { it.copy(isChecking = false) }
            }
        }
    }

    fun reconcileInstalled() {
        scope.launch {
            try {
                val updated = gateway.reconcileInstalled()
                _state.update { it.copy(availableUpdates = updated) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Keep existing state if reconciliation fails.
            }
        }
    }
}
