package com.opendelete.app.ui.deck

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opendelete.app.di.AppContainer
import com.opendelete.app.domain.model.CycleStats
import com.opendelete.app.domain.model.MediaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class DeckUiState(
    val loading: Boolean = true,
    /** Item atual + próximos (no máximo 6) para render e pre-fetch. */
    val visible: List<MediaItem> = emptyList(),
    val remaining: Int = 0,
    val noFolders: Boolean = false,
    val stats: CycleStats? = null,
    /** Itens na fila de exclusão quando o app foi aberto (banner de lote pendente). */
    val queuedAtStart: Int = 0
)

data class TrashSummary(val count: Int = 0, val bytes: Long = 0L)

class DeckViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository
    private val store = container.settingsStore

    /** Serializa gravações e recargas: desfazer nunca roda antes da ação que ele desfaz. */
    private val mutex = Mutex()
    private val pending = ArrayDeque<MediaItem>()
    /** IDs tratados nesta sessão; evita que uma recarga concorrente devolva um item já decidido. */
    private val handled = HashSet<Long>()
    private var firstLoad = true

    private val _state = MutableStateFlow(DeckUiState())
    val state: StateFlow<DeckUiState> = _state.asStateFlow()

    val trash: StateFlow<TrashSummary> = repo.observeQueued()
        .map { rows -> TrashSummary(rows.size, rows.sumOf { it.sizeBytes }) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, TrashSummary())

    val canUndo: StateFlow<Boolean> = repo.observeUndoCount()
        .map { it > 0 }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        viewModelScope.launch {
            store.settings
                .map { Triple(it.selectedBucketIds, it.includeVideos, it.sortOrder) }
                .distinctUntilChanged()
                .drop(1)
                .collect { refresh() }
        }
    }

    /** Reconcilia e recarrega a fila (ao abrir/voltar ao app e ao mudar pastas/ordem/vídeos). */
    fun refresh() {
        viewModelScope.launch {
            mutex.withLock {
                val settings = store.current()
                repo.reconcile()
                val queue = repo.loadQueue(settings).filter { it.id !in handled }
                pending.clear()
                pending.addAll(queue)
                val stats = if (queue.isEmpty()) repo.cycleStats(settings.cycleStartedAt) else null
                val queuedAtStart = if (firstLoad) repo.queuedSnapshot().size else _state.value.queuedAtStart
                firstLoad = false
                _state.update {
                    it.copy(
                        loading = false,
                        noFolders = settings.selectedBucketIds.isEmpty(),
                        stats = stats,
                        queuedAtStart = queuedAtStart
                    )
                }
                publish()
            }
        }
    }

    fun keep() = act(keep = true)

    fun delete() = act(keep = false)

    private fun act(keep: Boolean) {
        val item = pending.removeFirstOrNull() ?: return
        handled += item.id
        publish()
        viewModelScope.launch {
            mutex.withLock {
                if (keep) repo.keep(item) else repo.queueDelete(item)
                if (pending.isEmpty()) {
                    val stats = repo.cycleStats(store.current().cycleStartedAt)
                    _state.update { it.copy(stats = stats) }
                }
            }
        }
    }

    fun undo() {
        viewModelScope.launch {
            mutex.withLock {
                val item = repo.undo() ?: return@withLock
                handled -= item.id
                pending.removeAll { it.id == item.id }
                pending.addFirst(item)
                publish()
            }
        }
    }

    fun startNewCycle() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            store.update { it.copy(cycleStartedAt = now) }
            val stats = repo.cycleStats(now)
            _state.update { it.copy(stats = stats) }
        }
    }

    fun dismissBanner() = _state.update { it.copy(queuedAtStart = 0) }

    private fun publish() {
        _state.update { it.copy(visible = pending.take(VISIBLE_COUNT), remaining = pending.size) }
    }

    private companion object {
        const val VISIBLE_COUNT = 6
    }
}
