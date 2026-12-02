package com.opendelete.app.ui.onboarding

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.opendelete.app.di.AppContainer
import com.opendelete.app.ui.MediaAccess
import com.opendelete.app.ui.MediaPermissions
import com.opendelete.app.ui.config.ConfigUiState
import com.opendelete.app.ui.config.ConfigViewModel
import com.opendelete.app.ui.config.InfoCard
import com.opendelete.app.ui.config.SectionTitle
import com.opendelete.app.ui.config.SortOrderRow
import com.opendelete.app.ui.config.SwitchRow
import com.opendelete.app.ui.config.folderItems
import com.opendelete.app.ui.theme.OdColors
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(container: AppContainer, onDone: () -> Unit) {
    val context = LocalContext.current
    val vm: ConfigViewModel = viewModel(factory = viewModelFactory { initializer { ConfigViewModel(container) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var access by remember { mutableStateOf(MediaPermissions.access(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = MediaPermissions.access(context) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = MediaPermissions.access(context)
    }
    LaunchedEffect(access) { if (access == MediaAccess.FULL) vm.reloadBuckets() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        if (access != MediaAccess.FULL) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("OpenDelete", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Text(
                    "Revise a galeria com gestos: esquerda marca para apagar, direita mantém. " +
                        "Nada é apagado até você enviar o lote para a Lixeira do Android.",
                    color = OdColors.Muted,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(24.dp))
                if (access == MediaAccess.PARTIAL) {
                    InfoCard(
                        "Você concedeu acesso limitado. Para listar as pastas, permita o acesso a " +
                            "TODAS as fotos e vídeos em Configurações > Permissões > Fotos e vídeos."
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                        )
                    }) { Text("Abrir configurações do app") }
                    Spacer(Modifier.height(8.dp))
                }
                Button(onClick = { launcher.launch(MediaPermissions.requestList) }) {
                    Text("Permitir acesso às fotos")
                }
            }
        } else {
            FolderSelection(state = state, vm = vm, onStart = { scope.launch { vm.completeOnboarding(); onDone() } })
        }
    }
}

@Composable
private fun ColumnScope.FolderSelection(state: ConfigUiState, vm: ConfigViewModel, onStart: () -> Unit) {
        Text(
            "Escolha as pastas",
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp)
        )
        Text(
            "Só as pastas marcadas entram na revisão.",
            color = OdColors.Muted,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            folderItems(state, vm::toggleBucket)
            item(key = "options") {
                Column {
                    SectionTitle("Opções")
                    SwitchRow(
                        title = "Incluir vídeos",
                        subtitle = "Mostra o primeiro quadro de cada vídeo",
                        checked = state.settings.includeVideos,
                        onChange = vm::setIncludeVideos
                    )
                    SortOrderRow(state.settings.sortOrder, vm::setSortOrder)
                }
            }
        }
        val count = state.settings.selectedBucketIds.size
        Button(
            onClick = onStart,
            enabled = count > 0,
            modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp)
        ) {
            Text(if (count == 0) "Selecione ao menos 1 pasta" else "Começar ($count pastas)")
        }
}
