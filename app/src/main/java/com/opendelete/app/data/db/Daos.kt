package com.opendelete.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ReviewDao {
    @Query("SELECT mediaStoreId FROM reviewed_media")
    suspend fun allIds(): List<Long>

    @Query("SELECT * FROM reviewed_media WHERE mediaStoreId = :id")
    suspend fun get(id: Long): ReviewedMediaEntity?

    @Query("SELECT * FROM reviewed_media WHERE status = :status ORDER BY reviewedAt DESC")
    suspend fun byStatus(status: String): List<ReviewedMediaEntity>

    @Query("SELECT * FROM reviewed_media WHERE status = 'QUEUED_FOR_DELETE'")
    fun observeQueued(): Flow<List<ReviewedMediaEntity>>

    @Upsert
    suspend fun upsert(entity: ReviewedMediaEntity)

    @Query("DELETE FROM reviewed_media WHERE mediaStoreId = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM reviewed_media WHERE mediaStoreId IN (:ids)")
    suspend fun deleteIds(ids: List<Long>)

    @Query("UPDATE reviewed_media SET status = :status, reviewedAt = :at WHERE mediaStoreId IN (:ids)")
    suspend fun setStatus(ids: List<Long>, status: String, at: Long)

    @Query("DELETE FROM reviewed_media WHERE status = 'KEPT'")
    suspend fun deleteKept(): Int

    @Query("SELECT COUNT(*) FROM reviewed_media WHERE reviewedAt >= :since")
    suspend fun countReviewedSince(since: Long): Int

    @Query("SELECT COUNT(*) FROM reviewed_media WHERE status = 'TRASHED' AND reviewedAt >= :since")
    suspend fun countTrashedSince(since: Long): Int

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM reviewed_media WHERE status = 'TRASHED' AND reviewedAt >= :since")
    suspend fun trashedBytesSince(since: Long): Long
}

@Dao
interface UndoDao {
    @Insert
    suspend fun insert(entity: UndoEntity)

    @Query("SELECT * FROM undo_stack ORDER BY seq DESC LIMIT 1")
    suspend fun last(): UndoEntity?

    @Query("DELETE FROM undo_stack WHERE seq = :seq")
    suspend fun deleteSeq(seq: Long)

    @Query("DELETE FROM undo_stack WHERE seq NOT IN (SELECT seq FROM undo_stack ORDER BY seq DESC LIMIT :limit)")
    suspend fun prune(limit: Int)

    @Query("DELETE FROM undo_stack WHERE mediaStoreId IN (:ids)")
    suspend fun deleteFor(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM undo_stack")
    fun observeCount(): Flow<Int>
}
