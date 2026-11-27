package com.geoproof.pro.ui.frames

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.core.AppJson
import com.geoproof.pro.data.db.FrameAssetEntity
import com.geoproof.pro.data.db.FrameTemplateEntity
import com.geoproof.pro.frames.BuiltInFrame
import com.geoproof.pro.frames.BuiltInFrames
import com.geoproof.pro.frames.CustomFrameMode
import com.geoproof.pro.frames.CustomFrameSource
import com.geoproof.pro.frames.FrameCategory
import com.geoproof.pro.frames.FrameDocument
import com.geoproof.pro.frames.FrameResources
import com.geoproof.pro.ui.components.ChoiceDialog
import com.geoproof.pro.ui.components.ConfirmDialog
import com.geoproof.pro.ui.components.EmptyState
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.TextInputDialog
import com.geoproof.pro.ui.components.appViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FramesViewModel(val c: AppContainer) : ViewModel() {
    val custom = c.db.frameAssets().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val templates = c.db.frameTemplates().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val message = MutableStateFlow<String?>(null)

    fun import(uri: Uri) = viewModelScope.launch {
        runCatching { c.customFrames.import(uri, null) }
            .onSuccess { message.value = "Imported \"${it.name}\"" + if (!it.hasTransparency && it.mimeType != "image/jpeg") " (no transparent area found — use Background mode)" else "" }
            .onFailure { message.value = it.message ?: "Import failed" }
    }
    fun rename(a: FrameAssetEntity, n: String) = viewModelScope.launch { c.customFrames.rename(a, n) }
    fun duplicate(a: FrameAssetEntity) = viewModelScope.launch { c.customFrames.duplicate(a) }
    fun delete(a: FrameAssetEntity) = viewModelScope.launch { c.customFrames.delete(a) }
    fun recategorize(a: FrameAssetEntity, cat: FrameCategory) = viewModelScope.launch { c.customFrames.recategorize(a, cat.name) }
    fun useInCamera(key: String) = viewModelScope.launch { c.settings.update { it.copy(activeFrameKey = key) } }
    fun renameTemplate(t: FrameTemplateEntity, n: String) = viewModelScope.launch { c.db.frameTemplates().update(t.copy(name = n, updatedAt = System.currentTimeMillis())) }
    fun deleteTemplate(t: FrameTemplateEntity) = viewModelScope.launch { c.db.frameTemplates().delete(t) }
    fun duplicateTemplate(t: FrameTemplateEntity) = viewModelScope.launch { c.db.frameTemplates().insert(t.copy(id = 0, name = t.name + " copy", createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())) }
    suspend fun load(a: FrameAssetEntity): CustomFrameSource? = runCatching { c.customFrames.load(a, maxSide = 768) }.getOrNull()
    fun decode(t: FrameTemplateEntity): FrameDocument? = runCatching { AppJson.decodeFromString(FrameDocument.serializer(), t.configJson) }.getOrNull()
}

@Composable
fun CustomFrameThumb(vm: FramesViewModel, asset: FrameAssetEntity, modifier: Modifier = Modifier) {
    val src by produceState<CustomFrameSource?>(null, asset.id, asset.filePath) { value = vm.load(asset) }
    val doc = FrameDocument(frameKey = "custom:${asset.id}", customMode = if (asset.mimeType == "image/jpeg") CustomFrameMode.BACKGROUND else CustomFrameMode.OVERLAY)
    if (src != null) FramePreview(doc, FrameResources(src), modifier)
    else Box(modifier.height(120.dp), contentAlignment = Alignment.Center) { Text("…") }
}

private sealed interface FrameAction {
    data class BuiltIn(val f: BuiltInFrame) : FrameAction
    data class Custom(val a: FrameAssetEntity) : FrameAction
    data class Template(val t: FrameTemplateEntity) : FrameAction
}

