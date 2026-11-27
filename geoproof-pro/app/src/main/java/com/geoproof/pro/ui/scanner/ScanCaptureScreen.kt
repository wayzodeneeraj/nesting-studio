package com.geoproof.pro.ui.scanner

import android.Manifest
import android.util.Size
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geoproof.pro.scanner.EdgeDetector
import com.geoproof.pro.scanner.GrayImage
import com.geoproof.pro.scanner.NPoint
import com.geoproof.pro.scanner.NQuad
import com.geoproof.pro.scanner.ScanMode
import com.geoproof.pro.ui.camera.ShutterButton
import com.geoproof.pro.ui.components.FileThumb
import com.geoproof.pro.ui.components.PermissionCard
import com.geoproof.pro.ui.components.ProgressDialog
import com.geoproof.pro.ui.components.rememberPermissions
import com.geoproof.pro.ui.theme.GpColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Y-plane (luma) of the analysis frame inside its crop rect, subsampled to about [target] px. */
private fun ImageProxy.grayInCrop(target: Int = 360): GrayImage {
    val plane = planes[0]
    val buf = plane.buffer
    val crop = cropRect
    val step = max(1, max(crop.width(), crop.height()) / target)
    val w = crop.width() / step; val h = crop.height() / step
    val out = IntArray(w * h)
    for (y in 0 until h) {
        val row = (crop.top + y * step) * plane.rowStride
        for (x in 0 until w) out[y * w + x] = buf.get(row + (crop.left + x * step) * plane.pixelStride).toInt() and 0xFF
    }
    return GrayImage(w, h, out)
}

/** Map a normalised point from sensor buffer orientation to upright display orientation. */
private fun NPoint.rotated(deg: Int) = when (deg) {
    90 -> NPoint(1 - y, x); 180 -> NPoint(1 - x, 1 - y); 270 -> NPoint(y, 1 - x); else -> this
}

private fun NQuad.rotated(deg: Int): NQuad {
    val pts = points().map { it.rotated(deg) }
    // Re-order to TL, TR, BR, BL after rotation.
    val sorted = pts.sortedBy { kotlin.math.atan2((it.y - pts.map { p -> p.y }.average()).toDouble(), (it.x - pts.map { p -> p.x }.average()).toDouble()) }
    val start = sorted.indices.minBy { sorted[it].x + sorted[it].y }
    val o = List(4) { sorted[(start + it) % 4] }
    return NQuad(o[0], o[1], o[2], o[3])
}

