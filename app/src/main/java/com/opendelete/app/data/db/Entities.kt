package com.opendelete.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "reviewed_media", indices = [Index("status")])
data class ReviewedMediaEntity(
    @PrimaryKey val mediaStoreId: Long,
    val bucketId: String,
    val bucketName: String,
    val dateAdded: Long,
    val sizeBytes: Long,
    val mimeType: String,
    /** Nome de [com.opendelete.app.domain.model.ReviewStatus]. */
    val status: String,
    val reviewedAt: Long
)

@Entity(tableName = "undo_stack")
data class UndoEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val mediaStoreId: Long,
    /** Nome de [com.opendelete.app.domain.model.UndoAction]. */
    val action: String,
    val createdAt: Long
)
