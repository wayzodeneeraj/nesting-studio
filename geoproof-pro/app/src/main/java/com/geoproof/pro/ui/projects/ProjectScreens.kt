package com.geoproof.pro.ui.projects

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.core.AppJson
import com.geoproof.pro.core.DateFormatChoice
import com.geoproof.pro.core.FileNamer
import com.geoproof.pro.core.Formatters
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.ProjectEntity
import com.geoproof.pro.frames.BuiltInFrames
import com.geoproof.pro.stamp.StampConfig
import com.geoproof.pro.ui.components.ChoiceDialog
import com.geoproof.pro.ui.components.ConfirmDialog
import com.geoproof.pro.ui.components.EmptyState
import com.geoproof.pro.ui.components.FileThumb
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.InfoCard
import com.geoproof.pro.ui.components.LabeledValue
import com.geoproof.pro.ui.components.PillLabel
import com.geoproof.pro.ui.components.SettingItem
import com.geoproof.pro.ui.components.appViewModel
import com.geoproof.pro.ui.gallery.MediaTile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ProjectsViewModel(val c: AppContainer) : ViewModel() {
    val projects = c.db.projects().observeWithCounts().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val stampTemplates = c.db.stampTemplates().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val frameTemplates = c.db.frameTemplates().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val customFrames = c.db.frameAssets().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val message = MutableStateFlow<String?>(null)

    suspend fun load(id: Long) = c.db.projects().get(id)

    fun save(p: ProjectEntity, onDone: (Long) -> Unit) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        val id = if (p.id == 0L) c.db.projects().insert(p.copy(createdAt = now, updatedAt = now)) else { c.db.projects().update(p.copy(updatedAt = now)); p.id }
        onDone(id)
    }

    fun delete(p: ProjectEntity) = viewModelScope.launch {
        c.db.projects().delete(p)
        c.settings.update { if (it.activeProjectId == p.id) it.copy(activeProjectId = null) else it }
    }

    /** Make the project active for capture and apply its default stamp / frame. */
    fun activate(p: ProjectEntity?) = viewModelScope.launch {
        val stamp = p?.defaultStampTemplateId?.let { c.db.stampTemplates().get(it) }?.let { runCatching { AppJson.decodeFromString(StampConfig.serializer(), it.configJson) }.getOrNull() }
        c.settings.update { s -> s.copy(activeProjectId = p?.id, stampConfig = stamp ?: s.stampConfig, activeFrameKey = p?.defaultFrameKey ?: s.activeFrameKey) }
        message.value = if (p == null) "No active project" else "\"${p.name}\" is now the active project"
    }

    suspend fun saveLogo(uri: Uri) = c.library.saveLogo(uri)

    fun items(projectId: Long) = c.db.media().observeActive().map { all -> all.filter { it.projectId == projectId } }

    fun zip(projectId: Long, dest: Uri) = viewModelScope.launch {
        val list = c.db.media().observeActive().first().filter { it.projectId == projectId }
        runCatching {
            withContext(Dispatchers.IO) {
                c.appContext.contentResolver.openOutputStream(dest)?.use { out ->
                    c.batch.zip(list.map { FileNamer.withExtension(it.displayName, c.library.extFor(it.mimeType)) to c.library.file(it.fileName) }, out)
                }
            }
        }.onSuccess { message.value = "Exported ${list.size} file(s)" }.onFailure { message.value = "Export failed: ${it.message}" }
    }
}

@Composable
fun ProjectsScreen(onBack: (() -> Unit)?, onOpen: (Long) -> Unit, onCreate: () -> Unit) {
    val vm = appViewModel { ProjectsViewModel(it) }
    val projects by vm.projects.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    Scaffold(
        topBar = { GpTopBar("Projects", onBack, subtitle = "Optional — every feature also works without a project") },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = onCreate, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New project") }) },
    ) { pad ->
        if (projects.isEmpty()) Box(Modifier.padding(pad)) { EmptyState(Icons.Filled.Work, "No projects", "Group photos and documents by site, client or event. Projects can carry a logo, a default GPS stamp and a default frame.", "Create project", onCreate) }
        else LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(projects, key = { it.id }) { p ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(p.id) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (p.logoPath != null) FileThumb(File(p.logoPath), Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)), ContentScale.Fit)
                        else Icon(Icons.Filled.Work, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text(listOf(p.code, p.clientName, p.location).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "No details" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${p.itemCount} item(s) · created ${Formatters.date(p.createdAt, DateFormatChoice.D_MMM_YYYY)}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (settings?.activeProjectId == p.id) PillLabel("Active")
                    }
                }
            }
        }
    }
}

