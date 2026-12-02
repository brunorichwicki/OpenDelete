package com.opendelete.app.ui

import android.content.Context
import coil3.request.ImageRequest
import coil3.size.Precision
import com.opendelete.app.data.media.MediaUris

/**
 * Pedidos de imagem centralizados: o card e o pre-fetch usam exatamente o mesmo pedido
 * (mesma chave de cache de memória). Nunca decodifica em resolução original.
 */
object ImageRequests {

    fun deck(context: Context, id: Long, mimeType: String, width: Int, height: Int): ImageRequest =
        ImageRequest.Builder(context)
            .data(MediaUris.of(id, mimeType))
            .size(width.coerceAtLeast(1), height.coerceAtLeast(1))
            .precision(Precision.INEXACT)
            .build()

    /** Camada de zoom: 2x a tela, carregada só quando o usuário amplia a foto. */
    fun zoom(context: Context, id: Long, mimeType: String, width: Int, height: Int): ImageRequest =
        deck(context, id, mimeType, width * 2, height * 2)

    fun thumbnail(context: Context, id: Long, mimeType: String): ImageRequest =
        deck(context, id, mimeType, THUMB_PX, THUMB_PX)

    private const val THUMB_PX = 256
}
