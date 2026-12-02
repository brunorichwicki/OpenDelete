package com.opendelete.app.data

import com.opendelete.app.domain.QueueLogic
import com.opendelete.app.domain.model.AppSettings
import com.opendelete.app.domain.model.ReviewStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewRepositoryTest {

    private val settings = AppSettings(selectedBucketIds = setOf("cam"), onboardingDone = true)
    private var now = 1_000L

    private fun setup(vararg ids: Long): Triple<FakeMediaSource, FakeReviewStore, ReviewRepository> {
        val media = FakeMediaSource(ids.map { photo(it) })
        val store = FakeReviewStore()
        return Triple(media, store, ReviewRepository(media, store) { now })
    }

    @Test
    fun retomada_itensRevisadosNaoVoltamENovasFotosEntram() = runTest {
        val (media, _, repo) = setup(1, 2, 3)
        val q = repo.loadQueue(settings)
        repo.keep(q[0])
        repo.queueDelete(q[1])
        media.items += photo(4) // foto nova tirada com o app fechado
        // "Reabrir": nova leitura da fila a partir do armazenamento
        assertEquals(listOf(3L, 4L), repo.loadQueue(settings).map { it.id })
    }

    @Test
    fun manter_naoAlteraAMediaStore() = runTest {
        val (media, store, repo) = setup(1)
        val before = media.items.toList()
        repo.keep(repo.loadQueue(settings).first())
        assertEquals(before, media.items)
        assertEquals(ReviewStatus.KEPT.name, store.rows[1L]?.status)
    }

    @Test
    fun desfazer_apagarEManter_voltamParaUnreviewed() = runTest {
        val (_, store, repo) = setup(1, 2)
        val q = repo.loadQueue(settings)
        repo.queueDelete(q[0])
        repo.keep(q[1])

        assertEquals(2L, repo.undo()?.id)   // desfaz o Manter
        assertNull(store.rows[2L])
        assertEquals(1L, repo.undo()?.id)   // desfaz o Apagar
        assertNull(store.rows[1L])
        assertNull(repo.undo())             // pilha vazia
        assertEquals(listOf(1L, 2L), repo.loadQueue(settings).map { it.id })
    }

    @Test
    fun desfazer_limitadoA30Acoes() = runTest {
        val ids = (1L..35L).toList().toLongArray()
        val (_, store, repo) = setup(*ids)
        repo.loadQueue(settings).forEach { repo.keep(it) }
        assertEquals(QueueLogic.UNDO_LIMIT, store.undo.size)
        var undone = 0
        while (repo.undo() != null) undone++
        assertEquals(QueueLogic.UNDO_LIMIT, undone)
        // As 5 primeiras ações ficaram fora da pilha e continuam como KEPT.
        assertEquals(5, store.byStatus(ReviewStatus.KEPT).size)
    }

    @Test
    fun reconciliacao_removeDaFilaItensApagadosForaDoApp() = runTest {
        val (media, store, repo) = setup(1, 2, 3)
        val q = repo.loadQueue(settings)
        repo.queueDelete(q[0])
        repo.queueDelete(q[1])
        repo.keep(q[2])
        media.items.removeAll { it.id == 1L || it.id == 3L } // apagados externamente

        assertEquals(1, repo.reconcile())
        assertNull(store.rows[1L])                                   // removido da fila
        assertEquals(ReviewStatus.QUEUED_FOR_DELETE.name, store.rows[2L]?.status)
        assertEquals(ReviewStatus.KEPT.name, store.rows[3L]?.status) // KEPT não é tocado
        assertTrue(store.undo.none { it.mediaStoreId == 1L })
    }

    @Test
    fun lote_revalidaWhitelistEExistencia() = runTest {
        val media = FakeMediaSource(listOf(photo(1), photo(2), photo(3, bucket = "zap")))
        val store = FakeReviewStore()
        val repo = ReviewRepository(media, store) { now }
        val all = AppSettings(selectedBucketIds = setOf("cam", "zap"))
        repo.loadQueue(all).forEach { repo.queueDelete(it) }
        media.items.removeAll { it.id == 2L }

        // Usuário tirou "zap" da whitelist depois de marcar.
        val batch = repo.prepareTrashBatch(settings)
        assertEquals(listOf(1L), batch.map { it.id })
        assertEquals(ReviewStatus.QUEUED_FOR_DELETE.name, store.rows[3L]?.status) // segue na fila
    }

    @Test
    fun lote_marcaTrashedSoAposConfirmacaoELimpaUndo() = runTest {
        val (_, store, repo) = setup(1, 2)
        repo.loadQueue(settings).forEach { repo.queueDelete(it) }
        val batch = repo.prepareTrashBatch(settings)
        // Antes da confirmação nada muda
        assertEquals(2, store.byStatus(ReviewStatus.QUEUED_FOR_DELETE).size)

        now = 5_000L
        repo.confirmTrashed(batch.map { it.id })
        assertEquals(2, store.byStatus(ReviewStatus.TRASHED).size)
        assertTrue(store.undo.isEmpty())
        assertNull(repo.undo())
    }

    @Test
    fun revisao_alternaResgateEDevolucao() = runTest {
        val (_, store, repo) = setup(1)
        repo.queueDelete(repo.loadQueue(settings).first())
        repo.setReviewStatus(1L, ReviewStatus.KEPT)
        assertEquals(ReviewStatus.KEPT.name, store.rows[1L]?.status)
        repo.setReviewStatus(1L, ReviewStatus.QUEUED_FOR_DELETE)
        assertEquals(1, repo.queuedSnapshot().size)
    }

    @Test
    fun resetKept_apagaSoMantidas() = runTest {
        val (_, store, repo) = setup(1, 2, 3)
        val q = repo.loadQueue(settings)
        repo.keep(q[0])
        repo.queueDelete(q[1])
        repo.queueDelete(q[2])
        repo.confirmTrashed(listOf(3L))

        assertEquals(1, repo.resetKept())
        assertNull(store.rows[1L])
        assertEquals(ReviewStatus.QUEUED_FOR_DELETE.name, store.rows[2L]?.status)
        assertEquals(ReviewStatus.TRASHED.name, store.rows[3L]?.status)
        assertEquals(listOf(1L), repo.loadQueue(settings).map { it.id })
    }

    @Test
    fun estatisticasDoCiclo() = runTest {
        val media = FakeMediaSource(listOf(photo(1, size = 100), photo(2, size = 300), photo(3)))
        val store = FakeReviewStore()
        val repo = ReviewRepository(media, store) { now }
        now = 2_000L
        val q = repo.loadQueue(settings)
        repo.keep(q[0])
        repo.queueDelete(q[1])
        repo.confirmTrashed(listOf(2L))

        val stats = repo.cycleStats(since = 2_000L)
        assertEquals(2, stats.reviewed)
        assertEquals(1, stats.trashedCount)
        assertEquals(300L, stats.freedBytes)
        assertEquals(0, repo.cycleStats(since = 3_000L).reviewed)
    }

    @Test
    fun semPastasSelecionadas_filaVazia() = runTest {
        val (_, _, repo) = setup(1)
        assertTrue(repo.loadQueue(AppSettings()).isEmpty())
    }
}
