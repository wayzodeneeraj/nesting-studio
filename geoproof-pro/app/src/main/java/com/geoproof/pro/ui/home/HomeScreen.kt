package com.geoproof.pro.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FilterFrames
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.core.AppJson
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.settings.CameraMode
import com.geoproof.pro.scanner.ScanSessionState
import com.geoproof.pro.ui.components.FileThumb
import com.geoproof.pro.ui.components.appViewModel
import com.geoproof.pro.ui.theme.GpColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.io.File

class HomeViewModel(val c: AppContainer) : ViewModel() {
    val recent = c.db.media().observeRecent(12).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val activeProject = combine(c.settings.settings, c.db.projects().observeAll()) { s, ps -> ps.firstOrNull { it.id == s.activeProjectId }?.name }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    suspend fun pendingScanPages(): Int = c.db.scanSessions().latestActive()?.let { e ->
        runCatching { AppJson.decodeFromString(ScanSessionState.serializer(), e.stateJson).pages.size }.getOrDefault(0)
    } ?: 0
}

@Composable
fun HomeScreen(
    onCamera: (CameraMode) -> Unit,
    onScanner: () -> Unit,
    onFrames: () -> Unit,
    onGallery: () -> Unit,
    onProjects: () -> Unit,
    onTemplates: () -> Unit,
    onPdfTools: () -> Unit,
    onSettings: () -> Unit,
    onHelp: () -> Unit,
    onOpenItem: (MediaEntity) -> Unit,
) {
    val vm = appViewModel { HomeViewModel(it) }
    val recent by vm.recent.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val pending by produceState(0, recent) { value = vm.pendingScanPages() }
    val context = LocalContext.current

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("GeoProof Pro", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Camera · Scanner · Frames", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Settings") }
        }
        // Camera-first hero
        Card(Modifier.fillMaxWidth().padding(16.dp).clickable { onCamera(settings?.defaultCameraMode ?: CameraMode.NORMAL) },
            colors = CardDefaults.cardColors(containerColor = GpColors.Navy), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(GpColors.Teal), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.CameraAlt, null, tint = GpColors.Navy, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Capture now", color = Color.White, style = MaterialTheme.typography.titleLarge)
                        Text(project?.let { "Project: $it" } ?: "No login or project needed", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModePill("Normal", Icons.Filled.CameraAlt, Modifier.weight(1f)) { onCamera(CameraMode.NORMAL) }
                    ModePill("GPS", Icons.Filled.LocationOn, Modifier.weight(1f)) { onCamera(CameraMode.GPS) }
                    ModePill("Frame", Icons.Filled.FilterFrames, Modifier.weight(1f)) { onCamera(CameraMode.FRAME) }
                }
            }
        }
        if (pending > 0) Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable(onClick = onScanner), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.History, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Spacer(Modifier.width(12.dp))
                Text("Unfinished scan with $pending page(s) — tap to resume", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        // Primary navigation
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryTile("Camera", "Normal, GPS & frame", Icons.Filled.CameraAlt, Modifier.weight(1f)) { onCamera(settings?.defaultCameraMode ?: CameraMode.NORMAL) }
                PrimaryTile("Scanner", "Documents to PDF", Icons.Filled.DocumentScanner, Modifier.weight(1f), onScanner)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryTile("Frames", "Branding & templates", Icons.Filled.FilterFrames, Modifier.weight(1f), onFrames)
                PrimaryTile("Gallery", "Photos, scans, PDFs", Icons.Filled.Collections, Modifier.weight(1f), onGallery)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            SmallAction("Projects", Icons.Filled.Work, onProjects)
            SmallAction("Templates", Icons.Filled.Style, onTemplates)
            SmallAction("PDF tools", Icons.Filled.PictureAsPdf, onPdfTools)
            SmallAction("Help", Icons.Filled.Help, onHelp)
        }
        if (recent.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Recent", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onGallery) { Text("See all") }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recent, key = { it.id }) { m ->
                    Box(Modifier.size(96.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { onOpenItem(m) }) {
                        m.thumbFileName?.let { FileThumb(File(context.filesDir, "library/$it"), Modifier.fillMaxSize()) }
                            ?: Icon(Icons.Filled.PictureAsPdf, null, Modifier.align(Alignment.Center))
                        if (m.latitude != null) Icon(Icons.Filled.LocationOn, null, Modifier.align(Alignment.BottomStart).padding(4.dp).size(16.dp), tint = Color.White)
                    }
                }
            }
        }
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Lock, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Text("Private by design: no account, no ads, no tracking. Your files stay on this device.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ModePill(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = GpColors.Teal, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
private fun PrimaryTile(title: String, subtitle: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.aspectRatio(1.25f).clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SmallAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
