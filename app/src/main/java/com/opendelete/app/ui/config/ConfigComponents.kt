package com.opendelete.app.ui.config

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opendelete.app.domain.model.SortOrder
import com.opendelete.app.ui.theme.OdColors

@Composable
fun SectionTitle(text: String) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp)
    )
}

/** Lista de pastas com contagem e checkbox (usada no Onboarding e nas Configurações). */
fun LazyListScope.folderItems(state: ConfigUiState, onToggle: (String) -> Unit) {
    if (state.loadingBuckets) {
        item(key = "folders_loading") {
            Text("Lendo pastas da galeria…", color = OdColors.Muted, modifier = Modifier.padding(16.dp))
        }
        return
    }
    if (state.buckets.isEmpty()) {
        item(key = "folders_empty") {
            Text("Nenhuma pasta com fotos encontrada.", color = OdColors.Muted, modifier = Modifier.padding(16.dp))
        }
        return
    }
    items(state.buckets, key = { "bucket_" + it.id }) { bucket ->
        val selected = bucket.id in state.settings.selectedBucketIds
        val count = bucket.count(state.settings.includeVideos)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle(bucket.id) }
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = selected, onCheckedChange = { onToggle(bucket.id) })
            Column(modifier = Modifier.weight(1f)) {
                Text(bucket.name, color = Color.White, fontSize = 15.sp)
                Text(bucket.relativePath, color = OdColors.Muted, fontSize = 12.sp)
            }
            Text("$count", color = OdColors.Muted, fontSize = 14.sp, modifier = Modifier.padding(end = 12.dp))
        }
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, color = OdColors.Muted, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortOrderRow(order: SortOrder, onChange: (SortOrder) -> Unit) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = order == SortOrder.OLDEST_FIRST,
            onClick = { onChange(SortOrder.OLDEST_FIRST) },
            label = { Text("Mais antigas primeiro") }
        )
        FilterChip(
            selected = order == SortOrder.NEWEST_FIRST,
            onClick = { onChange(SortOrder.NEWEST_FIRST) },
            label = { Text("Mais novas primeiro") }
        )
    }
}

private val DAY_LABELS = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayOfWeekRow(selectedDay: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        DAY_LABELS.forEachIndexed { index, label ->
            val day = index + 1
            FilterChip(
                selected = selectedDay == day,
                onClick = { onSelect(day) },
                label = { Text(label) }
            )
        }
    }
}

@Composable
fun InfoCard(text: String) {
    Text(
        text = text,
        color = Color(0xFFCBD5E1),
        fontSize = 13.sp,
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(OdColors.Panel)
            .padding(12.dp)
    )
}

@Composable
fun HSpace(width: Int) = Spacer(Modifier.width(width.dp))
