package com.geoproof.pro.ui.camera

import android.Manifest
import android.content.Context
import android.media.MediaActionSound
import android.os.Build
import android.util.Size
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Exposure
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Grid3x3
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TimerOff
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geoproof.pro.core.Formatters
import com.geoproof.pro.data.settings.CameraMode
import com.geoproof.pro.data.settings.CaptureAspect
import com.geoproof.pro.data.settings.FlashChoice
import com.geoproof.pro.data.settings.ResolutionChoice
import com.geoproof.pro.frames.FieldResolver
import com.geoproof.pro.frames.FrameCompositor
import com.geoproof.pro.frames.PhotoMeta
import com.geoproof.pro.location.LocationFix
import com.geoproof.pro.location.LocationState
import com.geoproof.pro.stamp.StampData
import com.geoproof.pro.stamp.StampRenderer
import com.geoproof.pro.ui.components.FileThumb
import com.geoproof.pro.ui.components.PermissionCard
import com.geoproof.pro.ui.components.TextInputDialog
import com.geoproof.pro.ui.components.appViewModel
import com.geoproof.pro.ui.components.rememberPermissions
import com.geoproof.pro.ui.theme.GpColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min

private suspend fun cameraProvider(context: Context): ProcessCameraProvider = suspendCancellableCoroutine { cont ->
    val f = ProcessCameraProvider.getInstance(context)
    f.addListener({ runCatching { f.get() }.onSuccess { cont.resume(it) }.onFailure { cont.cancel(it) } }, ContextCompat.getMainExecutor(context))
}

private sealed interface GpsPrompt {
    data object NoPermission : GpsPrompt
    data class NoValidFix(val available: LocationFix?, val ageMs: Long?) : GpsPrompt
}

