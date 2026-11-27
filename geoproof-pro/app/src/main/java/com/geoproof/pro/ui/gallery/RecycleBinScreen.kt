package com.geoproof.pro.ui.gallery

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.core.Formatters
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.ui.components.ConfirmDialog
import com.geoproof.pro.ui.components.EmptyState
import com.geoproof.pro.ui.components.FileThumb
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.appViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class RecycleBinViewModel(val c: AppContainer) : ViewModel() {
    val items = c.db.media().observeBin().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun restore(ids: List<Long>) = viewModelScope.launch { c.library.restore(ids) }
    fun delete(list: List<MediaEntity>, alsoDevice: Boolean) = viewModelScope.launch { c.library.deleteForever(list, alsoDevice) }
}

@Composable
fun RecycleBinScreen(onBack: () -> Unit) {
    val vm = appViewModel { RecycleBinViewModel(it) }
    val items by vm.items.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmOne by remember { mutableStateOf<MediaEntity?>(null) }
    val retention = settings?.recycleRetentionDays ?: 30
    Scaffold(topBar = {
        GpTopBar("Recycle bin", onBack, subtitle = if (retention > 0) "Items are deleted permanently after $retention days" else "Items are kept until you empty the bin") {
            IconButton(onClick = { vm.restore(items.map { it.id }) }, enabled = items.isNotEmpty()) { Icon(Icons.Filled.RestoreFromTrash, "Restore all") }
            IconButton(onClick = { confirmEmpty = true }, enabled = items.isNotEmpty()) { Icon(Icons.Filled.DeleteSweep, "Empty bin") }
        }
    }) { pad ->
        if (items.isEmpty()) Box(Modifier.padding(pad)) { EmptyState(Icons.Filled.DeleteSweep, "Recycle bin is empty", "Deleted photos and documents appear here so you can restore them.") }
        else LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            items(items, key = { it.id }) { m ->
                val days = m.deletedAt?.let { if (retention > 0) retention - ((System.currentTimeMillis() - it) / 86_400_000L).toInt() else null }
                ListItem(
                    headlineContent = { Text(m.displayName, maxLines = 1) },
                    supportingContent = { Text("${m.type.label} · ${Formatters.fileSize(m.sizeBytes)}" + (days?.let { " · ${it.coerceAtLeast(0)} day(s) left" } ?: "")) },
                    leadingContent = { FileThumb(m.thumbFileName?.let { File(context.filesDir, "library/$it") }, Modifier.size(52.dp).clip(RoundedCornerShape(8.dp))) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { vm.restore(listOf(m.id)) }) { Icon(Icons.Filled.Restore, "Restore") }
                            IconButton(onClick = { confirmOne = m }) { Icon(Icons.Filled.DeleteForever, "Delete permanently") }
                        }
                    },
                )
            }
        }
    }
    if (confirmEmpty) ConfirmDialog("Empty recycle bin?", "${items.size} item(s) will be permanently deleted from GeoProof. Copies already saved to the device gallery are kept.", "Delete all", true, { confirmEmpty = false }) { vm.delete(items, false) }
    confirmOne?.let { m -> ConfirmDialog("Delete permanently?", "\"${m.displayName}\" cannot be restored afterwards.", "Delete", true, { confirmOne = null }) { vm.delete(listOf(m), false) } }
}
