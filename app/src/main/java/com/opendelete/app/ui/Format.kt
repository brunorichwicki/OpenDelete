package com.opendelete.app.ui

import com.opendelete.app.domain.model.MediaItem
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Format {
    private val ptBr: Locale = Locale.forLanguageTag("pt-BR")
    private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", ptBr)

    fun bytes(bytes: Long): String {
        val mb = bytes / 1_048_576.0
        return if (mb >= 1024.0) {
            String.format(ptBr, "%.2f GB", mb / 1024.0)
        } else {
            String.format(ptBr, "%.1f MB", mb)
        }
    }

    fun date(epochSec: Long): String =
        Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault()).toLocalDate().format(dateFmt)

    fun duration(ms: Long): String {
        val totalSec = ms / 1000
        return String.format(ptBr, "%d:%02d", totalSec / 60, totalSec % 60)
    }

    fun time(hour: Int, minute: Int): String = String.format(ptBr, "%02d:%02d", hour, minute)

    fun metadata(item: MediaItem): String = buildString {
        append(date(item.dateAddedSec))
        append(" • ")
        append(item.bucketName)
        append(" • ")
        append(bytes(item.sizeBytes))
        if (item.isVideo && item.durationMs > 0) {
            append(" • ")
            append(duration(item.durationMs))
        }
    }
}
