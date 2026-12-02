package com.opendelete.app.ui.deck

import android.app.Activity
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil3.SingletonImageLoader
import com.opendelete.app.di.AppContainer
import com.opendelete.app.domain.model.CycleStats
import com.opendelete.app.ui.Format
import com.opendelete.app.ui.ImageRequests
import com.opendelete.app.ui.MediaAccess
import com.opendelete.app.ui.MediaPermissions
import com.opendelete.app.ui.theme.OdColors

private const val PREFETCH_COUNT = 4

@Composable
fun DeckScreen(
    container: AppContainer,
    onOpenReview: () -> Unit,
    onOpenSettings: () -> Unit,
    onNeedPermission: () -> Unit
) {
    val vm: DeckViewModel = viewModel(factory = viewModelFactory { initializer { DeckViewModel(container) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val trash by vm.trash.collectAsStateWithLifecycle()
    val canUndo by vm.canUndo.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current

    // Retomada: a cada volta ao app, confere permissão, reconcilia e recarrega a fila.
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (MediaPermissions.access(context) != MediaAccess.FULL) onNeedPermission() else vm.refresh()
    }

    // Decodificação proporcional à tela (nunca resolução original).
    val metrics = context.resources.displayMetrics
    val decodeW = metrics.widthPixels
    val decodeH = metrics.heightPixels

    // Pre-fetch das próximas 4 com o MESMO pedido do card (acerta o cache de memória).
    val loader = remember { SingletonImageLoader.get(context) }
    val upcoming = state.visible.drop(1).take(PREFETCH_COUNT)
    LaunchedEffect(upcoming.map { it.id }) {
        upcoming.forEach { loader.enqueue(ImageRequests.deck(context, it.id, it.mimeType, decodeW, decodeH)) }
    }

    // Ao sair com lote pendente: oferece enviar à Lixeira (o sistema não permite isso ao fechar o app).
    var showExitDialog by remember { mutableStateOf(false) }
    BackHandler(enabled = trash.count > 0) { showExitDialog = true }

    val current = state.visible.firstOrNull()
    val next = state.visible.getOrNull(1)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        TopBar(
            remaining = state.remaining,
            metadata = current?.let { Format.metadata(it) },
            trash = trash,
            onOpenReview = onOpenReview,
            onOpenSettings = onOpenSettings
        )
        if (state.queuedAtStart > 0 && trash.count > 0) {
            PendingBatchBanner(
                count = trash.count,
                bytes = trash.bytes,
                onReview = onOpenReview,
                onDismiss = vm::dismissBanner
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            when {
                state.loading -> CircularProgressIndicator()
                state.noFolders -> EmptyMessage(
                    title = "Nenhuma pasta selecionada",
                    body = "Escolha as pastas que deseja revisar.",
                    action = "Abrir configurações",
                    onAction = onOpenSettings
                )
                current == null -> DoneContent(
                    stats = state.stats,
                    trashCount = trash.count,
                    trashBytes = trash.bytes,
                    onReview = onOpenReview,
                    onSettings = onOpenSettings,
                    onNewCycle = vm::startNewCycle
                )
                else -> {
                    if (next != null) {
                        key(next.id) { StaticCard(next, decodeW, decodeH) }
                    }
                    key(current.id) {
                        SwipeCard(
                            item = current,
                            decodeWidth = decodeW,
                            decodeHeight = decodeH,
                            onSwiped = { keep -> if (keep) vm.keep() else vm.delete() }
                        )
                    }
                }
            }
        }

        if (current != null && !state.loading) {
            BottomBar(
                canUndo = canUndo,
                onDelete = {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    vm.delete()
                },
                onUndo = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    vm.undo()
                },
                onKeep = {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    vm.keep()
                }
            )
        } else {
            Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
        }
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text("Lote pendente") },
            text = {
                Text(
                    "Enviar ${trash.count} itens (${Format.bytes(trash.bytes)}) para a Lixeira do Android agora? " +
                        "Se sair, eles continuam na fila e nada é apagado."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showExitDialog = false
                    onOpenReview()
                }) { Text("Revisar e enviar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showExitDialog = false
                    (context as? Activity)?.finish()
                }) { Text("Sair") }
            }
        )
    }
}