@Composable
fun ProjectEditScreen(projectId: Long, onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val vm = appViewModel { ProjectsViewModel(it) }
    val stamps by vm.stampTemplates.collectAsStateWithLifecycle()
    val frameTemplates by vm.frameTemplates.collectAsStateWithLifecycle()
    val customFrames by vm.customFrames.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var p by remember { mutableStateOf(ProjectEntity(name = "", createdAt = 0, updatedAt = 0)) }
    var loaded by rememberSaveable { mutableStateOf(projectId <= 0) }
    LaunchedEffect(projectId) { if (projectId > 0) vm.load(projectId)?.let { p = it; loaded = true } }
    var pickStamp by remember { mutableStateOf(false) }
    var pickFrame by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val pickLogo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { scope.launch { p = p.copy(logoPath = vm.saveLogo(it)) } } }
    val frameOptions: List<Pair<String?, String>> = listOf<Pair<String?, String>>(null to "App default") +
        frameTemplates.map { "template:${it.id}" to "Template: ${it.name}" } + customFrames.map { "custom:${it.id}" to "My frame: ${it.name}" } +
        BuiltInFrames.all.map { "builtin:${it.key}" to it.name }

    Scaffold(topBar = {
        GpTopBar(if (projectId > 0) "Edit project" else "New project", onBack) {
            if (projectId > 0) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete project") }
        }
    }) { pad ->
        if (!loaded) return@Scaffold
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(p.name, { p = p.copy(name = it) }, label = { Text("Project name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(p.code, { p = p.copy(code = it) }, label = { Text("Project ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(p.clientName, { p = p.copy(clientName = it) }, label = { Text("Client name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(p.organization, { p = p.copy(organization = it) }, label = { Text("Organization name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(p.location, { p = p.copy(location = it) }, label = { Text("Location (text)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(p.description, { p = p.copy(description = it) }, label = { Text("Description") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (p.logoPath != null) FileThumb(File(p.logoPath!!), Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)), ContentScale.Fit)
                Spacer(Modifier.width(12.dp))
                OutlinedButton(onClick = { pickLogo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (p.logoPath == null) "Add logo" else "Change logo") }
                if (p.logoPath != null) androidx.compose.material3.TextButton(onClick = { p = p.copy(logoPath = null) }) { Text("Remove") }
            }
            SettingItem("Default GPS stamp", value = stamps.firstOrNull { it.id == p.defaultStampTemplateId }?.name ?: "Current stamp") { pickStamp = true }
            SettingItem("Default frame", value = frameOptions.firstOrNull { it.first == p.defaultFrameKey }?.second ?: "App default") { pickFrame = true }
            Button(onClick = { vm.save(p.copy(name = p.name.trim())) { onSaved(it) } }, enabled = p.name.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Save project") }
        }
    }
    if (pickStamp) ChoiceDialog("Default GPS stamp", listOf<com.geoproof.pro.data.db.StampTemplateEntity?>(null) + stamps, stamps.firstOrNull { it.id == p.defaultStampTemplateId },
        { it?.name ?: "Current stamp (no default)" }, { pickStamp = false }) { p = p.copy(defaultStampTemplateId = it?.id) }
    if (pickFrame) ChoiceDialog("Default frame", frameOptions, frameOptions.firstOrNull { it.first == p.defaultFrameKey }, { it.second }, { pickFrame = false }) { p = p.copy(defaultFrameKey = it.first) }
    if (confirmDelete) ConfirmDialog("Delete project?", "Photos and documents in this project are kept and become unassigned.", "Delete", true, { confirmDelete = false }) { vm.delete(p); onBack() }
}

@Composable
fun ProjectDetailScreen(projectId: Long, onBack: () -> Unit, onEdit: () -> Unit, onOpenItem: (MediaEntity) -> Unit, onCamera: () -> Unit) {
    val vm = appViewModel(key = "project:$projectId") { ProjectsViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val items by remember(projectId) { vm.items(projectId) }.collectAsStateWithLifecycle(emptyList())
    var project by remember { mutableStateOf<ProjectEntity?>(null) }
    LaunchedEffect(projectId, projects) { project = vm.load(projectId) }
    val host = remember { SnackbarHostState() }
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) { msg?.let { host.showSnackbar(it); vm.message.value = null } }
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let { u -> vm.zip(projectId, u) } }
    val p = project ?: return
    val active = settings?.activeProjectId == p.id
    Scaffold(
        topBar = { GpTopBar(p.name, onBack, subtitle = "${items.size} item(s)") { IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "Edit") } } },
        snackbarHost = { SnackbarHost(host) },
    ) { pad ->
        LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                InfoCard {
                    if (p.code.isNotBlank()) LabeledValue("Project ID", p.code)
                    if (p.clientName.isNotBlank()) LabeledValue("Client", p.clientName)
                    if (p.organization.isNotBlank()) LabeledValue("Organization", p.organization)
                    if (p.location.isNotBlank()) LabeledValue("Location", p.location)
                    if (p.description.isNotBlank()) LabeledValue("Description", p.description)
                    LabeledValue("Created", Formatters.date(p.createdAt, settings?.dateFormat ?: DateFormatChoice.D_MMM_YYYY))
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (active) OutlinedButton(onClick = { vm.activate(null) }) { Icon(Icons.Filled.CheckCircle, null); Spacer(Modifier.width(6.dp)); Text("Active — tap to clear") }
                        else Button(onClick = { vm.activate(p) }) { Text("Set as active project") }
                        OutlinedButton(onClick = { if (!active) vm.activate(p); onCamera() }) { Icon(Icons.Filled.CameraAlt, null); Spacer(Modifier.width(6.dp)); Text("Capture") }
                        OutlinedButton(onClick = { zip.launch("${FileNamer.sanitize(p.name)}.zip") }, enabled = items.isNotEmpty()) { Icon(Icons.Filled.FolderZip, null); Spacer(Modifier.width(6.dp)); Text("Export ZIP") }
                    }
                }
            }
            if (items.isEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Text("No items yet. Set this as the active project and capture or scan — new items are added here automatically. You can also move existing items from the gallery.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(items, key = { it.id }) { m -> MediaTile(m, false, false, onClick = { onOpenItem(m) }, onLongClick = {}) }
        }
    }
}
