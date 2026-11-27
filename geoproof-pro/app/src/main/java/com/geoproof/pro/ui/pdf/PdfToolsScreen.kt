package com.geoproof.pro.ui.pdf

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.core.Formatters
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.pdf.PdfQuality
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.InfoCard
import com.geoproof.pro.ui.components.ProgressDialog
import com.geoproof.pro.ui.components.SectionHeader
import com.geoproof.pro.ui.components.appViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PdfInput(val file: File, val name: String, val pages: Int?, val encrypted: Boolean, val projectId: Long? = null)

/** Parse "1-3, 5, 8-9" into 1-based page numbers within [max]. */
fun parsePageRanges(text: String, max: Int): List<Int> = text.split(',').flatMap { part ->
    val t = part.trim()
    when {
        t.isEmpty() -> emptyList()
        t.contains('-') -> {
            val (a, b) = t.split('-', limit = 2).map { it.trim().toIntOrNull() }
            if (a == null || b == null) emptyList() else (minOf(a, b)..maxOf(a, b)).toList()
        }
        else -> listOfNotNull(t.toIntOrNull())
    }
}.filter { it in 1..max }.distinct()

class PdfToolsViewModel(val c: AppContainer) : ViewModel() {
    val libraryPdfs = c.db.media().observeActive().map { l -> l.filter { it.type == MediaType.PDF } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val inputs = MutableStateFlow<List<PdfInput>>(emptyList())
    val busy = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)

    private suspend fun inspect(f: File, name: String, projectId: Long? = null) = withContext(Dispatchers.IO) {
        val enc = runCatching { c.pdfTools.isEncrypted(f) }.getOrDefault(false)
        PdfInput(f, name, if (enc) null else runCatching { c.pdfTools.pageCount(f) }.getOrNull(), enc, projectId)
    }

    fun addUris(uris: List<Uri>) = viewModelScope.launch {
        busy.value = "Reading PDFs…"
        val added = uris.mapNotNull { u -> runCatching { val f = c.library.copyToWork(u, "pdf"); inspect(f, c.library.queryDisplayName(u)?.removeSuffix(".pdf") ?: "Document") }.getOrNull() }
        inputs.value = inputs.value + added
        busy.value = null
    }

    fun addLibrary(items: List<MediaEntity>) = viewModelScope.launch { inputs.value = inputs.value + items.map { inspect(c.library.file(it.fileName), it.displayName, it.projectId) } }
    fun remove(i: PdfInput) { inputs.value = inputs.value - i }

    private suspend fun register(f: File, name: String, projectId: Long?): MediaEntity {
        val now = System.currentTimeMillis()
        return c.library.register(MediaEntity(type = MediaType.PDF, displayName = name, fileName = c.library.rel(f), mimeType = "application/pdf", sizeBytes = f.length(),
            pageCount = runCatching { c.pdfTools.pageCount(f) }.getOrDefault(0), createdAt = now, modifiedAt = now, projectId = projectId, source = "PDF tools"))
    }

    private fun run(label: String, block: suspend () -> String) = viewModelScope.launch {
        busy.value = label
        runCatching { withContext(Dispatchers.IO) { block() } }.onSuccess { message.value = it }.onFailure { message.value = "Failed: ${it.message}" }
        busy.value = null
    }

    fun merge(name: String) = run("Merging…") {
        val list = inputs.value
        require(list.size >= 2) { "Add at least two PDFs" }
        require(list.none { it.encrypted }) { "Remove passwords before merging" }
        val f = c.library.newFile(c.library.mediaDir, "pdf"); c.pdfTools.merge(list.map { it.file }, f)
        "Merged into \"${register(f, name, list.first().projectId).displayName}\""
    }

    fun split(input: PdfInput, perFile: Int, password: String?) = run("Splitting…") {
        val dir = File(c.library.workDir, "split_${System.currentTimeMillis()}")
        val parts = c.pdfTools.split(input.file, perFile.coerceAtLeast(1), dir, "part", password)
        parts.forEachIndexed { i, p -> val dest = c.library.newFile(c.library.mediaDir, "pdf"); p.renameTo(dest); register(dest, "${input.name}_part${i + 1}", input.projectId) }
        dir.deleteRecursively()
        "Created ${parts.size} PDF(s)"
    }

    fun extract(input: PdfInput, ranges: String, password: String?) = run("Extracting pages…") {
        val max = input.pages ?: c.pdfTools.pageCount(input.file, password)
        val pages = parsePageRanges(ranges, max)
        require(pages.isNotEmpty()) { "Enter valid page numbers between 1 and $max" }
        val f = c.library.newFile(c.library.mediaDir, "pdf"); c.pdfTools.extract(input.file, pages, f, password)
        "Extracted ${pages.size} page(s) into \"${register(f, "${input.name}_pages", input.projectId).displayName}\""
    }

    fun protect(input: PdfInput, password: String) = run("Protecting…") {
        val f = c.library.newFile(c.library.mediaDir, "pdf"); c.pdfTools.protect(input.file, password, f)
        "Saved protected copy \"${register(f, "${input.name}_protected", input.projectId).displayName}\""
    }