@Composable
private fun TopBar(
    remaining: Int,
    metadata: String?,
    trash: TrashSummary,
    onOpenReview: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "$remaining restantes",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (trash.count > 0) Color(0x33EF4444) else OdColors.Panel)
                    .border(1.dp, if (trash.count > 0) OdColors.Delete else OdColors.PanelBorder, RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenReview)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = OdColors.Delete, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Lixeira: ${trash.count} • ${Format.bytes(trash.bytes)}",
                    color = Color.White,
                    fontSize = 13.sp
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "Configurações", tint = Color.White)
            }
        }
        Text(
            text = metadata ?: " ",
            color = OdColors.Muted,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PendingBatchBanner(count: Int, bytes: Long, onReview: () -> Unit, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(OdColors.Panel)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Lote pendente: $count itens (${Format.bytes(bytes)})",
            color = Color.White,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onReview) { Text("Revisar") }
        IconButton(onClick = onDismiss) {
            Icon(Icons.Filled.Close, contentDescription = "Fechar aviso", tint = OdColors.Muted)
        }
    }
}

@Composable
private fun BottomBar(canUndo: Boolean, onDelete: () -> Unit, onUndo: () -> Unit, onKeep: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        RoundAction(Icons.Filled.Delete, "Apagar", OdColors.Delete, diameter = 72, enabled = true, onClick = onDelete)
        RoundAction(Icons.Filled.Refresh, "Desfazer", Color.White, diameter = 56, enabled = canUndo, onClick = onUndo)
        RoundAction(Icons.Filled.Check, "Manter", OdColors.Keep, diameter = 72, enabled = true, onClick = onKeep)
    }
}

@Composable
private fun RoundAction(
    icon: ImageVector,
    label: String,
    color: Color,
    diameter: Int,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(diameter.dp)
                .clip(CircleShape)
                .background(OdColors.Panel)
                .border(2.dp, if (enabled) color else OdColors.PanelBorder, CircleShape)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = if (enabled) color else OdColors.PanelBorder, modifier = Modifier.size((diameter / 2.4f).dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, color = if (enabled) OdColors.Muted else OdColors.PanelBorder, fontSize = 12.sp)
    }
}

@Composable
private fun EmptyMessage(title: String, body: String, action: String, onAction: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, color = OdColors.Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun DoneContent(
    stats: CycleStats?,
    trashCount: Int,
    trashBytes: Long,
    onReview: () -> Unit,
    onSettings: () -> Unit,
    onNewCycle: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
        if (trashCount > 0) {
            Text("Fila revisada", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "Falta enviar $trashCount itens (${Format.bytes(trashBytes)}) para a Lixeira do Android.",
                color = OdColors.Muted,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onReview) { Text("Revisar e apagar lote") }
        } else {
            DoneSummary(stats, onSettings, onNewCycle)
        }
    }
}

@Composable
private fun DoneSummary(stats: CycleStats?, onSettings: () -> Unit, onNewCycle: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Galeria 100% em dia", color = OdColors.Keep, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        if (stats != null) {
            StatLine("Revisados neste ciclo", "${stats.reviewed}")
            StatLine("Enviados à Lixeira", "${stats.trashedCount}")
            StatLine("Espaço liberado", Format.bytes(stats.freedBytes))
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "Modo semanal: configure um lembrete para revisar só as fotos novas.",
            color = OdColors.Muted,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Button(onClick = onSettings) { Text("Configurar lembrete semanal") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onNewCycle) { Text("Zerar estatísticas do ciclo") }
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(modifier = Modifier.width(280.dp).padding(vertical = 4.dp)) {
        Text(label, color = OdColors.Muted, modifier = Modifier.weight(1f))
        Text(value, color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}
