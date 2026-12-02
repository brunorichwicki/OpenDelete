package com.opendelete.app.domain

import com.opendelete.app.domain.model.MediaItem
import com.opendelete.app.domain.model.SortOrder
import com.opendelete.app.domain.model.TrashCandidate

/** Regras puras da fila (CLAUDE.md seções 2.5, 5.1, 5.3 e 5.4). */
object QueueLogic {

    /** Tamanho máximo da pilha de desfazer. */
    const val UNDO_LIMIT = 30

    /** Nome iniciado por "." ou qualquer segmento do caminho iniciado por ".". */
    fun isHidden(item: MediaItem): Boolean =
        item.displayName.startsWith(".") || isHiddenPath(item.relativePath)

    fun isHiddenPath(relativePath: String): Boolean =
        relativePath.split('/').any { it.startsWith(".") }

    fun isSupportedMime(mimeType: String, includeVideos: Boolean): Boolean =
        mimeType.startsWith("image/") || (includeVideos && mimeType.startsWith("video/"))

    fun isEligible(item: MediaItem, bucketIds: Set<String>, includeVideos: Boolean): Boolean =
        item.bucketId in bucketIds &&
            !item.isPending &&
            !isHidden(item) &&
            isSupportedMime(item.mimeType, includeVideos)

    /** Fila pendente: elegíveis, sem nenhum ID já revisado, ordenados por data (desempate por ID). */
    fun buildQueue(
        items: List<MediaItem>,
        reviewedIds: Set<Long>,
        bucketIds: Set<String>,
        includeVideos: Boolean,
        order: SortOrder
    ): List<MediaItem> {
        val eligible = items.filter { it.id !in reviewedIds && isEligible(it, bucketIds, includeVideos) }
        val comparator = compareBy<MediaItem>({ it.dateAddedSec }, { it.id })
        return when (order) {
            SortOrder.OLDEST_FIRST -> eligible.sortedWith(comparator)
            SortOrder.NEWEST_FIRST -> eligible.sortedWith(comparator.reversed())
        }
    }

    /** IDs marcados para apagar que não existem mais na MediaStore. */
    fun missingIds(queuedIds: Collection<Long>, existingIds: Set<Long>): List<Long> =
        queuedIds.filter { it !in existingIds }

    /**
     * Revalidação antes da Lixeira: só entram itens que ainda existem na MediaStore
     * e cuja pasta atual está na whitelist.
     */
    fun trashCandidates(
        queuedIds: List<Long>,
        current: Map<Long, MediaItem>,
        bucketIds: Set<String>
    ): List<TrashCandidate> = queuedIds.mapNotNull { id ->
        val item = current[id] ?: return@mapNotNull null
        if (item.bucketId !in bucketIds || isHidden(item)) {
            null
        } else {
            TrashCandidate(item.id, item.mimeType, item.sizeBytes)
        }
    }
}
