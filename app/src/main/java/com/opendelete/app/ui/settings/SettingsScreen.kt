package com.opendelete.app.ui.settings

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.opendelete.app.di.AppContainer
import com.opendelete.app.ui.Format
import com.opendelete.app.ui.config.ConfigViewModel
import com.opendelete.app.ui.config.DayOfWeekRow
import com.opendelete.app.ui.config.InfoCard
import com.opendelete.app.ui.config.SectionTitle
import com.opendelete.app.ui.config.SortOrderRow
import com.opendelete.app.ui.config.SwitchRow
import com.opendelete.app.ui.config.folderItems
import com.opendelete.app.ui.theme.OdColors
import com.opendelete.app.work.Notifications
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: ConfigViewModel = viewModel(factory = viewModelFactory { initializer { ConfigViewModel(container) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var showTimePicker by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.reloadBuckets() }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            Toast.makeText(context, "Sem permissão de notificação o lembrete não aparece", Toast.LENGTH_LONG).show()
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
            Text("Configurações", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            item(key = "title_folders") { SectionTitle("Pastas monitoradas") }
            folderItems(state, vm::toggleBucket)

            item(key = "queue_options") {
                Column {
                    SectionTitle("Fila")
                    SwitchRow(
                        title = "Incluir vídeos",
                        subtitle = "Mostra o primeiro quadro de cada vídeo",
                        checked = state.settings.includeVideos,
                        onChange = vm::setIncludeVideos
                    )
                    SortOrderRow(state.settings.sortOrder, vm::setSortOrder)
                }
            }

            item(key = "reminder") {
                Column {
                    SectionTitle("Lembrete semanal")
                    SwitchRow(
                        title = "Avisar quando houver fotos novas",
                        subtitle = "Verificação local; notifica só se existirem itens não revisados",
                        checked = state.settings.reminderEnabled,
                        onChange = { enabled ->
                            if (enabled && !Notifications.canNotify(context)) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            vm.setReminderEnabled(enabled)
                        }
                    )
                    if (state.settings.reminderEnabled) {
                        DayOfWeekRow(state.settings.reminderDay, vm::setReminderDay)
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(onClick = { showTimePicker = true }) {
                                Text("Horário: " + Format.time(state.settings.reminderHour, state.settings.reminderMinute))
                            }
                            TextButton(onClick = {
                                vm.runReminderNow()
                                Toast.makeText(
                                    context,
                                    "Verificação iniciada: notifica só se houver itens novos",
                                    Toast.LENGTH_LONG
                                ).show()
                            }) { Text("Verificar agora") }
                        }
                        InfoCard("O Android pode atrasar o aviso alguns minutos por economia de bateria.")
                    }
                }
            }

            item(key = "history") {
                Column {
                    SectionTitle("Histórico")
                    Text(
                        "Apaga só o registro de fotos MANTIDAS, para refazer a varredura. " +
                            "Nenhum arquivo é alterado; a fila de exclusão é preservada.",
                        color = OdColors.Muted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    OutlinedButton(
                        onClick = { showResetDialog = true },
                        modifier = Modifier.padding(16.dp)
                    ) { Text("Resetar histórico de fotos mantidas", color = OdColors.Delete) }
                }
            }
        }
    }

    if (showTimePicker) {
        val pickerState = rememberTimePickerState(
            initialHour = state.settings.reminderHour,
            initialMinute = state.settings.reminderMinute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    vm.setReminderTime(pickerState.hour, pickerState.minute)
                    showTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancelar") } },
            text = { TimePicker(state = pickerState) }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Resetar fotos mantidas?") },
            text = { Text("Todas as fotos que você manteve voltam para a fila de revisão. Nenhum arquivo é alterado.") },
            confirmButton = {
                TextButton(onClick = {
                    showResetDialog = false
                    scope.launch {
                        val n = vm.resetKept()
                        Toast.makeText(context, "$n itens voltaram para a fila", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Resetar", color = OdColors.Delete) }
            },
            dismissButton = { TextButton(onClick = { showResetDialog = false }) { Text("Cancelar") } }
        )
    }
}
