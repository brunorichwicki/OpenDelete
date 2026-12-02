package com.opendelete.app.ui.review

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil3.compose.AsyncImage
import com.opendelete.app.di.AppContainer
import com.opendelete.app.ui.Format
import com.opendelete.app.ui.ImageRequests
import com.opendelete.app.ui.theme.OdColors

@Composable
fun ReviewScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: ReviewViewModel = viewModel(factory = viewModelFactory { initializer { ReviewViewModel(container) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        vm.onTrashResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            when (event) {
                is ReviewEvent.LaunchTrash ->
                    trashLauncher.launch(IntentSenderRequest.Builder(event.intent.intentSender).build())
                is ReviewEvent.Message ->
                    Toast.makeText(context, event.text, Toast.LENGTH_LONG).show()
                ReviewEvent.Finished -> onBack()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = Color.White)
            }
            Column {
                Text("Fila de exclusão", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Toque numa foto para resgatá-la", color = OdColors.Muted, fontSize = 12.sp)
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when {
                state.loading -> CircularProgressIndicator()
                state.cells.isEmpty() -> Text(
                    "Nenhum item marcado para apagar.",
                    color = OdColors.Muted,
                    textAlign = TextAlign.Center
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(state.cells, key = { it.id }) { cell ->
                        ReviewThumb(cell = cell, onClick = { vm.toggle(cell.id) })
                    }
                }
            }
        }

        Button(
            onClick = vm::send,
            enabled = state.queuedCount > 0 && !state.sending,
            colors = ButtonDefaults.buttonColors(containerColor = OdColors.Delete, contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(12.dp)
                .height(56.dp)
        ) {
            Text(
                text = if (state.queuedCount == 0) {
                    "Nada para enviar"
                } else {
                    "Enviar ${state.queuedCount} itens para a Lixeira do Android (Liberar ${Format.bytes(state.queuedBytes)})"
                },
                textAlign = TextAlign.Center,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun ReviewThumb(cell: ReviewCell, onClick: () -> Unit) {
    val context = LocalContext.current
    val request = remember(cell.id) { ImageRequests.thumbnail(context, cell.id, cell.mimeType) }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clickable(onClick = onClick)
            .then(if (cell.rescued) Modifier else Modifier.border(2.dp, OdColors.Delete))
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (cell.rescued) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0x99000000)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = "Resgatada", tint = OdColors.Keep, modifier = Modifier.size(36.dp))
            }
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(OdColors.Delete),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Delete, contentDescription = "Marcada para apagar", tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
        if (cell.mimeType.startsWith("video/")) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "Vídeo",
                tint = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(18.dp)
            )
        }
    }
}
