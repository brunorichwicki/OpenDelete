package com.opendelete.app.data

import androidx.room.withTransaction
import com.opendelete.app.data.db.AppDatabase
import com.opendelete.app.data.db.ReviewedMediaEntity
import com.opendelete.app.data.db.UndoEntity
import com.opendelete.app.domain.model.CycleStats
import com.opendelete.app.domain.model.ReviewStatus
import com.opendelete.app.domain.model.UndoAction
import kotlinx.coroutines.flow.Flow

/** Abstração do armazenamento local (Room em produção, implementação em memória nos testes). */
interface ReviewStore {
    suspend fun <T> transaction(block: suspend () -> T): T
    suspend fun reviewedIds(): Set<Long>
    suspend fun get(id: Long): ReviewedMediaEntity?
    suspend fun byStatus(status: ReviewStatus): List<ReviewedMediaEntity>
    fun observeQueued(): Flow<List<ReviewedMediaEntity>>
    suspend fun upsert(entity: ReviewedMediaEntity)
    suspend fun delete(id: Long)
    suspend fun deleteIds(ids: List<Long>)
    suspend fun setStatus(ids: List<Long>, status: ReviewStatus, at: Long)
    suspend fun deleteKept(): Int
    suspend fun cycleStats(since: Long): CycleStats
    suspend fun pushUndo(mediaStoreId: Long, action: UndoAction, at: Long, limit: Int)
    suspend fun popUndo(): UndoEntity?
    suspend fun deleteUndoFor(ids: List<Long>)
    fun observeUndoCount(): Flow<Int>
}

/** Limite de variáveis do SQLite (999): listas grandes vão em blocos. */
private const val SQL_CHUNK = 500

class RoomReviewStore(private val db: AppDatabase) : ReviewStore {
    private val review = db.reviewDao()
    private val undo = db.undoDao()

    override suspend fun <T> transaction(block: suspend () -> T): T = db.withTransaction { block() }

    override suspend fun reviewedIds(): Set<Long> = review.allIds().toHashSet()

    override suspend fun get(id: Long): ReviewedMediaEntity? = review.get(id)

    override suspend fun byStatus(status: ReviewStatus): List<ReviewedMediaEntity> =
        review.byStatus(status.name)

    override fun observeQueued(): Flow<List<ReviewedMediaEntity>> = review.observeQueued()

    override suspend fun upsert(entity: ReviewedMediaEntity) = review.upsert(entity)

    override suspend fun delete(id: Long) = review.delete(id)

    override suspend fun deleteIds(ids: List<Long>) {
        ids.chunked(SQL_CHUNK).forEach { review.deleteIds(it) }
    }

    override suspend fun setStatus(ids: List<Long>, status: ReviewStatus, at: Long) {
        ids.chunked(SQL_CHUNK).forEach { review.setStatus(it, status.name, at) }
    }

    override suspend fun deleteKept(): Int = review.deleteKept()

    override suspend fun cycleStats(since: Long): CycleStats = CycleStats(
        reviewed = review.countReviewedSince(since),
        trashedCount = review.countTrashedSince(since),
        freedBytes = review.trashedBytesSince(since)
    )

    override suspend fun pushUndo(mediaStoreId: Long, action: UndoAction, at: Long, limit: Int) {
        undo.insert(UndoEntity(mediaStoreId = mediaStoreId, action = action.name, createdAt = at))
        undo.prune(limit)
    }

    override suspend fun popUndo(): UndoEntity? {
        val last = undo.last() ?: return null
        undo.deleteSeq(last.seq)
        return last
    }

    override suspend fun deleteUndoFor(ids: List<Long>) {
        ids.chunked(SQL_CHUNK).forEach { undo.deleteFor(it) }
    }

    override fun observeUndoCount(): Flow<Int> = undo.observeCount()
}
