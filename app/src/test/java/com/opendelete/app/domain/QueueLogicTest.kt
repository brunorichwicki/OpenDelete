package com.opendelete.app.domain

import com.opendelete.app.data.photo
import com.opendelete.app.domain.model.SortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueLogicTest {

    private val buckets = setOf("cam", "shots")

    @Test
    fun ocultos_porNomeOuPasta() {
        assertTrue(QueueLogic.isHidden(photo(1, name = ".thumb.jpg")))
        assertTrue(QueueLogic.isHidden(photo(2, path = "DCIM/.thumbnails/")))
        assertTrue(QueueLogic.isHidden(photo(3, path = "Pictures/.trash/sub/")))
        assertFalse(QueueLogic.isHidden(photo(4, path = "DCIM/Camera/")))
    }

    @Test
    fun buildQueue_filtraWhitelistPendentesOcultosMimeERevisados() {
        val items = listOf(
            photo(1),
            photo(2, bucket = "whatsapp"),          // fora da whitelist
            photo(3, pending = true),               // arquivo temporário
            photo(4, name = ".nomedia.jpg"),        // oculto
            photo(5, mime = "video/mp4"),           // vídeo com vídeos desligados
            photo(6, mime = "application/pdf"),     // não é mídia
            photo(7, bucket = "shots"),
            photo(8)                                // já revisado
        )
        val queue = QueueLogic.buildQueue(items, setOf(8L), buckets, includeVideos = false, order = SortOrder.OLDEST_FIRST)
        assertEquals(listOf(1L, 7L), queue.map { it.id })
    }

    @Test
    fun buildQueue_incluiVideosQuandoHabilitado() {
        val items = listOf(photo(1), photo(2, mime = "video/mp4"))
        val queue = QueueLogic.buildQueue(items, emptySet(), buckets, includeVideos = true, order = SortOrder.OLDEST_FIRST)
        assertEquals(listOf(1L, 2L), queue.map { it.id })
    }

    @Test
    fun buildQueue_ordenacaoComDesempatePorId() {
        val items = listOf(photo(3, date = 100), photo(1, date = 200), photo(2, date = 100))
        val oldest = QueueLogic.buildQueue(items, emptySet(), buckets, false, SortOrder.OLDEST_FIRST)
        val newest = QueueLogic.buildQueue(items, emptySet(), buckets, false, SortOrder.NEWEST_FIRST)
        assertEquals(listOf(2L, 3L, 1L), oldest.map { it.id })
        assertEquals(listOf(1L, 3L, 2L), newest.map { it.id })
    }

    @Test
    fun missingIds_retornaSoOsQueSumiram() {
        assertEquals(listOf(2L, 4L), QueueLogic.missingIds(listOf(1L, 2L, 3L, 4L), setOf(1L, 3L)))
    }

    @Test
    fun trashCandidates_exigeExistirEEstarNaWhitelist() {
        val current = mapOf(
            1L to photo(1),
            2L to photo(2, bucket = "whatsapp"),
            4L to photo(4, mime = "video/mp4", size = 5_000)
        )
        val result = QueueLogic.trashCandidates(listOf(1L, 2L, 3L, 4L), current, buckets)
        assertEquals(listOf(1L, 4L), result.map { it.id })
        assertEquals("video/mp4", result[1].mimeType)
        assertEquals(5_000L, result[1].sizeBytes)
    }
}