@Composable
fun ScanCaptureScreen(vm: ScannerViewModel, replaceId: String?, onBack: () -> Unit, onCropPage: (String) -> Unit, onPages: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val pending by vm.pendingResume.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val camPerm = rememberPermissions(Manifest.permission.CAMERA)
    LaunchedEffect(Unit) { if (!camPerm.granted) camPerm.request() }
    val rotation = LocalView.current.display?.rotation ?: Surface.ROTATION_0

    val previewView = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER } }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var torch by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(settings?.scanAutoCapture ?: false) }
    var liveQuad by remember { mutableStateOf<NQuad?>(null) }
    var liveConf by remember { mutableFloatStateOf(0f) }
    var capturing by remember { mutableStateOf(false) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isNotEmpty()) vm.importImages(uris) { ids -> if (ids.size == 1 && state.mode != ScanMode.MULTIPAGE && replaceId == null) onCropPage(ids[0]) else onPages() }
    }

    LaunchedEffect(camPerm.granted, size, rotation) {
        if (!camPerm.granted || size.width == 0) return@LaunchedEffect
        val provider = suspendCancellableCoroutine<ProcessCameraProvider> { cont ->
            val f = ProcessCameraProvider.getInstance(context); f.addListener({ cont.resume(f.get()) }, ContextCompat.getMainExecutor(context))
        }
        val ratio = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        val preview = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio).build()).setTargetRotation(rotation).build()
        preview.setSurfaceProvider(previewView.surfaceProvider)
        val cap = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setJpegQuality(95).setTargetRotation(rotation)
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio)
                .setResolutionStrategy(ResolutionStrategy(Size(4032, 3024), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()).build()
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setTargetRotation(rotation)
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio)
                .setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()).build()
        var last = 0L
        analysis.setAnalyzer(executor) { proxy ->
            try {
                val now = System.currentTimeMillis()
                if (now - last >= 140) {
                    last = now
                    val r = EdgeDetector.detect(proxy.grayInCrop())
                    val q = r?.quad?.rotated(proxy.imageInfo.rotationDegrees)
                    ContextCompat.getMainExecutor(context).execute { liveQuad = q; liveConf = r?.confidence ?: 0f }
                }
            } catch (_: Throwable) {
            } finally { proxy.close() }
        }
        delay(50)
        val group = UseCaseGroup.Builder().addUseCase(preview).addUseCase(cap).addUseCase(analysis)
        previewView.viewPort?.let { group.setViewPort(it) }
        runCatching {
            provider.unbindAll()
            camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, group.build())
            capture = cap
        }.onFailure { vm.showMessage("Camera unavailable: ${it.message}") }
    }
    LaunchedEffect(camera, torch) { camera?.let { if (it.cameraInfo.hasFlashUnit()) it.cameraControl.enableTorch(torch) } }

    fun takePhoto() {
        val cap = capture ?: return
        if (capturing) return
        capturing = true
        val raw = vm.newRawFile()
        cap.takePicture(ImageCapture.OutputFileOptions.Builder(raw).build(), ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(o: ImageCapture.OutputFileResults) {
                scope.launch {
                    try {
                        val id = vm.addCapture(raw, replaceId)
                        if (replaceId != null) onPages()
                        else if (state.mode != ScanMode.MULTIPAGE) onCropPage(id)
                        else vm.showMessage("Page ${vm.state.value.pages.size} added")
                    } finally { capturing = false }
                }
            }
            override fun onError(e: ImageCaptureException) { capturing = false; raw.delete(); vm.showMessage("Capture failed: ${e.message}") }
        })
    }

    // Auto-capture once the outline is confident and stable.
    var stableSince by remember { mutableStateOf(0L) }
    var prevQuad by remember { mutableStateOf<NQuad?>(null) }
    var cooldownUntil by remember { mutableStateOf(0L) }
    LaunchedEffect(liveQuad) {
        val q = liveQuad
        val p = prevQuad
        val now = System.currentTimeMillis()
        val stable = q != null && p != null && liveConf >= 0.55f && q.points().zip(p.points()).all { (a, b) -> abs(a.x - b.x) < 0.02f && abs(a.y - b.y) < 0.02f }
        if (!stable) stableSince = now
        prevQuad = q
        if (auto && stable && now - stableSince > 1500 && now > cooldownUntil && !capturing) { cooldownUntil = now + 2500; takePhoto() }
    }

    Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        if (!camPerm.granted) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center) {
                PermissionCard(Icons.Filled.DocumentScanner, "Camera access needed", "The scanner uses the camera only to photograph documents. You can also import existing photos.", camPerm)
                TextButton(onClick = { pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Import photos instead", color = Color.White) }
                TextButton(onClick = onBack) { Text("Back", color = Color.White) }
            }
        } else Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Text(if (replaceId != null) "Rescan page" else "Scanner", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = { torch = !torch }) { Icon(if (torch) Icons.Filled.FlashOn else Icons.Filled.FlashOff, "Torch", tint = Color.White) }
                IconButton(onClick = { auto = !auto }) { Icon(Icons.Filled.AutoMode, "Auto capture", tint = if (auto) GpColors.Teal else Color.White) }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ScanMode.entries) { m ->
                    FilterChip(selected = state.mode == m, onClick = { vm.setMode(m) }, label = { Text(m.label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(labelColor = Color.White, selectedContainerColor = GpColors.Teal, selectedLabelColor = Color.Black))
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                val landscape = maxWidth > maxHeight
                val ratio = if (landscape) 4f / 3f else 3f / 4f
                val bw = min(maxWidth.value, maxHeight.value * ratio)
                Box(Modifier.size(bw.dp, (bw / ratio).dp)) {
                    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize().onSizeChanged { size = it })
                    Canvas(Modifier.fillMaxSize().pointerInput(camera) {
                        detectTapGestures { off ->
                            val cam = camera ?: return@detectTapGestures
                            cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(previewView.meteringPointFactory.createPoint(off.x, off.y)).setAutoCancelDuration(3, TimeUnit.SECONDS).build())
                        }
                    }) {
                        liveQuad?.let { q ->
                            val pts = q.points().map { Offset(it.x * size.width, it.y * size.height) }
                            val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
                            val col = if (liveConf >= 0.55f) GpColors.Teal else GpColors.Warning
                            drawPath(path, col.copy(alpha = 0.18f))
                            drawPath(path, col, style = Stroke(3.dp.toPx()))
                            pts.forEach { drawCircle(col, 6.dp.toPx(), it) }
                        }
                    }
                    Text(when {
                        liveQuad == null -> "Point the camera at a document"
                        auto -> "Hold steady — auto capture"
                        else -> "Document detected"
                    }, Modifier.align(Alignment.TopCenter).padding(8.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 6.dp),
                        color = Color.White, fontSize = 12.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f))) { Icon(Icons.Filled.PhotoLibrary, "Import", tint = Color.White) }
                ShutterButton(enabled = capture != null && !capturing, busy = capturing) { takePhoto() }
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).border(2.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(10.dp)).clickable(enabled = state.pages.isNotEmpty()) { onPages() },
                    contentAlignment = Alignment.Center) {
                    state.pages.lastOrNull()?.processedPath?.let { FileThumb(File(it), Modifier.fillMaxSize()) }
                    if (state.pages.isNotEmpty()) Text("${state.pages.size}", Modifier.align(Alignment.TopEnd).padding(2.dp).clip(CircleShape).background(GpColors.Teal).padding(horizontal = 6.dp),
                        color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        message?.let { m ->
            LaunchedEffect(m) { delay(2500); vm.clearMessage() }
            Text(m, Modifier.align(Alignment.TopCenter).padding(top = 110.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xE6202830)).padding(12.dp), color = Color.White, fontSize = 13.sp)
        }
    }
    busy?.let { ProgressDialog(it.title, it.progress, it.detail) }
    pending?.let { p ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Unsaved scan found") },
            text = { Text("You have an unfinished scan \"${p.title.ifBlank { "Untitled" }}\". Resume it or start a new one? Starting new discards it.") },
            confirmButton = { TextButton(onClick = { vm.resume(); onPages() }) { Text("Resume") } },
            dismissButton = { TextButton(onClick = { vm.discardPending() }) { Text("Discard") } },
        )
    }
}
