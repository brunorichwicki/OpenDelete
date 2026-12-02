package com.opendelete.app.domain.model

/** Estado gravado no Room. UNREVIEWED não é gravado: é a ausência de linha. */
enum class ReviewStatus { KEPT, QUEUED_FOR_DELETE, TRASHED }

enum class UndoAction { KEEP, QUEUE_DELETE }

enum class SortOrder { OLDEST_FIRST, NEWEST_FIRST }

/** Item da MediaStore (somente leitura). Sem tipos Android para ser testável na JVM. */
data class MediaItem(
    val id: Long,
    val bucketId: String,
    val bucketName: String,
    val relativePath: String,
    val displayName: String,
    val dateAddedSec: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val isPending: Boolean = false
) {
    val isVideo: Boolean get() = mimeType.startsWith("video/")
    val isImage: Boolean get() = mimeType.startsWith("image/")
}

data class Bucket(
    val id: String,
    val name: String,
    val relativePath: String,
    val imageCount: Int,
    val videoCount: Int
) {
    fun count(includeVideos: Boolean): Int = imageCount + if (includeVideos) videoCount else 0
}

data class AppSettings(
    val selectedBucketIds: Set<String> = emptySet(),
    val includeVideos: Boolean = false,
    val sortOrder: SortOrder = SortOrder.OLDEST_FIRST,
    val onboardingDone: Boolean = false,
    val reminderEnabled: Boolean = false,
    /** 1 = segunda ... 7 = domingo (java.time.DayOfWeek). */
    val reminderDay: Int = 7,
    val reminderHour: Int = 19,
    val reminderMinute: Int = 0,
    /** Início do ciclo atual (epoch ms). */
    val cycleStartedAt: Long = 0L
)

data class CycleStats(
    val reviewed: Int,
    val trashedCount: Int,
    val freedBytes: Long
)

data class TrashCandidate(
    val id: Long,
    val mimeType: String,
    val sizeBytes: Long
)
