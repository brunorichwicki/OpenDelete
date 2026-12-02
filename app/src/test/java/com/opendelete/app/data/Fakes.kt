package com.opendelete.app.data

import com.opendelete.app.data.db.ReviewedMediaEntity
import com.opendelete.app.data.db.UndoEntity
import com.opendelete.app.data.media.MediaSource
import com.opendelete.app.domain.model.Bucket
import com.opendelete.app.domain.model.CycleStats
import com.opendelete.app.domain.model.MediaItem
import com.opendelete.app.domain.model.ReviewStatus
import com.opendelete.app.domain.model.UndoAction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** MediaStore em memória. Itens removidos de [items] simulam exclusão externa. */
class FakeMediaSource(initial: List<MediaItem> = emptyList()) : MediaSource {
    val items = initial.toMutableList()

    override suspend fun listBuckets(includeVideos: Boolean): List<Bucket> =
        items.groupBy { it.bucketId }.map { (id, list) ->
            Bucket(id, list.first().bucketName, list.first().relativePath, list.count { it.isImage }, list.count { it.isVideo })
        }

    override suspend fun queryMedia(bucketIds: Set<String>, includeVideos: Boolean): List<MediaItem> =
        items.filter { it.bucketId in bucketIds && (it.isImage || (includeVideos && it.isVideo)) && !it.isPending }

    override suspend fun lookup(ids: Collection<Long>): Map<Long, MediaItem> =
        items.filter { it.id in ids }.associateBy { it.id }
}

/** Mesmo contrato do RoomReviewStore (incluindo a poda da pilha de desfazer). */
class FakeReviewStore : ReviewStore {
    val rows = LinkedHashMap<Long, ReviewedMediaEntity>()
    val undo = mutableListOf<UndoEntity>()
    private var seq = 0L
    private val queuedFlow = MutableStateFlow<List<ReviewedMediaEntity>>(emptyList())
    private val undoCount = MutableStateFlow(0)

    private fun emit() {
        queuedFlow.value = rows.values.filter { it.status == ReviewStatus.QUEUED_FOR_DELETE.name }
        undoCount.value = undo.size
    }

    override suspend fun <T> transaction(block: suspend () -> T): T = block()
    override suspend fun reviewedIds(): Set<Long> = rows.keys.toSet()
    override suspend fun get(id: Long): ReviewedMediaEntity? = rows[id]
    override suspend fun byStatus(status: ReviewStatus): List<ReviewedMediaEntity> =
        rows.values.filter { it.status == status.name }
    override fun observeQueued(): Flow<List<ReviewedMediaEntity>> = queuedFlow
    override suspend fun upsert(entity: ReviewedMediaEntity) { rows[entity.mediaStoreId] = entity; emit() }
    override suspend fun delete(id: Long) { rows.remove(id); emit() }
    override suspend fun deleteIds(ids: List<Long>) { ids.forEach { rows.remove(it) }; emit() }
    override suspend fun setStatus(ids: List<Long>, status: ReviewStatus, at: Long) {
        ids.forEach { id -> rows[id]?.let { rows[id] = it.copy(status = status.name, reviewedAt = at) } }
        emit()
    }
    override suspend fun deleteKept(): Int {
        val kept = rows.values.filter { it.status == ReviewStatus.KEPT.name }.map { it.mediaStoreId }
        kept.forEach { rows.remove(it) }
        emit()
        return kept.size
    }
    override suspend fun cycleStats(since: Long): CycleStats {
        val inCycle = rows.values.filter { it.reviewedAt >= since }
        val trashed = inCycle.filter { it.status == ReviewStatus.TRASHED.name }
        return CycleStats(inCycle.size, trashed.size, trashed.sumOf { it.sizeBytes })
    }
    override suspend fun pushUndo(mediaStoreId: Long, action: UndoAction, at: Long, limit: Int) {
        undo.add(UndoEntity(++seq, mediaStoreId, action.name, at))
        while (undo.size > limit) undo.removeAt(0)
        emit()
    }
    override suspend fun popUndo(): UndoEntity? {
        val last = undo.removeLastOrNull()
        emit()
        return last
    }
    override suspend fun deleteUndoFor(ids: List<Long>) { undo.removeAll { it.mediaStoreId in ids }; emit() }
    override fun observeUndoCount(): Flow<Int> = undoCount
}

fun photo(
    id: Long,
    bucket: String = "cam",
    date: Long = id,
    size: Long = 1_000L,
    mime: String = "image/jpeg",
    name: String = "IMG_$id.jpg",
    path: String = "DCIM/Camera/",
    pending: Boolean = false
) = MediaItem(
    id = id,
    bucketId = bucket,
    bucketName = bucket,
    relativePath = path,
    displayName = name,
    dateAddedSec = date,
    sizeBytes = size,
    mimeType = mime,
    isPending = pending
)