    fun unlock(input: PdfInput, password: String) = run("Removing password…") {
        val f = c.library.newFile(c.library.mediaDir, "pdf"); c.pdfTools.removePassword(input.file, password, f)
        "Saved unlocked copy \"${register(f, "${input.name}_unlocked", input.projectId).displayName}\""
    }

    fun compress(input: PdfInput, q: PdfQuality, password: String?) = run("Compressing…") {
        val f = c.library.newFile(c.library.mediaDir, "pdf"); c.pdfTools.compress(input.file, q, f, password)
        "Compressed ${Formatters.fileSize(input.file.length())} → ${Formatters.fileSize(f.length())} (\"${register(f, "${input.name}_compressed", input.projectId).displayName}\")"
    }
}

@Composable
fun PdfToolsScreen(onBack: () -> Unit) {
    val vm = appViewModel { PdfToolsViewModel(it) }
    val inputs by vm.inputs.collectAsStateWithLifecycle()
    val library by vm.libraryPdfs.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) { msg?.let { host.showSnackbar(it); vm.message.value = null } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) vm.addUris(it) }
    var fromLibrary by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<PdfInput?>(null) }
    var mergeName by remember { mutableStateOf("Merged document") }
    var perFile by remember { mutableStateOf("1") }
    var ranges by remember { mutableStateOf("1") }
    var password by remember { mutableStateOf("") }
    var quality by remember { mutableStateOf(PdfQuality.MEDIUM) }
    val target = selected ?: inputs.firstOrNull()

    Scaffold(topBar = { GpTopBar("PDF tools", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { pick.launch(arrayOf("application/pdf")) }) { Text("Add from device") }
                OutlinedButton(onClick = { fromLibrary = true }) { Text("Add from gallery") }
            }
            SectionHeader("Selected PDFs (${inputs.size})")
            if (inputs.isEmpty()) Text("Add one PDF to split, extract, protect or compress — or several to merge.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
            inputs.forEach { i ->
                ListItem(
                    headlineContent = { Text(i.name) },
                    supportingContent = { Text((if (i.encrypted) "Password protected" else "${i.pages ?: "?"} page(s)") + " · ${Formatters.fileSize(i.file.length())}") },
                    leadingContent = { Checkbox(target == i, { selected = i }) },
                    trailingContent = { IconButton(onClick = { vm.remove(i); if (selected == i) selected = null }) { Icon(Icons.Filled.Close, "Remove") } },
                    modifier = Modifier.clickable { selected = i },
                )
            }
            SectionHeader("Merge")
            InfoCard(Modifier.padding(horizontal = 16.dp)) {
                OutlinedTextField(mergeName, { mergeName = it }, label = { Text("Output name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(onClick = { vm.merge(mergeName) }, enabled = inputs.size >= 2, modifier = Modifier.padding(top = 8.dp)) { Text("Merge ${inputs.size} PDFs in listed order") }
            }
            SectionHeader("Selected document: ${target?.name ?: "none"}")
            OutlinedTextField(password, { password = it }, label = { Text("Password (only if the PDF is protected / to protect)") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            InfoCard(Modifier.padding(16.dp)) {
                Text("Split", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(perFile, { perFile = it }, label = { Text("Pages per file") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    Button(onClick = { target?.let { vm.split(it, perFile.toIntOrNull() ?: 1, password.ifBlank { null }) } }, enabled = target != null) { Text("Split") }
                }
                Text("Extract pages", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(ranges, { ranges = it }, label = { Text("Pages, e.g. 1-3, 5") }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(onClick = { target?.let { vm.extract(it, ranges, password.ifBlank { null }) } }, enabled = target != null) { Text("Extract") }
                }
                Text("Compress", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { PdfQuality.entries.filter { it != PdfQuality.ORIGINAL }.forEach { q -> FilterChip(quality == q, { quality = q }, label = { Text(q.label) }) } }
                Button(onClick = { target?.let { vm.compress(it, quality, password.ifBlank { null }) } }, enabled = target != null) { Text("Compress (re-encode images)") }
                Text("Password", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { target?.let { vm.protect(it, password) } }, enabled = target != null && password.isNotEmpty() && target.encrypted.not()) { Text("Protect (AES-256)") }
                    OutlinedButton(onClick = { target?.let { vm.unlock(it, password) } }, enabled = target != null && password.isNotEmpty() && target.encrypted) { Text("Remove password") }
                }
                Text("Results are saved as new PDFs in the gallery; source files are not changed.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
    if (fromLibrary) {
        val chosen = remember { mutableStateListOf<Long>() }
        AlertDialog(
            onDismissRequest = { fromLibrary = false },
            title = { Text("GeoProof PDFs") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (library.isEmpty()) Text("No PDFs in the gallery yet.")
                    library.forEach { m ->
                        Row(Modifier.fillMaxWidth().clickable { if (m.id in chosen) chosen.remove(m.id) else chosen.add(m.id) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(m.id in chosen, { if (it) chosen.add(m.id) else chosen.remove(m.id) }); Icon(Icons.Filled.PictureAsPdf, null); Text(" ${m.displayName}", maxLines = 1)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.addLibrary(library.filter { it.id in chosen }); fromLibrary = false }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { fromLibrary = false }) { Text("Cancel") } },
        )
    }
    busy?.let { ProgressDialog(it, null) }
}
