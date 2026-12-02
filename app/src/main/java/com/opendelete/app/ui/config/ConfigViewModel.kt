package com.opendelete.app.ui.config

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opendelete.app.di.AppContainer
import com.opendelete.app.domain.model.AppSettings
import com.opendelete.app.domain.model.Bucket
import com.opendelete.app.domain.model.SortOrder
import com.opendelete.app.work.ReminderScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ConfigUiState(
    val loadingBuckets: Boolean = true,
    val buckets: List<Bucket> = emptyList(),
    val settings: AppSettings = AppSettings()
)

/** Compartilhado entre Onboarding e Configurações. */
class ConfigViewModel(private val container: AppContainer) : ViewModel() {

    private val store = container.settingsStore
    private val repo = container.repository
    private val buckets = MutableStateFlow<List<Bucket>?>(null)

    val state: StateFlow<ConfigUiState> = combine(store.settings, buckets) { s, b ->
        ConfigUiState(loadingBuckets = b == null, buckets = b.orEmpty(), settings = s)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ConfigUiState())

    /** Recarrega a lista de pastas (contagem sempre inclui fotos e vídeos). */
    fun reloadBuckets() {
        viewModelScope.launch {
            val s = store.current()
            val list = repo.listBuckets(includeVideos = true)
            buckets.value = list
            // Primeira configuração: pré-seleciona Câmera e Capturas de tela.
            if (!s.onboardingDone && s.selectedBucketIds.isEmpty()) {
                val defaults = list.filter { it.name.lowercase() in DEFAULT_BUCKET_NAMES }.map { it.id }.toSet()
                if (defaults.isNotEmpty()) store.update { it.copy(selectedBucketIds = defaults) }
            }
        }
    }

    fun toggleBucket(id: String) = updateSettings {
        val set = it.selectedBucketIds
        it.copy(selectedBucketIds = if (id in set) set - id else set + id)
    }

    fun setIncludeVideos(value: Boolean) = updateSettings { it.copy(includeVideos = value) }

    fun setSortOrder(order: SortOrder) = updateSettings { it.copy(sortOrder = order) }

    fun setReminderEnabled(value: Boolean) = updateSettings(reschedule = true) { it.copy(reminderEnabled = value) }

    fun setReminderDay(day: Int) = updateSettings(reschedule = true) { it.copy(reminderDay = day.coerceIn(1, 7)) }

    fun setReminderTime(hour: Int, minute: Int) = updateSettings(reschedule = true) {
        it.copy(reminderHour = hour.coerceIn(0, 23), reminderMinute = minute.coerceIn(0, 59))
    }

    fun runReminderNow() = ReminderScheduler.runNow(container.app)

    suspend fun resetKept(): Int = repo.resetKept()

    suspend fun completeOnboarding() {
        store.update {
            it.copy(
                onboardingDone = true,
                cycleStartedAt = if (it.cycleStartedAt == 0L) System.currentTimeMillis() else it.cycleStartedAt
            )
        }
    }

    private fun updateSettings(reschedule: Boolean = false, transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            val updated = store.update(transform)
            if (reschedule) ReminderScheduler.apply(container.app, updated)
        }
    }

    private companion object {
        val DEFAULT_BUCKET_NAMES = setOf("camera", "screenshots")
    }
}
