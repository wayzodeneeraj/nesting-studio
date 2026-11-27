package com.geoproof.pro.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.core.AppJson
import com.geoproof.pro.data.db.FrameTemplateEntity
import com.geoproof.pro.data.db.StampTemplateEntity
import com.geoproof.pro.stamp.StampConfig
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.SectionHeader
import com.geoproof.pro.ui.components.appViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TemplatesViewModel(val c: AppContainer) : ViewModel() {
    val stamps = c.db.stampTemplates().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val frames = c.db.frameTemplates().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val message = MutableStateFlow<String?>(null)
    fun applyStamp(t: StampTemplateEntity) = viewModelScope.launch {
        runCatching { AppJson.decodeFromString(StampConfig.serializer(), t.configJson) }.getOrNull()?.let { cfg -> c.settings.update { it.copy(stampConfig = cfg) }; message.value = "\"${t.name}\" is now the GPS stamp" }
    }
    fun useFrame(t: FrameTemplateEntity) = viewModelScope.launch { c.settings.update { it.copy(activeFrameKey = "template:${t.id}") }; message.value = "\"${t.name}\" set for the Frame camera" }
    fun deleteStamp(t: StampTemplateEntity) = viewModelScope.launch { c.db.stampTemplates().delete(t) }
    fun deleteFrame(t: FrameTemplateEntity) = viewModelScope.launch { c.db.frameTemplates().delete(t) }
}

@Composable
fun TemplatesScreen(onBack: () -> Unit, onEditStamp: () -> Unit, onEditFrame: (Long) -> Unit) {
    val vm = appViewModel { TemplatesViewModel(it) }
    val stamps by vm.stamps.collectAsStateWithLifecycle()
    val frames by vm.frames.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) { msg?.let { host.showSnackbar(it); vm.message.value = null } }
    Scaffold(topBar = { GpTopBar("Saved templates", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            SectionHeader("GPS stamp templates")
            if (stamps.isEmpty()) Text("None yet — create them in the GPS stamp editor.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
            stamps.forEach { t ->
                ListItem(headlineContent = { Text(t.name) }, trailingContent = {
                    Row {
                        IconButton(onClick = { vm.applyStamp(t) }) { Icon(Icons.Filled.Check, "Use") }
                        IconButton(onClick = { vm.deleteStamp(t) }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                })
            }
            ListItem(headlineContent = { Text("Open GPS stamp editor") }, leadingContent = { Icon(Icons.Filled.Edit, null) }, modifier = Modifier.padding(0.dp).let { m -> m }, trailingContent = { IconButton(onClick = onEditStamp) { Icon(Icons.Filled.Edit, "Edit") } })
            SectionHeader("Frame & branding templates")
            if (frames.isEmpty()) Text("None yet — create them in the frame editor.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
            frames.forEach { t ->
                ListItem(headlineContent = { Text(t.name) }, trailingContent = {
                    Row {
                        IconButton(onClick = { vm.useFrame(t) }) { Icon(Icons.Filled.Check, "Use in camera") }
                        IconButton(onClick = { onEditFrame(t.id) }) { Icon(Icons.Filled.Edit, "Open in editor") }
                        IconButton(onClick = { vm.deleteFrame(t) }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                })
            }
        }
    }
}