@Composable
fun CameraScreen(
    initialMode: CameraMode?,
    onBack: () -> Unit,
    onOpenItem: (Long) -> Unit,
    onEditStamp: () -> Unit,
    onManageFrames: () -> Unit,
    onFrameImported: (Long) -> Unit,
) {
    val vm = appViewModel { CameraViewModel(it) }
    val settingsState by vm.settings.collectAsStateWithLifecycle()
    val s = settingsState ?: return
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var mode by rememberSaveable { mutableStateOf(initialMode ?: s.defaultCameraMode) }
    var lensFront by rememberSaveable { mutableStateOf(false) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val loc by vm.location.collectAsStateWithLifecycle()
    val heading by vm.heading.collectAsStateWithLifecycle()
    val address by vm.address.collectAsStateWithLifecycle()
    val map by vm.map.collectAsStateWithLifecycle()
    val stampLogo by vm.stampLogo.collectAsStateWithLifecycle()
    val frameDoc by vm.frameDoc.collectAsStateWithLifecycle()
    val frameRes by vm.frameRes.collectAsStateWithLifecycle()
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val customFrames by vm.customFrames.collectAsStateWithLifecycle()
    val templates by vm.frameTemplates.collectAsStateWithLifecycle()

    val camPerm = rememberPermissions(Manifest.permission.CAMERA)
    val locPerm = rememberPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    val needsLocation = mode == CameraMode.GPS || (mode == CameraMode.FRAME && vm.frameUsesLocation(frameDoc))

    LaunchedEffect(Unit) { if (!camPerm.granted) camPerm.request() }
    LaunchedEffect(mode, needsLocation) { if (needsLocation && !locPerm.granted && !locPerm.permanentlyDenied) locPerm.request() }

    // Foreground-only location: runs while this screen is visible and the mode needs it.
    DisposableEffect(lifecycleOwner, needsLocation, locPerm.granted) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START && needsLocation) vm.startLocation()
            if (e == Lifecycle.Event.ON_STOP) vm.stopLocation()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        if (needsLocation && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) vm.startLocation() else vm.stopLocation()
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs); vm.stopLocation() }
    }

    val rotation = view.display?.rotation ?: Surface.ROTATION_0
    LaunchedEffect(rotation) { vm.setDisplayRotation(rotation) }

    val previewView = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER } }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var zoomRange by remember { mutableStateOf(1f..1f) }
    var exposure by remember { mutableIntStateOf(0) }
    var exposureRange by remember { mutableStateOf(0..0) }
    var hasFlash by remember { mutableStateOf(false) }
    var hasFront by remember { mutableStateOf(true) }
    var bindError by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val landscape = maxWidth > maxHeight
        val wide = s.captureAspect == CaptureAspect.RATIO_16_9
        val cameraDoc = frameDoc?.let { vm.cameraFrameDoc(it, !landscape, wide) }

        // ------------------------------------------------------------ binding
        LaunchedEffect(camPerm.granted, lensFront, s.resolution, s.captureAspect, s.maximizeQuality, s.jpegQuality, previewSize, rotation, mode) {
            if (!camPerm.granted || previewSize.width == 0) return@LaunchedEffect
            try {
                val provider = cameraProvider(context)
                hasFront = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                val selector = if (lensFront && hasFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val ratio = s.captureAspect.ratio
                val useWide = wide && mode != CameraMode.FRAME
                val aspectStrategy = if (useWide) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
                val resStrategy = if (s.resolution == ResolutionChoice.MAX) ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY
                else ResolutionStrategy(Size(s.resolution.longSide, (s.resolution.longSide / (if (useWide) ratio else 4f / 3f)).toInt()), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                val preview = Preview.Builder()
                    .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(aspectStrategy).build())
                    .setTargetRotation(rotation).build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val capture = ImageCapture.Builder()
                    .setCaptureMode(if (s.maximizeQuality) ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY else ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setJpegQuality(s.jpegQuality.coerceIn(1, 100))
                    .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(aspectStrategy).setResolutionStrategy(resStrategy).build())
                    .setTargetRotation(rotation)
                    .build()
                // The ViewPort crops the saved photo to exactly what the preview shows.
                delay(50)
                val group = UseCaseGroup.Builder().addUseCase(preview).addUseCase(capture)
                previewView.viewPort?.let { group.setViewPort(it) }
                provider.unbindAll()
                val cam = provider.bindToLifecycle(lifecycleOwner, selector, group.build())
                camera = cam; imageCapture = capture; bindError = null
                hasFlash = cam.cameraInfo.hasFlashUnit()
                val zs = cam.cameraInfo.zoomState.value
                zoomRange = (zs?.minZoomRatio ?: 1f)..(zs?.maxZoomRatio ?: 1f)
                zoom = zs?.zoomRatio ?: 1f
                val es = cam.cameraInfo.exposureState
                exposureRange = if (es.isExposureCompensationSupported) es.exposureCompensationRange.lower..es.exposureCompensationRange.upper else 0..0
                exposure = es.exposureCompensationIndex
            } catch (e: Exception) {
                bindError = "Camera unavailable: ${e.message}"
            }
        }
        LaunchedEffect(camera, s.flash) {
            val cam = camera ?: return@LaunchedEffect
            imageCapture?.flashMode = when (s.flash) { FlashChoice.AUTO -> ImageCapture.FLASH_MODE_AUTO; FlashChoice.ON -> ImageCapture.FLASH_MODE_ON; else -> ImageCapture.FLASH_MODE_OFF }
            if (cam.cameraInfo.hasFlashUnit()) cam.cameraControl.enableTorch(s.flash == FlashChoice.TORCH)
        }

        // ------------------------------------------------------------ capture flow
        val sound = remember { MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) } }
        DisposableEffect(Unit) { onDispose { sound.release() } }
        var countdown by remember { mutableStateOf<Int?>(null) }
        val flashAnim = remember { Animatable(0f) }
        var gpsPrompt by remember { mutableStateOf<GpsPrompt?>(null) }
        var showGpsSheet by remember { mutableStateOf(false) }
        var showSettings by remember { mutableStateOf(false) }
        var showExposure by remember { mutableStateOf(false) }
        var showRemarks by remember { mutableStateOf(false) }
        var showProjects by remember { mutableStateOf(false) }
        var focusPoint by remember { mutableStateOf<Offset?>(null) }
        var focusTick by remember { mutableLongStateOf(0L) }

        fun currentValidFix(): LocationFix? = (loc as? LocationState.Fixed)?.takeIf { it.isCurrent }?.fix

        fun doCapture(acceptedFix: LocationFix?) {
            val cap = imageCapture ?: return
            val fix = if (acceptedFix != null) currentValidFix() ?: acceptedFix else null
            val snap = vm.snapshot(mode, fix, !landscape, wide) ?: return
            val raw = vm.newRawFile()
            val mustSound = Build.VERSION.SDK_INT >= 33 && MediaActionSound.mustPlayShutterSound()
            if (s.shutterSound || mustSound) sound.play(MediaActionSound.SHUTTER_CLICK)
            scope.launch { flashAnim.snapTo(0.85f); flashAnim.animateTo(0f, tween(260)) }
            val meta = ImageCapture.Metadata().apply { isReversedHorizontal = lensFront && s.mirrorFrontCamera }
            cap.takePicture(ImageCapture.OutputFileOptions.Builder(raw).setMetadata(meta).build(), ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) = vm.process(raw, snap)
                    override fun onError(exception: ImageCaptureException) { raw.delete(); vm.error("Capture failed: ${exception.message}") }
                })
        }

        fun startCapture(fix: LocationFix?) {
            if (s.timerSeconds > 0) scope.launch {
                for (i in s.timerSeconds downTo 1) { countdown = i; delay(1000) }
                countdown = null
                doCapture(fix)
            } else doCapture(fix)
        }

        fun onShutter() {
            if (countdown != null) return
            when {
                mode == CameraMode.GPS && !locPerm.granted -> gpsPrompt = GpsPrompt.NoPermission
                mode == CameraMode.GPS -> {
                    val st = loc
                    val valid = currentValidFix()
                    if (valid != null) startCapture(valid)
                    else gpsPrompt = GpsPrompt.NoValidFix(
                        available = (st as? LocationState.Fixed)?.fix ?: (st as? LocationState.Searching)?.lastKnown,
                        ageMs = (st as? LocationState.Fixed)?.ageMillis,
                    )
                }
                mode == CameraMode.FRAME && needsLocation -> startCapture(currentValidFix())
                else -> startCapture(null)
            }
        }

        val pickImport = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
            if (uris.isNotEmpty()) vm.importImages(uris) { items ->
                if (mode == CameraMode.FRAME && items.size == 1) onFrameImported(items[0].id)
                else vm.error("Imported ${items.size} photo(s) to the gallery")
            }
        }

        // ------------------------------------------------------------ preview region
        val previewRegion: @Composable (Modifier) -> Unit = { mod ->
            BoxWithConstraints(mod, contentAlignment = Alignment.Center) {
                val ratio: Float = when {
                    mode == CameraMode.FRAME && cameraDoc != null -> {
                        val pw = if (landscape) 4000 else 3000; val ph = if (landscape) 3000 else 4000
                        val (cw, ch) = FrameCompositor.canvasSize(cameraDoc, pw, ph, frameRes)
                        cw.toFloat() / ch
                    }
                    landscape -> s.captureAspect.ratio
                    else -> 1f / s.captureAspect.ratio
                }
                val bw = min(maxWidth.value, maxHeight.value * ratio)
                val bh = bw / ratio
                Box(Modifier.size(bw.dp, bh.dp)) {
                    val boxPx = with(density) { IntSize(bw.dp.roundToPx(), bh.dp.roundToPx()) }
                    val values = if (mode == CameraMode.FRAME && cameraDoc != null) {
                        val f = currentValidFix()
                        FieldResolver.resolve(cameraDoc, s, project, PhotoMeta(System.currentTimeMillis(), f?.latitude, f?.longitude, address?.fullAddress, "GP-…", s.stampRemarks.ifBlank { null }))
                    } else emptyMap()
                    val pr = if (mode == CameraMode.FRAME && cameraDoc != null) FrameCompositor.photoRect(cameraDoc, boxPx.width, boxPx.height, values, frameRes)
                    else android.graphics.RectF(0f, 0f, boxPx.width.toFloat(), boxPx.height.toFloat())
                    val prW = with(density) { pr.width().toDp() }; val prH = with(density) { pr.height().toDp() }
                    Box(Modifier.offset { IntOffset(pr.left.toInt(), pr.top.toInt()) }.size(prW, prH)) {
                        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize().onSizeChanged { previewSize = it })
                        // Gestures: tap-to-focus, pinch-to-zoom.
                        Box(Modifier.fillMaxSize()
                            .pointerInput(camera) {
                                detectTransformGestures { _, _, zoomChange, _ ->
                                    val cam = camera ?: return@detectTransformGestures
                                    zoom = (zoom * zoomChange).coerceIn(zoomRange.start, zoomRange.endInclusive)
                                    cam.cameraControl.setZoomRatio(zoom)
                                }
                            }
                            .pointerInput(camera) {
                                detectTapGestures { off ->
                                    val cam = camera ?: return@detectTapGestures
                                    val p = previewView.meteringPointFactory.createPoint(off.x, off.y)
                                    cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(p, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                                        .setAutoCancelDuration(4, TimeUnit.SECONDS).build())
                                    focusPoint = off; focusTick = System.currentTimeMillis()
                                }
                            })
                        if (s.gridLines) GridOverlay()
                        focusPoint?.let { fp -> FocusRing(fp, focusTick) { focusPoint = null } }
                    }
                    // Overlays drawn exactly as they will be rendered into the photo.
                    if (mode == CameraMode.GPS && s.visibleStamp) {
                        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                        LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
                        val fix = currentValidFix()
                        val formats = StampRenderer.formatsFor(s.stampConfig, s.dateFormat, s.use24h, s.coordinateFormat)
                        val data = StampData(now, fix, if (fix != null) address else null, if (fix != null) heading else null, project?.name,
                            project?.organization?.takeIf { it.isNotBlank() } ?: s.profileOrganization, s.stampRemarks, "${s.referencePrefix.ifBlank { "GP" }}-${java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)}-${"%04d".format(s.referenceCounter)}", stampLogo, if (fix != null) map else null)
                        Canvas(Modifier.fillMaxSize()) { drawIntoCanvas { StampRenderer.draw(it.nativeCanvas, size.width.toInt(), size.height.toInt(), s.stampConfig, data, formats) } }
                    }
                    if (mode == CameraMode.FRAME && cameraDoc != null) {
                        Canvas(Modifier.fillMaxSize()) { drawIntoCanvas { FrameCompositor.render(it.nativeCanvas, size.width.toInt(), size.height.toInt(), cameraDoc, null, values, frameRes) } }
                    }
                    if (flashAnim.value > 0f) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = flashAnim.value)))
                    countdown?.let { Text("$it", Modifier.align(Alignment.Center), color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Bold) }
                    if (showExposure && exposureRange.last > exposureRange.first) {
                        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Exposure, null, tint = Color.White)
                            Slider(value = exposure.toFloat(), onValueChange = { v -> exposure = v.toInt(); camera?.cameraControl?.setExposureCompensationIndex(exposure) },
                                valueRange = exposureRange.first.toFloat()..exposureRange.last.toFloat(), steps = max(0, exposureRange.last - exposureRange.first - 1), modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                            Text(if (exposure > 0) "+$exposure" else "$exposure", color = Color.White, fontSize = 12.sp)
                        }
                    }
                    if (zoom > 1.01f || zoom < 0.99f) Text(String.format(java.util.Locale.US, "%.1fx", zoom), Modifier.align(Alignment.TopCenter).padding(top = 8.dp)
                        .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 10.dp, vertical = 4.dp), color = Color.White, fontSize = 13.sp)
                }
            }
        }

        // ------------------------------------------------------------ top controls
        val topIcons: @Composable () -> Unit = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            if (hasFlash) IconButton(onClick = {
                val next = FlashChoice.entries[(s.flash.ordinal + 1) % FlashChoice.entries.size]; vm.update { it.copy(flash = next) }
            }) {
                Icon(when (s.flash) { FlashChoice.OFF -> Icons.Filled.FlashOff; FlashChoice.AUTO -> Icons.Filled.FlashAuto; FlashChoice.ON -> Icons.Filled.FlashOn; FlashChoice.TORCH -> Icons.Filled.FlashlightOn },
                    "Flash: ${s.flash.label}", tint = Color.White)
            }
            IconButton(onClick = { val next = when (s.timerSeconds) { 0 -> 3; 3 -> 5; 5 -> 10; else -> 0 }; vm.update { it.copy(timerSeconds = next) } }) {
                Box { Icon(if (s.timerSeconds == 0) Icons.Filled.TimerOff else Icons.Filled.Timer, "Timer", tint = Color.White)
                    if (s.timerSeconds > 0) Text("${s.timerSeconds}", Modifier.align(Alignment.BottomEnd), color = GpColors.Teal, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
            }
            IconButton(onClick = { vm.update { it.copy(gridLines = !it.gridLines) } }) { Icon(if (s.gridLines) Icons.Filled.Grid3x3 else Icons.Filled.GridOff, "Grid", tint = Color.White) }
            if (exposureRange.last > exposureRange.first) IconButton(onClick = { showExposure = !showExposure }) { Icon(Icons.Filled.Exposure, "Exposure", tint = if (showExposure) GpColors.Teal else Color.White) }
            IconButton(onClick = { showSettings = true }) { Icon(Icons.Filled.Settings, "Camera settings", tint = Color.White) }
        }

        val modeTabs: @Composable () -> Unit = {
            CameraMode.entries.forEach { m ->
                Text(m.label.uppercase(), color = if (m == mode) GpColors.Teal else Color.White.copy(alpha = 0.8f), fontWeight = if (m == mode) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(50)).clickable { mode = m }.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }

        val infoRow: @Composable () -> Unit = {
            if (mode == CameraMode.GPS || mode == CameraMode.FRAME) {
                Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        SmallChip(Icons.Filled.Work, project?.name ?: "No project") { showProjects = true }
                        DropdownMenu(expanded = showProjects, onDismissRequest = { showProjects = false }) {
                            DropdownMenuItem(text = { Text("No project") }, onClick = { vm.setActiveProject(null); showProjects = false })
                            projects.forEach { p -> DropdownMenuItem(text = { Text(p.name) }, onClick = { vm.setActiveProject(p.id); showProjects = false }) }
                        }
                    }
                    SmallChip(Icons.Filled.Edit, if (s.stampRemarks.isBlank()) "Remarks" else s.stampRemarks.take(18)) { showRemarks = true }
                    if (mode == CameraMode.GPS) SmallChip(Icons.Filled.Settings, "Stamp") { onEditStamp() }
                }
            }
        }

        val bottomControls: @Composable () -> Unit = {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).border(2.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .clickable { (ui.lastSaved ?: recent)?.let { onOpenItem(it.id) } ?: pickImport.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                contentAlignment = Alignment.Center) {
                val item = ui.lastSaved ?: recent
                if (item?.thumbFileName != null) FileThumb(File(context.filesDir, "library/" + item.thumbFileName), Modifier.fillMaxSize())
                else Icon(Icons.Filled.PhotoLibrary, "Gallery", tint = Color.White)
            }
            ShutterButton(enabled = camera != null && countdown == null, busy = ui.processing > 0) { onShutter() }
            IconButton(onClick = { lensFront = !lensFront }, enabled = hasFront, modifier = Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f))) {
                Icon(Icons.Filled.Cameraswitch, "Switch camera", tint = Color.White)
            }
        }

        if (!camPerm.granted) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.Center) {
                PermissionCard(Icons.Filled.CameraAlt, "Camera access needed",
                    "GeoProof Pro uses the camera only to take photos and scan documents. Photos stay on your device. You can still import photos from your gallery.", camPerm)
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = { pickImport.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Import from gallery instead", color = Color.White) }
                TextButton(onClick = onBack) { Text("Back", color = Color.White) }
            }
        } else if (!landscape) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                    topIcons()
                    Spacer(Modifier.weight(1f))
                    if (needsLocation) GpsChip(gpsChip(loc, locPerm.granted)) { showGpsSheet = true }
                    Spacer(Modifier.width(8.dp))
                }
                previewRegion(Modifier.weight(1f).fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                infoRow()
                if (mode == CameraMode.FRAME) FrameCarousel(s.activeFrameKey, customFrames, templates, vm::setFrameKey, onManageFrames)
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center) { modeTabs() }
                Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { bottomControls() }
            }
        } else {
            Row(Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(Modifier.fillMaxHeight().width(56.dp), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) { topIcons() }
                previewRegion(Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.fillMaxHeight().width(if (mode == CameraMode.FRAME) 300.dp else 220.dp).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                    if (needsLocation) GpsChip(gpsChip(loc, locPerm.granted)) { showGpsSheet = true }
                    infoRow()
                    if (mode == CameraMode.FRAME) FrameCarousel(s.activeFrameKey, customFrames, templates, vm::setFrameKey, onManageFrames)
                    Row { modeTabs() }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) { bottomControls() }
                }
            }
        }

        (bindError ?: ui.message)?.let { msg ->
            LaunchedEffect(msg) { delay(4000); vm.clearMessage(); if (msg == bindError) Unit }
            Text(msg, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 60.dp, start = 16.dp, end = 16.dp)
                .clip(RoundedCornerShape(12.dp)).background(Color(0xE6202830)).clickable { vm.clearMessage() }.padding(12.dp), color = Color.White, fontSize = 13.sp)
        }

        when (val p = gpsPrompt) {
            GpsPrompt.NoPermission -> AlertDialog(
                onDismissRequest = { gpsPrompt = null },
                title = { Text("Location not allowed") },
                text = { Text("Without location permission the photo will be saved without coordinates, address or GPS stamp values.") },
                confirmButton = { TextButton(onClick = { gpsPrompt = null; startCapture(null) }) { Text("Capture without location") } },
                dismissButton = { TextButton(onClick = { gpsPrompt = null; locPerm.request() }) { Text("Allow location") } },
            )
            is GpsPrompt.NoValidFix -> AlertDialog(
                onDismissRequest = { gpsPrompt = null },
                title = { Text("No current GPS fix") },
                text = {
                    Column {
                        Text("A reliable location is not available yet. GeoProof never estimates coordinates.")
                        p.available?.let { f ->
                            Spacer(Modifier.height(8.dp))
                            Text("Last reported fix: ${f.accuracyM?.let { Formatters.accuracy(it) } ?: "accuracy unknown"}" + (p.ageMs?.let { ", ${Formatters.ageDescription(it)} old" } ?: ""),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(onClick = { gpsPrompt = null }) { Text("Wait for GPS") }
                        p.available?.let { f -> TextButton(onClick = { gpsPrompt = null; startCapture(f) }) { Text("Use last reported fix") } }
                        TextButton(onClick = { gpsPrompt = null; startCapture(null) }) { Text("Capture without location") }
                    }
                },
            )
            null -> Unit
        }
        if (showGpsSheet) GpsDetailsSheet(loc, locPerm.granted, address, ui.addressStatus, heading, s, onRequestPermission = { locPerm.request() },
            onEnableAddress = { v -> vm.update { it.copy(addressLookup = v) } }, onDismiss = { showGpsSheet = false })
        if (showSettings) CameraSettingsSheet(s, { t -> vm.update(t) }, { showSettings = false }, onEditStamp)
        if (showRemarks) TextInputDialog("Remarks", s.stampRemarks, "Printed on stamps / frames", singleLine = false, onDismiss = { showRemarks = false }) { vm.setRemarks(it.trim()) }
    }
}

@Composable
private fun SmallChip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, color = Color.White, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun GridOverlay() {
    Canvas(Modifier.fillMaxSize()) {
        val c = Color.White.copy(alpha = 0.45f)
        for (i in 1..2) {
            drawLine(c, Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height), 1.5f)
            drawLine(c, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1.5f)
        }
    }
}

@Composable
private fun FocusRing(p: Offset, tick: Long, onDone: () -> Unit) {
    val anim = remember(tick) { Animatable(1.4f) }
    LaunchedEffect(tick) { anim.animateTo(1f, tween(220)); delay(900); onDone() }
    Canvas(Modifier.fillMaxSize()) { drawCircle(GpColors.Teal, radius = 34.dp.toPx() * anim.value, center = p, style = Stroke(2.dp.toPx())) }
}
