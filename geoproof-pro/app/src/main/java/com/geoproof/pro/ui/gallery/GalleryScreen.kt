package com.geoproof.pro.ui.gallery

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FilterFrames
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geoproof.pro.core.Formatters
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.ui.components.ChoiceDialog
import com.geoproof.pro.ui.components.EmptyState
import com.geoproof.pro.ui.components.FileThumb
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.ProgressDialog
import com.geoproof.pro.ui.components.TextInputDialog
import com.geoproof.pro.ui.components.appViewModel
import com.geoproof.pro.ui.theme.GpColors
import java.io.File

@Composable
fun MediaTile(item: MediaEntity, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val context = LocalContext.current
    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
        .then(if (selected) Modifier.border(3.dp, GpColors.Teal, RoundedCornerShape(10.dp)) else Modifier)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        val thumb = item.thumbFileName?.let { File(context.filesDir, "library/$it") }
        if (thumb != null) FileThumb(thumb, Modifier.fillMaxSize())
        else Icon(if (item.type == MediaType.TEXT) Icons.Filled.Description else Icons.Filled.PictureAsPdf, null, Modifier.align(Alignment.Center).size(36.dp), tint = MaterialTheme.colorScheme.outline)
        Row(Modifier.align(Alignment.BottomStart).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (item.latitude != null) Badge(Icons.Filled.LocationOn)
            if (item.type == MediaType.FRAMED_PHOTO) Badge(Icons.Filled.FilterFrames)
            if (item.type == MediaType.PDF) Text("PDF·${item.pageCount}", Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xCC000000)).padding(horizontal = 4.dp),
                color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
        if (item.favorite) Icon(Icons.Filled.Favorite, null, Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp), tint = Color(0xFFFF6B6B))
        if (selecting) Icon(Icons.Filled.CheckCircle, null, Modifier.align(Alignment.TopStart).padding(4.dp).size(20.dp), tint = if (selected) GpColors.Teal else Color.White.copy(alpha = 0.6f))
    }
}

@Composable
private fun Badge(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Icon(icon, null, Modifier.clip(CircleShape).background(Color(0xCC000000)).padding(3.dp).size(12.dp), tint = Color.White)
}

