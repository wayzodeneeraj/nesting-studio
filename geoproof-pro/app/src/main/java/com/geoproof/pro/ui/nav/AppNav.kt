package com.geoproof.pro.ui.nav

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FilterFrames
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.geoproof.pro.container
import com.geoproof.pro.data.settings.AppSettings
import com.geoproof.pro.data.settings.CameraMode
import com.geoproof.pro.data.settings.StartScreen
import com.geoproof.pro.ui.camera.CameraScreen
import com.geoproof.pro.ui.components.appViewModel
import com.geoproof.pro.ui.frames.BatchScreen
import com.geoproof.pro.ui.frames.FrameEditorScreen
import com.geoproof.pro.ui.frames.FramesScreen
import com.geoproof.pro.ui.gallery.GalleryCategory
import com.geoproof.pro.ui.gallery.GalleryScreen
import com.geoproof.pro.ui.gallery.RecycleBinScreen
import com.geoproof.pro.ui.gallery.ViewerScreen
import com.geoproof.pro.ui.home.HomeScreen
import com.geoproof.pro.ui.pdf.PdfToolsScreen
import com.geoproof.pro.ui.projects.ProjectDetailScreen
import com.geoproof.pro.ui.projects.ProjectEditScreen
import com.geoproof.pro.ui.projects.ProjectsScreen
import com.geoproof.pro.ui.scanner.OcrScreen
import com.geoproof.pro.ui.scanner.ScanCaptureScreen
import com.geoproof.pro.ui.scanner.ScanCropScreen
import com.geoproof.pro.ui.scanner.ScanEditScreen
import com.geoproof.pro.ui.scanner.ScanExportScreen
import com.geoproof.pro.ui.scanner.ScanPagesScreen
import com.geoproof.pro.ui.scanner.ScannerViewModel
import com.geoproof.pro.ui.settings.BackupScreen
import com.geoproof.pro.ui.settings.HelpScreen
import com.geoproof.pro.ui.settings.PermissionsScreen
import com.geoproof.pro.ui.settings.SettingsScreen
import com.geoproof.pro.ui.settings.StorageScreen
import com.geoproof.pro.ui.settings.TemplatesScreen
import com.geoproof.pro.ui.stamp.StampEditorScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable object HomeRoute
@Serializable data class CameraRoute(val mode: String? = null)
@Serializable object StampEditorRoute
@Serializable object ScannerGraph
@Serializable data class ScanCaptureRoute(val replaceId: String? = null)
@Serializable data class ScanCropRoute(val pageId: String, val flow: Boolean)
@Serializable data class ScanEditRoute(val pageId: String, val flow: Boolean)
@Serializable object ScanPagesRoute
@Serializable object ScanExportRoute
@Serializable object OcrRoute
@Serializable object FramesRoute
@Serializable data class FrameEditorRoute(val mediaId: Long = -1, val templateId: Long = -1, val frameKey: String? = null, val imageUri: String? = null)
@Serializable data class BatchRoute(val ids: String = "", val uris: String = "")
@Serializable data class GalleryRoute(val category: String = "ALL", val projectId: Long = -1)
@Serializable data class GalleryPickRoute(val frameKey: String? = null, val templateId: Long = -1)
@Serializable data class ViewerRoute(val mediaId: Long, val category: String = "ALL", val projectId: Long = -1)
@Serializable object RecycleBinRoute
@Serializable object ProjectsRoute
@Serializable data class ProjectEditRoute(val id: Long = -1)
@Serializable data class ProjectDetailRoute(val id: Long)
@Serializable object SettingsRoute
@Serializable object PermissionsRoute
@Serializable object BackupRoute
@Serializable object StorageRoute
@Serializable object HelpRoute
@Serializable object TemplatesRoute
@Serializable object PdfToolsRoute

@Composable
private fun scannerVm(nav: NavHostController, entry: NavBackStackEntry): ScannerViewModel {
    val parent = remember(entry) { nav.getBackStackEntry<ScannerGraph>() }
    return appViewModel(owner = parent) { ScannerViewModel(it) }
}

private fun NavHostController.toPages() = navigate(ScanPagesRoute) {
    popUpTo<ScanCaptureRoute> { inclusive = true }
    launchSingleTop = true
}

