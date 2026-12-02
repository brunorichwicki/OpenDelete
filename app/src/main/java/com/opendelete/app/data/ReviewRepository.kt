package com.opendelete.app.data

import com.opendelete.app.data.db.ReviewedMediaEntity
import com.opendelete.app.data.media.MediaSource
import com.opendelete.app.domain.QueueLogic
import com.opendelete.app.domain.model.AppSettings
import com.opendelete.app.domain.model.Bucket
import com.opendelete.app.domain.model.CycleStats
import com.opendelete.app.domain.model.MediaItem
import com.opendelete.app.domain.model.ReviewStatus
import com.opendelete.app.domain.model.TrashCandidate
import com.opendelete.app.domain.model.UndoAction
import kotlinx.coroutines.flow.Flow

/**
 * Orquestra fila, ações, desfazer, reconciliação e lote da Lixeira.
 * Nunca escreve em arquivos de mídia (Regra de Ouro): só lê a MediaStore e grava no Room.
 */
class ReviewRepository(
    private val media: MediaSource,
    private val store: ReviewStore,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    suspend fun listBuckets(includeVideos: Boolean): List<Bucket> = media.listBuckets(includeVideos)

    /** Fila pendente nas pastas selecionadas, sem nenhum item já revisado (retomada automática). */
    suspend fun loadQueue(settings: AppSettings): List<MediaItem> {
        if (settings.selectedBucketIds.isEmpty()) return emptyList()
        val items = media.queryMedia(settings.selectedBucketIds, settings.includeVideos)
        return QueueLogic.buildQueue(
            items = items,
            reviewedIds = store.reviewedIds(),
            bucketIds = settings.selectedBucketIds,
            includeVideos = settings.includeVideos,
            order = settings.sortOrder
        )
    }

    suspend fun countPending(settings: AppSettings): Int = loadQueue(settings).size

    suspend fun keep(item: MediaItem) = record(item, ReviewStatus.KEPT, UndoAction.KEEP)

    suspend fun queueDelete(item: MediaItem) =
        record(item, ReviewStatus.QUEUED_FOR_DELETE, UndoAction.QUEUE_DELETE)

    private suspend fun record(item: MediaItem, status: ReviewStatus, action: UndoAction) {
        val now = clock()
        store.transaction {
            store.upsert(
                ReviewedMediaEntity(
                    mediaStoreId = item.id,
                    bucketId = item.bucketId,
                    bucketName = item.bucketName,
                    dateAdded = item.dateAddedSec,
                    sizeBytes = item.sizeBytes,
                    mimeType = item.mimeType,
                    status = status.name,
                    reviewedAt = now
                )
            )
            store.pushUndo(item.id, action, now, QueueLogic.UNDO_LIMIT)
        }
    }

    /**
     * Desfaz a última ação: remove a linha do Room (item volta a UNREVIEWED) e devolve
     * o item atual da MediaStore para voltar ao topo da tela. Null se a pilha estiver vazia
     * ou se o arquivo não existir mais.
     */
    suspend fun undo(): MediaItem? {
        val entry = store.transaction {
            val last = store.popUndo()
            if (last != null) {
                val row = store.get(last.mediaStoreId)
                // Itens já enviados à Lixeira não voltam por aqui (recuperação é pela Lixeira).
                if (row != null && row.status != ReviewStatus.TRASHED.name) {
                    store.delete(last.mediaStoreId)
                }
            }
            last
        } ?: return null
        return media.lookup(listOf(entry.mediaStoreId))[entry.mediaStoreId]
    }

    fun observeQueued(): Flow<List<ReviewedMediaEntity>> = store.observeQueued()

    fun observeUndoCount(): Flow<Int> = store.observeUndoCount()

    suspend fun queuedSnapshot(): List<ReviewedMediaEntity> = store.byStatus(ReviewStatus.QUEUED_FOR_DELETE)

    /** Remove da fila de exclusão itens que não existem mais na MediaStore. Retorna quantos. */
    suspend fun reconcile(): Int {
        val queued = store.byStatus(ReviewStatus.QUEUED_FOR_DELETE).map { it.mediaStoreId }
        if (queued.isEmpty()) return 0
        val existing = media.lookup(queued).keys
        val missing = QueueLogic.missingIds(queued, existing)
        if (missing.isNotEmpty()) {
            store.transaction {
                store.deleteIds(missing)
                store.deleteUndoFor(missing)
            }
        }
        return missing.size
    }

    /** Lista revalidada para o createTrashRequest (existe na MediaStore e está na whitelist). */
    suspend fun prepareTrashBatch(settings: AppSettings): List<TrashCandidate> {
        reconcile()
        val queued = store.byStatus(ReviewStatus.QUEUED_FOR_DELETE).map { it.mediaStoreId }
        if (queued.isEmpty()) return emptyList()
        val current = media.lookup(queued)
        return QueueLogic.trashCandidates(queued, current, settings.selectedBucketIds)
    }

    /** Chamar somente após RESULT_OK da confirmação do sistema. */
    suspend fun confirmTrashed(ids: List<Long>) {
        if (ids.isEmpty()) return
        val now = clock()
        store.transaction {
            store.setStatus(ids, ReviewStatus.TRASHED, now)
            store.deleteUndoFor(ids)
        }
    }

    /** Usado na tela de Revisão: alterna entre KEPT (resgatado) e QUEUED_FOR_DELETE. */
    suspend fun setReviewStatus(id: Long, status: ReviewStatus) {
        store.setStatus(listOf(id), status, clock())
    }

    /** Apaga só o histórico de itens MANTIDOS; fila e Lixeira não são afetadas. */
    suspend fun resetKept(): Int = store.deleteKept()

    suspend fun cycleStats(since: Long): CycleStats = store.cycleStats(since)
}
