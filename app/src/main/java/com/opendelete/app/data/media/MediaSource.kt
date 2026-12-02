package com.opendelete.app.data.media

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.provider.BaseColumns
import android.provider.MediaStore
import com.opendelete.app.domain.QueueLogic
import com.opendelete.app.domain.model.Bucket
import com.opendelete.app.domain.model.MediaItem
import com.opendelete.app.domain.model.TrashCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Leitura da MediaStore. Interface para permitir uma implementação falsa nos testes. */
interface MediaSource {
    suspend fun listBuckets(includeVideos: Boolean): List<Bucket>
    suspend fun queryMedia(bucketIds: Set<String>, includeVideos: Boolean): List<MediaItem>
    /** Itens que ainda existem (a MediaStore já oculta pendentes e itens na lixeira). */
    suspend fun lookup(ids: Collection<Long>): Map<Long, MediaItem>
}

object MediaUris {
    /** URI de conteúdo da MediaStore (nunca caminho de arquivo). */
    fun of(id: Long, mimeType: String): Uri {
        val base = if (mimeType.startsWith("video/")) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        }
        return ContentUris.withAppendedId(base, id)
    }
}

/** Único ponto do app que cria um pedido de exclusão: sempre via Lixeira do sistema. */
class TrashRequester(private val resolver: ContentResolver) {
    fun create(candidates: List<TrashCandidate>): PendingIntent {
        val uris = candidates.map { MediaUris.of(it.id, it.mimeType) }
        return MediaStore.createTrashRequest(resolver, uris, true)
    }
}

class MediaStoreSource(private val resolver: ContentResolver) : MediaSource {

    private val collection: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

    private val projection = arrayOf(
        BaseColumns._ID,
        MediaStore.MediaColumns.BUCKET_ID,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.DATE_ADDED,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.IS_PENDING
    )

    private fun typeSelection(includeVideos: Boolean): String {
        val col = MediaStore.Files.FileColumns.MEDIA_TYPE
        val image = MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
        val video = MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
        return if (includeVideos) "$col IN ($image, $video)" else "$col = $image"
    }

    override suspend fun listBuckets(includeVideos: Boolean): List<Bucket> = withContext(Dispatchers.IO) {
        // Sempre conta fotos e vídeos; a tela decide o que exibir.
        val items = query(typeSelection(true), emptyArray())
        items.asSequence()
            .filter { it.bucketId.isNotEmpty() && !it.isPending && !QueueLogic.isHidden(it) }
            .groupBy { it.bucketId }
            .map { (id, list) ->
                val first = list.first()
                Bucket(
                    id = id,
                    name = first.bucketName,
                    relativePath = first.relativePath,
                    imageCount = list.count { it.isImage },
                    videoCount = list.count { it.isVideo }
                )
            }
            .filter { it.count(includeVideos) > 0 }
            .sortedByDescending { it.count(includeVideos) }
    }

    override suspend fun queryMedia(bucketIds: Set<String>, includeVideos: Boolean): List<MediaItem> =
        withContext(Dispatchers.IO) {
            if (bucketIds.isEmpty()) return@withContext emptyList()
            val ids = bucketIds.toList()
            val placeholders = ids.joinToString(",") { "?" }
            val selection = "${typeSelection(includeVideos)} AND " +
                "${MediaStore.MediaColumns.BUCKET_ID} IN ($placeholders) AND " +
                "${MediaStore.MediaColumns.IS_PENDING} = 0"
            query(selection, ids.toTypedArray())
        }

    override suspend fun lookup(ids: Collection<Long>): Map<Long, MediaItem> = withContext(Dispatchers.IO) {
        val out = HashMap<Long, MediaItem>(ids.size * 2)
        ids.distinct().chunked(500).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val selection = "${typeSelection(true)} AND ${BaseColumns._ID} IN ($placeholders)"
            query(selection, chunk.map { it.toString() }.toTypedArray()).forEach { out[it.id] = it }
        }
        out
    }

    private fun query(selection: String, args: Array<String>): List<MediaItem> {
        val out = ArrayList<MediaItem>()
        try {
            resolver.query(collection, projection, selection, args, null)?.use { c ->
                val iId = c.getColumnIndexOrThrow(BaseColumns._ID)
                val iBucket = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
                val iBucketName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val iDate = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val iW = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                val iH = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                val iDur = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
                val iPending = c.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_PENDING)
                while (c.moveToNext()) {
                    out += MediaItem(
                        id = c.getLong(iId),
                        bucketId = c.getString(iBucket) ?: "",
                        bucketName = c.getString(iBucketName) ?: "(sem nome)",
                        relativePath = c.getString(iPath) ?: "",
                        displayName = c.getString(iName) ?: "",
                        dateAddedSec = c.getLong(iDate),
                        sizeBytes = c.getLong(iSize),
                        mimeType = c.getString(iMime) ?: "",
                        width = c.getInt(iW),
                        height = c.getInt(iH),
                        durationMs = c.getLong(iDur),
                        isPending = c.getInt(iPending) == 1
                    )
                }
            }
        } catch (e: SecurityException) {
            // Sem permissão: retorna vazio (a UI trata o estado de permissão).
        }
        return out
    }
}
