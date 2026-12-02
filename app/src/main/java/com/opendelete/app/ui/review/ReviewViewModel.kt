package com.opendelete.app.ui.review

import android.app.PendingIntent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opendelete.app.di.AppContainer
import com.opendelete.app.domain.model.ReviewStatus
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ReviewCell(
    val id: Long,
    val mimeType: String,
    val sizeBytes: Long,
    /** true = resgatado (KEPT) nesta tela; false = continua na fila de exclusão. */
    val rescued: Boolean
)

data class ReviewUiState(
    val loading: Boolean = true,
    val cells: List<ReviewCell> = emptyList(),
    val sending: Boolean = false
) {
    val queuedCount: Int get() = cells.count { !it.rescued }
    val queuedBytes: Long get() = cells.filter { !it.rescued }.sumOf { it.sizeBytes }
}

sealed interface ReviewEvent {
    data class LaunchTrash(val intent: PendingIntent) : ReviewEvent
    data class Message(val text: String) : ReviewEvent
    data object Finished : ReviewEvent
}

class ReviewViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository
    private val mutex = Mutex()
    private var pendingBatch: List<Long> = emptyList()

    private val _state = MutableStateFlow(ReviewUiState())
    val state: StateFlow<ReviewUiState> = _state.asStateFlow()

    private val _events = Channel<ReviewEvent>(Channel.BUFFERED)
    val events: Flow<ReviewEvent> = _events.receiveAsFlow()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            mutex.withLock {
                repo.reconcile()
                val rows = repo.queuedSnapshot()
                _state.update {
                    it.copy(
                        loading = false,
                        cells = rows.map { r -> ReviewCell(r.mediaStoreId, r.mimeType, r.sizeBytes, rescued = false) }
                    )
                }
            }
        }
    }

    /** Tocar numa miniatura: resgata (KEPT) ou devolve à fila (QUEUED_FOR_DELETE). */
    fun toggle(id: Long) {
        val cell = _state.value.cells.firstOrNull { it.id == id } ?: return
        val rescued = !cell.rescued
        _state.update { s -> s.copy(cells = s.cells.map { if (it.id == id) it.copy(rescued = rescued) else it }) }
        viewModelScope.launch {
            mutex.withLock {
                repo.setReviewStatus(id, if (rescued) ReviewStatus.KEPT else ReviewStatus.QUEUED_FOR_DELETE)
            }
        }
    }

    fun send() {
        if (_state.value.sending) return
        _state.update { it.copy(sending = true) }
        viewModelScope.launch {
            mutex.withLock {
                val settings = container.settingsStore.current()
                val candidates = repo.prepareTrashBatch(settings)
                val expected = _state.value.queuedCount
                if (candidates.isEmpty()) {
                    _state.update { it.copy(sending = false) }
                    _events.send(ReviewEvent.Message("Nenhum item válido para enviar"))
                    return@withLock
                }
                val skipped = expected - candidates.size
                if (skipped > 0) {
                    _events.send(
                        ReviewEvent.Message("$skipped itens ignorados (pasta fora da seleção ou já removidos)")
                    )
                }
                try {
                    val intent = container.trashRequester.create(candidates)
                    pendingBatch = candidates.map { it.id }
                    _events.send(ReviewEvent.LaunchTrash(intent))
                } catch (e: Exception) {
                    pendingBatch = emptyList()
                    _state.update { it.copy(sending = false) }
                    _events.send(ReviewEvent.Message("Falha ao criar o pedido da Lixeira: ${e.message ?: e.javaClass.simpleName}"))
                }
            }
        }
    }

    /** Resultado da confirmação do sistema. Só marca TRASHED com RESULT_OK. */
    fun onTrashResult(confirmed: Boolean) {
        viewModelScope.launch {
            mutex.withLock {
                val ids = pendingBatch
                pendingBatch = emptyList()
                if (confirmed && ids.isNotEmpty()) {
                    repo.confirmTrashed(ids)
                    _events.send(ReviewEvent.Message("${ids.size} itens enviados para a Lixeira do Android"))
                }
                val rows = repo.queuedSnapshot()
                val stillQueued = rows.map { it.mediaStoreId }.toHashSet()
                _state.update { s ->
                    s.copy(
                        sending = false,
                        // Mantém os resgatados visíveis; remove os que foram para a Lixeira.
                        cells = s.cells.filter { it.rescued || it.id in stillQueued }
                    )
                }
                if (confirmed && rows.isEmpty()) _events.send(ReviewEvent.Finished)
            }
        }
    }
}
