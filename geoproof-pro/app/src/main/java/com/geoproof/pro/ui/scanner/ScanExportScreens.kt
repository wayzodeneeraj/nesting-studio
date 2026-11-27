package com.geoproof.pro.ui.scanner

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geoproof.pro.core.FileNamer
import com.geoproof.pro.core.Formatters
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.ocr.OcrScript
import com.geoproof.pro.pdf.ExportFormat
import com.geoproof.pro.pdf.PageSizeChoice
import com.geoproof.pro.pdf.PdfOptions
import com.geoproof.pro.pdf.PdfQuality
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.InfoCard
import com.geoproof.pro.ui.components.ProgressDialog
import com.geoproof.pro.ui.components.SectionHeader
import com.geoproof.pro.ui.components.SettingSwitch
import com.geoproof.pro.ui.components.SliderRow
import kotlinx.coroutines.delay

@Composable
fun ScanExportScreen(vm: ScannerViewModel, onBack: () -> Unit, onOpenItem: (Long) -> Unit, onFinished: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = settings ?: return
    val context = LocalContext.current
    val host = remember { SnackbarHostState() }
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) { msg?.let { host.showSnackbar(it); vm.clearMessage() } }

    var name by rememberSaveable { mutableStateOf(state.title.ifBlank { FileNamer.build(s.naming, System.currentTimeMillis(), s.sequenceCounter, kind = "Scan") }) }
    var format by rememberSaveable { mutableStateOf(ExportFormat.PDF) }
    var pageSize by rememberSaveable { mutableStateOf(s.defaultPageSize) }
    var quality by rememberSaveable { mutableStateOf(s.defaultPdfQuality) }
    var customW by rememberSaveable { mutableStateOf("210") }
    var customH by rememberSaveable { mutableStateOf("297") }
    var margin by remember { mutableFloatStateOf(0f) }
    var searchable by rememberSaveable { mutableStateOf(true) }
    var password by rememberSaveable { mutableStateOf("") }
    var showPw by remember { mutableStateOf(false) }
    var saveToDevice by rememberSaveable { mutableStateOf(s.saveToDeviceGallery) }
    var estimate by remember { mutableLongStateOf(-1L) }
    var results by remember { mutableStateOf<List<MediaEntity>?>(null) }

    val options = PdfOptions(pageSize, customW.toFloatOrNull() ?: 210f, customH.toFloatOrNull() ?: 297f, margin, quality, searchable, password.ifBlank { null })
    LaunchedEffect(format, pageSize, quality, margin, state.pages.size) {
        estimate = -1L
        if (format == ExportFormat.PDF || format == ExportFormat.JPG) { delay(400); estimate = vm.estimate(options) }
    }

    Scaffold(topBar = { GpTopBar("Export", onBack, subtitle = "${state.pages.size} page(s)") }, snackbarHost = { SnackbarHost(host) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            OutlinedTextField(name, { name = it }, label = { Text("File name") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(16.dp))
            SectionHeader("Format")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportFormat.entries.forEach { f -> FilterChip(format == f, { format = f }, label = { Text(f.label) }) }
            }
            if (format == ExportFormat.PDF) {
                SectionHeader("Page size")
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageSizeChoice.entries.forEach { p -> FilterChip(pageSize == p, { pageSize = p }, label = { Text(p.label) }) }
                }
                if (pageSize == PageSizeChoice.CUSTOM) Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(customW, { customW = it }, label = { Text("Width (mm)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(customH, { customH = it }, label = { Text("Height (mm)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                if (pageSize == PageSizeChoice.ORIGINAL) Text(state.mode.physicalMm?.let { "Uses the ${state.mode.label} size (${it.first} × ${it.second} mm)." } ?: "Uses the scanned image size at 200 DPI.",
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
                SliderRow("Margins", margin, 0f..20f, "${margin.toInt()} mm", onChange = { margin = it })
            }
            if (format != ExportFormat.TXT) {
                SectionHeader("Quality")
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PdfQuality.entries.forEach { q -> FilterChip(quality == q, { quality = q }, label = { Text(q.label) }) }
                }
            }
            if (format == ExportFormat.PDF) {
                SectionHeader("Text & security")
                SettingSwitch("Searchable PDF", "Adds an invisible, aligned text layer from on-device OCR (${s.ocrScript.label}). Pages without OCR are recognised first.", searchable) { searchable = it }
                OutlinedTextField(password, { password = it }, label = { Text("Password (optional, AES-256)") }, singleLine = true,
                    visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { IconButton(onClick = { showPw = !showPw }) { Icon(if (showPw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Show password") } },
                    modifier = Modifier.fillMaxWidth().padding(16.dp))
                if (password.isNotEmpty()) Text("Keep this password safe — protected PDFs cannot be opened without it.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            SettingSwitch("Also save a copy to device storage", if (format == ExportFormat.PDF || format == ExportFormat.TXT) "Download/GeoProof Pro" else "Pictures/GeoProof Pro", saveToDevice) { saveToDevice = it }
            if (format == ExportFormat.PDF || format == ExportFormat.JPG) InfoCard(Modifier.padding(16.dp)) {
                Text("Estimated size", style = MaterialTheme.typography.labelLarge)
                Text(if (estimate < 0) "Calculating…" else "≈ ${Formatters.fileSize(estimate)} (estimate)", style = MaterialTheme.typography.titleMedium)
            }
            Button(onClick = {
                val run = { vm.export(format, options, name, saveToDevice) { results = it } }
                if (format == ExportFormat.PDF && searchable) vm.runOcr(s.ocrScript, onlyMissing = true) { run() }
                else if (format == ExportFormat.TXT && state.pages.any { it.ocrText == null }) vm.runOcr(s.ocrScript, onlyMissing = true) { run() }
                else run()
            }, modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp), enabled = state.pages.isNotEmpty() && name.isNotBlank()) { Text("Export") }
            Spacer(Modifier.height(24.dp))
        }
    }
    busy?.let { b -> ProgressDialog(b.title, b.progress, b.detail, onCancel = if (b.title.startsWith("Creating") || b.title.startsWith("Saving") || b.title == "Exporting") ({ vm.cancelExport() }) else null) }
    results?.let { items ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Export complete") },
            text = { Column { items.forEach { Text("• ${it.displayName} (${Formatters.fileSize(it.sizeBytes)})") }; Spacer(Modifier.height(8.dp)); Text("Saved to the GeoProof gallery" + if (saveToDevice) " and device storage." else ".") } },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = { context.startActivity(vm.shareIntent(items)) }) { Text("Share") }
                    TextButton(onClick = { results = null; vm.finishSession(); onFinished(); items.firstOrNull()?.let { onOpenItem(it.id) } }) { Text("Open") }
                    TextButton(onClick = { results = null; vm.finishSession(); onFinished() }) { Text("Done") }
                    TextButton(onClick = { results = null }) { Text("Keep editing") }
                }
            },
        )
    }
}

@Composable
fun OcrScreen(vm: ScannerViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = settings ?: return
    val context = LocalContext.current
    var script by rememberSaveable { mutableStateOf(s.ocrScript) }
    var query by rememberSaveable { mutableStateOf("") }
    val host = remember { SnackbarHostState() }
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) { msg?.let { host.showSnackbar(it); vm.clearMessage() } }
    val total = if (query.isBlank()) 0 else state.pages.sumOf { p -> p.ocrText?.let { Regex(Regex.escape(query), RegexOption.IGNORE_CASE).findAll(it).count() } ?: 0 }

    Scaffold(
        topBar = {
            GpTopBar("Text recognition", onBack) {
                IconButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Recognised text", vm.allText())); vm.showMessage("Text copied")
                }, enabled = state.pages.any { it.ocrText != null }) { Icon(Icons.Filled.ContentCopy, "Copy all") }
                IconButton(onClick = {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.allText()), "Share text"))
                }, enabled = state.pages.any { it.ocrText != null }) { Icon(Icons.Filled.Share, "Share text") }
            }
        },
        snackbarHost = { SnackbarHost(host) },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            InfoCard(Modifier.padding(horizontal = 16.dp)) {
                Text("Recognition runs on this device with Google ML Kit's bundled models; images are not uploaded.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OcrScript.entries.forEach { sc -> FilterChip(script == sc, { script = sc }, label = { Text(sc.label) }) }
                }
                Text(script.languages, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.runOcr(script) }) { Text("Recognise all pages") }
                    OutlinedButton(onClick = { vm.export(ExportFormat.TXT, PdfOptions(), state.title.ifBlank { "Scan text" }, s.saveToDeviceGallery) { vm.showMessage("Saved ${it.firstOrNull()?.displayName}.txt") } },
                        enabled = state.pages.any { it.ocrText != null }) { Text("Save TXT") }
                }
            }
            OutlinedTextField(query, { query = it }, leadingIcon = { Icon(Icons.Filled.Search, null) }, label = { Text("Search recognised text") }, singleLine = true,
                supportingText = { if (query.isNotBlank()) Text("$total match(es)") }, modifier = Modifier.fillMaxWidth().padding(16.dp))
            LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(state.pages) { i, p ->
                    InfoCard {
                        Text("Page ${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.height(6.dp))
                        val text = p.ocrText
                        if (text == null) Text("Not recognised yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else if (text.isBlank()) Text("No text found on this page.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else SelectionContainer { Text(highlight(text, query), style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }
    }
    busy?.let { ProgressDialog(it.title, it.progress, it.detail) }
}

private fun highlight(text: String, q: String) = buildAnnotatedString {
    if (q.isBlank()) { append(text); return@buildAnnotatedString }
    var i = 0
    val lower = text.lowercase(); val lq = q.lowercase()
    while (i < text.length) {
        val j = lower.indexOf(lq, i)
        if (j < 0) { append(text.substring(i)); break }
        append(text.substring(i, j))
        withStyle(SpanStyle(background = Color(0xFFFFE082), color = Color.Black)) { append(text.substring(j, j + q.length)) }
        i = j + q.length
    }
}