@Composable
fun MediaRow(item: MediaEntity, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val context = LocalContext.current
    ListItem(
        headlineContent = { Text(item.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text("${item.type.label} · ${Formatters.fileSize(item.sizeBytes)} · ${Formatters.date(item.createdAt, com.geoproof.pro.core.DateFormatChoice.D_MMM_YYYY)}" + (item.address?.let { " · $it" } ?: ""), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                item.thumbFileName?.let { FileThumb(File(context.filesDir, "library/$it"), Modifier.fillMaxSize()) }
                    ?: Icon(Icons.Filled.Description, null, Modifier.align(Alignment.Center))
            }
        },
        trailingContent = { if (selecting) Checkbox(selected, { onClick() }) else if (item.favorite) Icon(Icons.Filled.Favorite, null, tint = Color(0xFFFF6B6B)) },
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
    )
}

@Composable
fun GalleryScreen(
    initialCategory: GalleryCategory,
    initialProject: Long?,
    onOpen: (MediaEntity, GalleryFilter) -> Unit,
    onBatch: (List<Long>) -> Unit,
    onRecycleBin: () -> Unit,
    onPdfTools: () -> Unit,
    onBack: (() -> Unit)? = null,
    pickMode: Boolean = false,
    onPicked: (Long) -> Unit = {},
) {
    val vm = appViewModel(key = "gallery:$initialCategory:$initialProject:$pickMode") { GalleryViewModel(it, initialCategory, initialProject) }
    val items by vm.items.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val host = remember { SnackbarHostState() }
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) { msg?.let { host.showSnackbar(it); vm.message.value = null } }
    var searching by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var projectMenu by remember { mutableStateOf(false) }
    var moveDialog by remember { mutableStateOf(false) }
    var shareDialog by remember { mutableStateOf(false) }
    var mergeDialog by remember { mutableStateOf(false) }
    val selecting = selection.isNotEmpty()
    val grid = settings?.galleryGrid ?: true
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { if (it.isNotEmpty()) vm.importImages(it) }

    Scaffold(
        topBar = {
            if (selecting) TopAppBar(
                title = { Text("${selection.size} selected") },
                navigationIcon = { IconButton(onClick = vm::clearSelection) { Icon(Icons.Filled.Close, "Clear selection") } },
                actions = {
                    IconButton(onClick = vm::selectAll) { Icon(Icons.Filled.SelectAll, "Select all") }
                    IconButton(onClick = { shareDialog = true }) { Icon(Icons.Filled.Share, "Share") }
                    val sel = vm.selectedItems()
                    if (sel.all { it.mimeType.startsWith("image/") }) IconButton(onClick = { onBatch(selection.toList()); vm.clearSelection() }) { Icon(Icons.Filled.FilterFrames, "Apply frame / branding") }
                    if (sel.size >= 2 && sel.all { it.type == MediaType.PDF }) IconButton(onClick = { mergeDialog = true }) { Icon(Icons.Filled.CallMerge, "Merge PDFs") }
                    IconButton(onClick = { moveDialog = true }) { Icon(Icons.Filled.DriveFileMove, "Move to project") }
                    IconButton(onClick = { vm.exportToDevice(selection, settings?.stripLocationOnShare == true) }) { Icon(Icons.Filled.SaveAlt, "Save to device") }
                    IconButton(onClick = { vm.delete(selection) }) { Icon(Icons.Filled.Delete, "Delete") }
                },
            ) else GpTopBar(if (pickMode) "Choose a photo" else "Gallery", onBack, subtitle = "${items.size} item(s)") {
                IconButton(onClick = { searching = !searching; if (!searching) vm.setQuery("") }) { Icon(Icons.Filled.Search, "Search") }
                IconButton(onClick = vm::toggleGrid) { Icon(if (grid) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView, "Toggle view") }
                Box {
                    IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
                    DropdownMenu(sortMenu, { sortMenu = false }) {
                        SortBy.entries.forEach { s -> DropdownMenuItem({ Text(s.label + if (filter.sort == s) "  ✓" else "") }, { vm.setSort(s); sortMenu = false }) }
                    }
                }
                if (!pickMode) {
                    IconButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Filled.AddPhotoAlternate, "Import photos") }
                    IconButton(onClick = onRecycleBin) { Icon(Icons.Filled.DeleteOutline, "Recycle bin") }
                }
            }
        },
        snackbarHost = { SnackbarHost(host) },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (searching) OutlinedTextField(filter.query, vm::setQuery, leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true,
                placeholder = { Text("Name, address, remarks, OCR text, ref. no.") }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(GalleryCategory.entries) { c -> FilterChip(filter.category == c, { vm.setCategory(c) }, label = { Text(c.label) }) }
                item {
                    Box {
                        FilterChip(filter.projectId != null, { projectMenu = true }, label = { Text(filter.projectId?.let { id -> projects.firstOrNull { it.id == id }?.name } ?: "All projects") })
                        DropdownMenu(projectMenu, { projectMenu = false }) {
                            DropdownMenuItem({ Text("All projects") }, { vm.setProject(null); projectMenu = false })
                            projects.forEach { p -> DropdownMenuItem({ Text(p.name) }, { vm.setProject(p.id); projectMenu = false }) }
                        }
                    }
                }
                if (!pickMode) item { FilterChip(false, onPdfTools, label = { Text("PDF tools") }, leadingIcon = { Icon(Icons.Filled.PictureAsPdf, null, Modifier.size(16.dp)) }) }
            }
            val visible = if (pickMode) items.filter { it.mimeType.startsWith("image/") } else items
            if (visible.isEmpty()) {
                EmptyState(Icons.Filled.PhotoLibrary, if (filter.query.isBlank()) "Nothing here yet" else "No matches", if (filter.query.isBlank()) "Photos, scans and PDFs you create appear here. Everything is stored on this device." else "Try a different search.")
            } else if (grid) {
                LazyVerticalGrid(GridCells.Adaptive(108.dp), contentPadding = PaddingValues(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(visible, key = { it.id }) { m ->
                        MediaTile(m, m.id in selection, selecting, onClick = { if (pickMode) onPicked(m.id) else if (selecting) vm.toggle(m.id) else onOpen(m, filter) }, onLongClick = { if (!pickMode) vm.toggle(m.id) })
                    }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(visible, key = { it.id }) { m ->
                        MediaRow(m, m.id in selection, selecting, onClick = { if (pickMode) onPicked(m.id) else if (selecting) vm.toggle(m.id) else onOpen(m, filter) }, onLongClick = { if (!pickMode) vm.toggle(m.id) })
                    }
                }
            }
        }
    }
    if (moveDialog) ChoiceDialog("Move to project", listOf<com.geoproof.pro.data.db.ProjectEntity?>(null) + projects, null, { it?.name ?: "No project" }, { moveDialog = false }) { p -> vm.move(selection, p?.id) }
    if (shareDialog) ShareOptionsDialog(settings?.stripLocationOnShare == true, { shareDialog = false }) { loc, all -> vm.shareIntent(selection, loc, all)?.let { context.startActivity(it) }; vm.clearSelection() }
    if (mergeDialog) TextInputDialog("Merged PDF name", "Merged_${System.currentTimeMillis() / 1000}", onDismiss = { mergeDialog = false }) { vm.mergePdfs(selection, it) }
    busy?.let { ProgressDialog(it, null) }
}

@Composable
fun ShareOptionsDialog(defaultStripLocation: Boolean, onDismiss: () -> Unit, onShare: (stripLocation: Boolean, stripAll: Boolean) -> Unit) {
    var loc by remember { mutableStateOf(defaultStripLocation) }
    var all by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share") },
        text = {
            Column {
                Text("Shared copies are prepared separately; your library files are not changed.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(loc || all, { loc = it }, enabled = !all); Text("Remove GPS location metadata") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(all, { all = it }); Text("Remove all sensitive metadata") }
                Text("Visible stamps or frames drawn on the image are part of the picture and are not removed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onShare(loc || all, all); onDismiss() }) { Text("Share") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