@Composable
fun AppNavHost(initialSettings: AppSettings, incoming: MutableStateFlow<List<Uri>>) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backStack by nav.currentBackStackEntryAsState()
    val dest = backStack?.destination
    val showBar = dest != null && (dest.hasRoute<HomeRoute>() || dest.hasRoute<FramesRoute>() || dest.hasRoute<GalleryRoute>())

    // Optional start screen (Home stays underneath so Back returns to it).
    var started by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!started) {
            started = true
            when (initialSettings.startScreen) {
                StartScreen.CAMERA -> nav.navigate(CameraRoute())
                StartScreen.SCANNER -> nav.navigate(ScannerGraph)
                StartScreen.HOME -> Unit
            }
        }
    }
    val shared by incoming.collectAsStateWithLifecycle()

    Scaffold(bottomBar = {
        if (showBar) NavigationBar {
            NavigationBarItem(dest!!.hasRoute<HomeRoute>(), { nav.navigate(HomeRoute) { popUpTo<HomeRoute> { inclusive = true }; launchSingleTop = true } }, { Icon(Icons.Filled.Home, null) }, label = { Text("Home") })
            NavigationBarItem(false, { nav.navigate(CameraRoute()) }, { Icon(Icons.Filled.CameraAlt, null) }, label = { Text("Camera") })
            NavigationBarItem(false, { nav.navigate(ScannerGraph) }, { Icon(Icons.Filled.DocumentScanner, null) }, label = { Text("Scanner") })
            NavigationBarItem(dest.hasRoute<FramesRoute>(), { nav.navigate(FramesRoute) { popUpTo<HomeRoute>(); launchSingleTop = true } }, { Icon(Icons.Filled.FilterFrames, null) }, label = { Text("Frames") })
            NavigationBarItem(dest.hasRoute<GalleryRoute>(), { nav.navigate(GalleryRoute()) { popUpTo<HomeRoute>(); launchSingleTop = true } }, { Icon(Icons.Filled.Collections, null) }, label = { Text("Gallery") })
        }
    }) { pad ->
        val barPad = if (showBar) pad.calculateBottomPadding() else 0.dp()
        Box(Modifier.padding(bottom = barPad).consumeWindowInsets(androidx.compose.foundation.layout.PaddingValues(bottom = barPad))) {
            NavHost(nav, startDestination = HomeRoute) {
                composable<HomeRoute> {
                    Box(Modifier.padding(top = pad.calculateTopPadding())) {
                        HomeScreen(
                            onCamera = { nav.navigate(CameraRoute(it.name)) },
                            onScanner = { nav.navigate(ScannerGraph) },
                            onFrames = { nav.navigate(FramesRoute) { launchSingleTop = true } },
                            onGallery = { nav.navigate(GalleryRoute()) { launchSingleTop = true } },
                            onProjects = { nav.navigate(ProjectsRoute) },
                            onTemplates = { nav.navigate(TemplatesRoute) },
                            onPdfTools = { nav.navigate(PdfToolsRoute) },
                            onSettings = { nav.navigate(SettingsRoute) },
                            onHelp = { nav.navigate(HelpRoute) },
                            onOpenItem = { nav.navigate(ViewerRoute(it.id)) },
                        )
                    }
                }
                composable<CameraRoute> { e ->
                    val r = e.toRoute<CameraRoute>()
                    CameraScreen(
                        initialMode = r.mode?.let { runCatching { CameraMode.valueOf(it) }.getOrNull() },
                        onBack = { nav.popBackStack() },
                        onOpenItem = { nav.navigate(ViewerRoute(it)) },
                        onEditStamp = { nav.navigate(StampEditorRoute) },
                        onManageFrames = { nav.navigate(FramesRoute) },
                        onFrameImported = { nav.navigate(FrameEditorRoute(mediaId = it)) },
                    )
                }
                composable<StampEditorRoute> { StampEditorScreen(onBack = { nav.popBackStack() }) }

                navigation<ScannerGraph>(startDestination = ScanCaptureRoute()) {
                    composable<ScanCaptureRoute> { e ->
                        val vm = scannerVm(nav, e)
                        val r = e.toRoute<ScanCaptureRoute>()
                        ScanCaptureScreen(vm, r.replaceId, onBack = { nav.popBackStack() }, onCropPage = { nav.navigate(ScanCropRoute(it, flow = true)) }, onPages = { nav.toPages() })
                    }
                    composable<ScanCropRoute> { e ->
                        val vm = scannerVm(nav, e)
                        val r = e.toRoute<ScanCropRoute>()
                        ScanCropScreen(vm, r.pageId, onBack = { nav.popBackStack() }, onNext = { if (r.flow) nav.navigate(ScanEditRoute(r.pageId, flow = true)) else nav.popBackStack() })
                    }
                    composable<ScanEditRoute> { e ->
                        val vm = scannerVm(nav, e)
                        val r = e.toRoute<ScanEditRoute>()
                        ScanEditScreen(vm, r.pageId, onBack = { nav.popBackStack() }, onCrop = { nav.navigate(ScanCropRoute(r.pageId, flow = false)) },
                            onDone = { if (r.flow) nav.toPages() else nav.popBackStack() })
                    }
                    composable<ScanPagesRoute> { e ->
                        val vm = scannerVm(nav, e)
                        ScanPagesScreen(vm, onBack = { nav.popBackStack() }, onAddPage = { nav.navigate(ScanCaptureRoute()) }, onRescan = { nav.navigate(ScanCaptureRoute(replaceId = it)) },
                            onEdit = { nav.navigate(ScanEditRoute(it, flow = false)) }, onCrop = { nav.navigate(ScanCropRoute(it, flow = false)) },
                            onOcr = { nav.navigate(OcrRoute) }, onExport = { nav.navigate(ScanExportRoute) })
                    }
                    composable<OcrRoute> { e -> OcrScreen(scannerVm(nav, e), onBack = { nav.popBackStack() }) }
                    composable<ScanExportRoute> { e ->
                        ScanExportScreen(scannerVm(nav, e), onBack = { nav.popBackStack() },
                            onOpenItem = { nav.navigate(ViewerRoute(it)) },
                            onFinished = { nav.popBackStack<HomeRoute>(inclusive = false) })
                    }
                }

                composable<FramesRoute> {
                    Box {
                        FramesScreen(
                            onOpenEditor = { key, tid, uri -> nav.navigate(FrameEditorRoute(templateId = tid, frameKey = key, imageUri = uri)) },
                            onBatch = { uris -> nav.navigate(BatchRoute(uris = uris.joinToString("\n"))) },
                            onOpenCameraFrame = { nav.navigate(CameraRoute(CameraMode.FRAME.name)) },
                            onPickFromGallery = { key, tid -> nav.navigate(GalleryPickRoute(key, tid)) },
                        )
                    }
                }
                composable<FrameEditorRoute> { e ->
                    val r = e.toRoute<FrameEditorRoute>()
                    FrameEditorScreen(r.mediaId, r.templateId, r.frameKey, r.imageUri, onBack = { nav.popBackStack() }, onOpenItem = { nav.navigate(ViewerRoute(it)) })
                }
                composable<BatchRoute> { e ->
                    val r = e.toRoute<BatchRoute>()
                    BatchScreen(r.ids.split(',').mapNotNull { it.trim().toLongOrNull() }, r.uris.split('\n').filter { it.isNotBlank() }.map { Uri.parse(it) },
                        onBack = { nav.popBackStack() }, onOpenGallery = { nav.navigate(GalleryRoute(GalleryCategory.FRAMED.name)) { popUpTo<HomeRoute>() } })
                }
                composable<GalleryRoute> { e ->
                    val r = e.toRoute<GalleryRoute>()
                    GalleryScreen(
                        initialCategory = runCatching { GalleryCategory.valueOf(r.category) }.getOrDefault(GalleryCategory.ALL),
                        initialProject = r.projectId.takeIf { it > 0 },
                        onOpen = { m, f -> nav.navigate(ViewerRoute(m.id, f.category.name, f.projectId ?: -1)) },
                        onBatch = { ids -> nav.navigate(BatchRoute(ids = ids.joinToString(","))) },
                        onRecycleBin = { nav.navigate(RecycleBinRoute) },
                        onPdfTools = { nav.navigate(PdfToolsRoute) },
                    )
                }
                composable<GalleryPickRoute> { e ->
                    val r = e.toRoute<GalleryPickRoute>()
                    GalleryScreen(GalleryCategory.ALL, null, onOpen = { _, _ -> }, onBatch = {}, onRecycleBin = {}, onPdfTools = {}, onBack = { nav.popBackStack() }, pickMode = true,
                        onPicked = { id -> nav.navigate(FrameEditorRoute(mediaId = id, templateId = r.templateId, frameKey = r.frameKey)) { popUpTo<GalleryPickRoute> { inclusive = true } } })
                }
                composable<ViewerRoute> { e ->
                    val r = e.toRoute<ViewerRoute>()
                    ViewerScreen(r.mediaId, runCatching { GalleryCategory.valueOf(r.category) }.getOrDefault(GalleryCategory.ALL), r.projectId.takeIf { it > 0 },
                        onBack = { nav.popBackStack() }, onFrame = { nav.navigate(FrameEditorRoute(mediaId = it)) })
                }
                composable<RecycleBinRoute> { RecycleBinScreen(onBack = { nav.popBackStack() }) }
                composable<ProjectsRoute> { ProjectsScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate(ProjectDetailRoute(it)) }, onCreate = { nav.navigate(ProjectEditRoute()) }) }
                composable<ProjectEditRoute> { e ->
                    val r = e.toRoute<ProjectEditRoute>()
                    ProjectEditScreen(r.id, onBack = { nav.popBackStack() }, onSaved = { id ->
                        if (r.id > 0) nav.popBackStack() else nav.navigate(ProjectDetailRoute(id)) { popUpTo<ProjectEditRoute> { inclusive = true } }
                    })
                }
                composable<ProjectDetailRoute> { e ->
                    val r = e.toRoute<ProjectDetailRoute>()
                    ProjectDetailScreen(r.id, onBack = { nav.popBackStack() }, onEdit = { nav.navigate(ProjectEditRoute(r.id)) },
                        onOpenItem = { m -> nav.navigate(ViewerRoute(m.id, GalleryCategory.ALL.name, r.id)) }, onCamera = { nav.navigate(CameraRoute(CameraMode.GPS.name)) })
                }
                composable<SettingsRoute> {
                    SettingsScreen(onBack = { nav.popBackStack() }, onStamp = { nav.navigate(StampEditorRoute) }, onBackup = { nav.navigate(BackupRoute) },
                        onStorage = { nav.navigate(StorageRoute) }, onPermissions = { nav.navigate(PermissionsRoute) }, onHelp = { nav.navigate(HelpRoute) },
                        onRecycleBin = { nav.navigate(RecycleBinRoute) })
                }
                composable<PermissionsRoute> { PermissionsScreen(onBack = { nav.popBackStack() }) }
                composable<BackupRoute> { BackupScreen(onBack = { nav.popBackStack() }) }
                composable<StorageRoute> { StorageScreen(onBack = { nav.popBackStack() }) }
                composable<HelpRoute> { HelpScreen(onBack = { nav.popBackStack() }) }
                composable<TemplatesRoute> { TemplatesScreen(onBack = { nav.popBackStack() }, onEditStamp = { nav.navigate(StampEditorRoute) }, onEditFrame = { nav.navigate(FrameEditorRoute(templateId = it)) }) }
                composable<PdfToolsRoute> { PdfToolsScreen(onBack = { nav.popBackStack() }) }
            }
        }
    }

    // Images shared into GeoProof from other apps.
    if (shared.isNotEmpty()) AlertDialog(
        onDismissRequest = { incoming.value = emptyList() },
        title = { Text("${shared.size} shared image(s)") },
        text = { Text("What would you like to do? The original images are not modified.") },
        confirmButton = {
            TextButton(onClick = {
                val list = shared; incoming.value = emptyList()
                if (list.size == 1) nav.navigate(FrameEditorRoute(imageUri = list[0].toString())) else nav.navigate(BatchRoute(uris = list.joinToString("\n")))
            }) { Text("Add frame / branding") }
        },
        dismissButton = {
            TextButton(onClick = {
                val list = shared; incoming.value = emptyList()
                scope.launch { list.forEach { runCatching { context.container.library.importImage(it, null) } }; nav.navigate(GalleryRoute()) }
            }) { Text("Import to gallery") }
        },
    )
}

private fun Int.dp() = androidx.compose.ui.unit.Dp(this.toFloat())