@Composable
fun FramesScreen(
    onOpenEditor: (frameKey: String?, templateId: Long, imageUri: String?) -> Unit,
    onBatch: (List<Uri>) -> Unit,
    onOpenCameraFrame: () -> Unit,
    onPickFromGallery: (frameKey: String?, templateId: Long) -> Unit,
) {
    val vm = appViewModel { FramesViewModel(it) }
    val custom by vm.custom.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    var action by remember { mutableStateOf<FrameAction?>(null) }
    var pendingKey by remember { mutableStateOf<String?>(null) }
    var pendingTemplate by remember { mutableStateOf(-1L) }
    var renameAsset by remember { mutableStateOf<FrameAssetEntity?>(null) }
    var renameTemplate by remember { mutableStateOf<FrameTemplateEntity?>(null) }
    var deleteAsset by remember { mutableStateOf<FrameAssetEntity?>(null) }
    var categoryAsset by remember { mutableStateOf<FrameAssetEntity?>(null) }
    val host = remember { SnackbarHostState() }
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) { msg?.let { host.showSnackbar(it); vm.message.value = null } }

    val importFrame = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.import(it) } }
    val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { onOpenEditor(pendingKey, pendingTemplate, it.toString()) } }
    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris -> if (uris.isNotEmpty()) onBatch(uris) }

    Scaffold(
        topBar = { GpTopBar("Frames & branding", null) },
        snackbarHost = { SnackbarHost(host) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { pendingKey = null; pendingTemplate = -1; pickOne.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                icon = { Icon(Icons.Filled.AddPhotoAlternate, null) }, text = { Text("Frame a photo") })
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                listOf("Library", "My frames", "Templates").forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
            }
            when (tab) {
                0 -> LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.AssistChip(onClick = { pickMany.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                label = { Text("Batch apply") }, leadingIcon = { Icon(Icons.Filled.Collections, null) })
                            androidx.compose.material3.AssistChip(onClick = onOpenCameraFrame, label = { Text("Frame camera") }, leadingIcon = { Icon(Icons.Filled.CameraAlt, null) })
                        }
                    }
                    BuiltInFrames.byCategory().forEach { (cat, frames) ->
                        item(span = { GridItemSpan(maxLineSpan) }) { Text(cat.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(top = 8.dp)) }
                        items(frames, key = { it.key }) { f ->
                            FrameCard(f.name, "${f.preferredAspect.label} · ${f.fields.size} fields", onClick = { action = FrameAction.BuiltIn(f) }) {
                                FramePreview(FrameDocument(frameKey = "builtin:${f.key}", aspect = f.preferredAspect), FrameResources(), Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                1 -> Column(Modifier.fillMaxSize()) {
                    androidx.compose.material3.OutlinedButton(onClick = { importFrame.launch(arrayOf("image/png", "image/webp", "image/jpeg", "image/svg+xml")) }, modifier = Modifier.padding(12.dp)) {
                        Icon(Icons.Filled.FileUpload, null); Spacer(Modifier.width(8.dp)); Text("Import frame (PNG, WebP, JPG, SVG)")
                    }
                    if (custom.isEmpty()) EmptyState(Icons.Filled.Image, "No custom frames", "Import transparent PNG / WebP overlays, JPG backgrounds or SVG frames. They are stored on this device for reuse.")
                    else LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(custom, key = { it.id }) { a ->
                            val cat = runCatching { FrameCategory.valueOf(a.category) }.getOrDefault(FrameCategory.CUSTOM)
                            FrameCard(a.name, "${cat.label} · ${a.mimeType.substringAfter('/').uppercase().replace("SVG+XML", "SVG")}" + if (a.hasTransparency) " · transparent" else "", onClick = { action = FrameAction.Custom(a) }) {
                                CustomFrameThumb(vm, a, Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                else -> if (templates.isEmpty()) EmptyState(Icons.Filled.Folder, "No templates yet", "Open the frame editor, set up frame, fields, logo and watermark, then tap Save template.")
                else LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(templates, key = { it.id }) { t ->
                        val doc = vm.decode(t)
                        FrameCard(t.name, doc?.let { BuiltInFrames.get(it.builtInKey)?.name ?: if (it.isCustom) "Custom frame" else "No frame" } ?: "Template", onClick = { action = FrameAction.Template(t) }) {
                            if (doc != null && doc.isBuiltIn) FramePreview(doc, FrameResources(), Modifier.fillMaxWidth())
                            else Box(Modifier.fillMaxWidth().height(110.dp), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.secondary) }
                        }
                    }
                }
            }
        }
    }

    action?.let { a ->
        val (key, templateId, title) = when (a) {
            is FrameAction.BuiltIn -> Triple("builtin:${a.f.key}", -1L, a.f.name)
            is FrameAction.Custom -> Triple("custom:${a.a.id}", -1L, a.a.name)
            is FrameAction.Template -> Triple("template:${a.t.id}", a.t.id, a.t.name)
        }
        ModalBottomSheet(onDismissRequest = { action = null }) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                SheetItem(Icons.Filled.AddPhotoAlternate, "Apply to a photo from device") { action = null; pendingKey = if (templateId < 0) key else null; pendingTemplate = templateId; pickOne.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                SheetItem(Icons.Filled.Collections, "Apply to a GeoProof photo or scan") { action = null; onPickFromGallery(if (templateId < 0) key else null, templateId) }
                SheetItem(Icons.Filled.CameraAlt, "Use in Frame camera") { action = null; vm.useInCamera(key); onOpenCameraFrame() }
                SheetItem(Icons.Filled.Edit, "Open in editor (sample photo)") { action = null; onOpenEditor(if (templateId < 0) key else null, templateId, null) }
                when (a) {
                    is FrameAction.Custom -> {
                        SheetItem(Icons.Filled.DriveFileRenameOutline, "Rename") { action = null; renameAsset = a.a }
                        SheetItem(Icons.Filled.Folder, "Change category") { action = null; categoryAsset = a.a }
                        SheetItem(Icons.Filled.ContentCopy, "Duplicate") { action = null; vm.duplicate(a.a) }
                        SheetItem(Icons.Filled.Delete, "Delete") { action = null; deleteAsset = a.a }
                    }
                    is FrameAction.Template -> {
                        SheetItem(Icons.Filled.DriveFileRenameOutline, "Rename") { action = null; renameTemplate = a.t }
                        SheetItem(Icons.Filled.ContentCopy, "Duplicate") { action = null; vm.duplicateTemplate(a.t) }
                        SheetItem(Icons.Filled.Delete, "Delete") { action = null; vm.deleteTemplate(a.t) }
                    }
                    else -> Unit
                }
            }
        }
    }
    renameAsset?.let { a -> TextInputDialog("Rename frame", a.name, onDismiss = { renameAsset = null }) { vm.rename(a, it) } }
    renameTemplate?.let { t -> TextInputDialog("Rename template", t.name, onDismiss = { renameTemplate = null }) { vm.renameTemplate(t, it) } }
    deleteAsset?.let { a -> ConfirmDialog("Delete frame?", "\"${a.name}\" will be removed from this device. Photos already framed are not affected.", "Delete", true, { deleteAsset = null }) { vm.delete(a) } }
    categoryAsset?.let { a -> ChoiceDialog("Category", FrameCategory.entries, runCatching { FrameCategory.valueOf(a.category) }.getOrNull(), { it.label }, { categoryAsset = null }) { vm.recategorize(a, it) } }
}

@Composable
private fun SheetItem(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    ListItem(headlineContent = { Text(text) }, leadingContent = { Icon(icon, null) }, modifier = Modifier.clickable(onClick = onClick))
}

@Composable
fun FrameCard(title: String, subtitle: String, onClick: () -> Unit, preview: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { preview() }
        Column(Modifier.padding(horizontal = 10.dp).padding(bottom = 10.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
