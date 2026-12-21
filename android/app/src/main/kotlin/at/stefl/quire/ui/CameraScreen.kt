package at.stefl.quire.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import at.stefl.quire.R
import at.stefl.quire.scan.Look
import at.stefl.quire.scan.Page
import at.stefl.quire.scan.PageFinder
import at.stefl.quire.scan.PageQuality
import at.stefl.quire.scan.PageRenderer
import at.stefl.quire.scan.Scanner
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.opencv.core.CvType
import org.opencv.core.Mat

/** A page outline in the coordinates of the preview, in pixels. */
private typealias Outline = List<Offset>

/**
 * The camera (spec/flow.md, 3): live edges, "Hold still…", a shot by itself when the page is still
 * for a second, or a tap on the shutter.
 */
@Composable
fun CameraScreen(
    scanner: Scanner,
    pages: List<Page>,
    /** The look of a page as it is made (Auto picked); null while Auto looks at it. */
    lookOf: (Page) -> Look?,
    autoShot: Boolean,
    retake: Boolean,
    onPhoto: (File) -> Unit,
    onDone: () -> Unit,
    onClose: () -> Unit,
    onPhotos: () -> Unit,
) {
    val context = LocalContext.current
    // An emulator or a device without a camera; or a camera that does not start.
    var available by remember {
        mutableStateOf(context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY))
    }
    fun allowed() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(allowed()) }
    // The camera may have been allowed in the system settings meanwhile.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = allowed() }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            granted = it
        }
    LaunchedEffect(Unit) {
        if (available && !granted) permission.launch(Manifest.permission.CAMERA)
    }
    // After "Don't allow" twice the system asks no more: then the button opens the app's settings.
    fun allow() {
        val activity = context as Activity
        if (activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            permission.launch(Manifest.permission.CAMERA)
        } else {
            activity.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", context.packageName, null))
            )
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            !available -> NoCamera(null, onClose, onPhotos)
            granted ->
                LiveCamera(
                    scanner,
                    pages,
                    lookOf,
                    autoShot,
                    retake,
                    onPhoto,
                    onDone,
                    onClose,
                    onPhotos,
                    onUnavailable = { available = false },
                )
            else -> NoCamera(onAllow = ::allow, onClose, onPhotos)
        }
    }
}

/**
 * No camera: not allowed ([onAllow] asks), or none on this device ([onAllow] null, spec/flow.md:
 * "The camera is not available here."). Photos can be imported instead.
 */
@Composable
private fun NoCamera(onAllow: (() -> Unit)?, onClose: () -> Unit, onPhotos: () -> Unit) {
    Column(
        Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp)
            .verticalScroll(rememberScrollState())
    ) {
        CameraTopBar(flash = null, onFlash = {}, onClose = onClose, onPhotos = null)
        Spacer(Modifier.height(48.dp))
        Column(
            Modifier.widthIn(max = MAX_WIDTH).align(Alignment.CenterHorizontally),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(
                    if (onAllow == null) R.string.camera_unavailable else R.string.camera_needed
                ),
                style = Type.body,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
            if (onAllow != null) {
                PrimaryButton(stringResource(R.string.allow_camera), onAllow)
                Spacer(Modifier.height(10.dp))
                SecondaryButton(stringResource(R.string.import_photos_button), onPhotos)
            } else {
                PrimaryButton(
                    stringResource(R.string.import_photos_button),
                    onPhotos,
                    icon = Icons.Rounded.PhotoLibrary,
                )
            }
        }
    }
}

@Composable
private fun LiveCamera(
    scanner: Scanner,
    pages: List<Page>,
    /** The look of a page as it is made (Auto picked); null while Auto looks at it. */
    lookOf: (Page) -> Look?,
    autoShot: Boolean,
    retake: Boolean,
    onPhoto: (File) -> Unit,
    onDone: () -> Unit,
    onClose: () -> Unit,
    onPhotos: () -> Unit,
    onUnavailable: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val executor = remember { Executors.newSingleThreadExecutor() }
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
        }
    }
    var outline by remember { mutableStateOf<Outline?>(null) }
    var stillSince by remember { mutableStateOf<Long?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var flash by remember { mutableStateOf(false) }
    var taking by remember { mutableStateOf(false) }
    // After a shot, the next one waits until the page moved (the next page is put down).
    var armed by remember { mutableStateOf(true) }
    // When the page had been still long enough: from then on the shot waits for a sharp frame.
    var readyAt by remember { mutableStateOf<Long?>(null) }
    // When the last photo was taken, for the word "Taken".
    var takenAt by remember { mutableStateOf<Long?>(null) }
    val whiteFlash = remember { Animatable(0f) }
    val currentAutoShot by rememberUpdatedState(autoShot)
    val currentOnPhoto by rememberUpdatedState(onPhoto)
    val currentOnDone by rememberUpdatedState(onDone)

    fun shoot() {
        if (taking) return
        taking = true
        armed = false
        readyAt = null
        scope.launch {
            whiteFlash.snapTo(0.7f)
            whiteFlash.animateTo(0f, tween(260))
        }
        val file =
            File(context.cacheDir, "camera/${UUID.randomUUID()}.jpg").apply {
                parentFile!!.mkdirs()
            }
        controller.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    taking = false
                    // A short tap in the hand: the page is taken.
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    takenAt = SystemClock.uptimeMillis()
                    currentOnPhoto(file)
                    if (retake) currentOnDone()
                }

                override fun onError(exception: ImageCaptureException) {
                    taking = false
                    armed = true
                }
            },
        )
    }

    DisposableEffect(controller) {
        lateinit var finder: LiveFinder
        finder = LiveFinder { found, sharp ->
            // On the main thread: smooth the outline, follow how still it is, shoot when still.
            val previous = outline
            val now = SystemClock.uptimeMillis()
            if (found == null) {
                outline = null
                stillSince = null
                armed = true
            } else {
                val moved = previous?.let { movement(it, found) } ?: Float.MAX_VALUE
                outline = previous?.takeIf { moved < 0.08f }?.let { smooth(it, found) } ?: found
                if (moved < STILL) {
                    if (stillSince == null) stillSince = now
                } else {
                    stillSince = null
                    if (moved > 0.04f) armed = true
                }
            }
            val since = stillSince
            progress =
                if (since == null || !armed) 0f
                else ((now - since) / HOLD_MS.toFloat()).coerceIn(0f, 1f)
            // Only a still page is looked at for its sharpness (spec/quality.md).
            finder.measure = since != null && armed && currentAutoShot
            if (progress >= 1f && currentAutoShot && armed) {
                // A shake would end in a blurry page: up to 2 s more for a sharp frame.
                val ready = readyAt ?: now.also { readyAt = it }
                if (sharp == true || now - ready >= SHARP_WAIT_MS) shoot()
            } else {
                readyAt = null
            }
        }
        controller.setImageAnalysisAnalyzer(executor, finder)
        try {
            controller.bindToLifecycle(lifecycleOwner)
        } catch (e: IllegalStateException) {
            onUnavailable()
        }
        // A camera that does not start (no back camera, or it is in use and broken) is said as
        // none, not a black screen.
        controller.initializationFuture.addListener(
            {
                val started =
                    runCatching { controller.initializationFuture.get() }.isSuccess &&
                        controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                if (!started) onUnavailable()
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            controller.clearImageAnalysisAnalyzer()
            controller.unbind()
            executor.shutdown()
        }
    }
    LaunchedEffect(flash) {
        controller.imageCaptureFlashMode =
            if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = {
                PreviewView(it).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    this.controller = controller
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        outline?.let { PageOutline(it) }
        Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = whiteFlash.value)))
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                CameraTopBar(
                    flash = flash,
                    onFlash = { flash = !flash },
                    onClose = onClose,
                    onPhotos = onPhotos,
                )
            }
            Spacer(Modifier.weight(1f))
            // "Taken" for a moment after a shot; then what the camera sees.
            val taken = takenAt
            LaunchedEffect(taken) {
                if (taken != null) {
                    delay(TAKEN_MS)
                    takenAt = null
                }
            }
            val hint =
                when {
                    taken != null -> stringResource(R.string.taken)
                    outline == null -> stringResource(R.string.looking_for_page)
                    autoShot -> stringResource(R.string.hold_still)
                    else -> stringResource(R.string.tap_shutter)
                }
            Text(
                hint,
                style = Type.label.copy(fontSize = Type.caption.fontSize),
                color = Color.Black,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier.align(Alignment.CenterHorizontally)
                        .padding(horizontal = 24.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.92f))
                        .padding(horizontal = 14.dp, vertical = 7.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(Modifier.weight(1f).height(72.dp), contentAlignment = Alignment.CenterStart) {
                    pages.lastOrNull()?.let { last ->
                        val description =
                            pluralStringResource(R.plurals.pages_taken, pages.size, pages.size)
                        // The badge sits on the corner of the thumbnail.
                        Box(
                            Modifier.clearAndSetSemantics {
                                    contentDescription = description
                                    role = Role.Button
                                }
                                .clickable(onClick = onDone)
                        ) {
                            PagePicture(
                                scanner,
                                last,
                                lookOf(last),
                                side = 240,
                                modifier =
                                    Modifier.padding(top = 8.dp, end = 8.dp)
                                        .size(width = 48.dp, height = 64.dp)
                                        .clip(RoundedCornerShape(5.dp)),
                            )
                            Badge(pages.size, Modifier.align(Alignment.TopEnd))
                        }
                    }
                }
                Shutter(progress, onClick = ::shoot)
                Box(Modifier.weight(1f).height(72.dp), contentAlignment = Alignment.CenterEnd) {
                    if (pages.isNotEmpty() || retake) {
                        Text(
                            stringResource(if (retake) R.string.cancel else R.string.done),
                            style = Type.bodyStrong,
                            color = Color.Black,
                            maxLines = 1,
                            modifier =
                                Modifier.heightIn(min = 48.dp)
                                    .wrapContentHeight()
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White)
                                    .clickable(
                                        role = Role.Button,
                                        onClick = if (retake) onClose else onDone,
                                    )
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraTopBar(
    flash: Boolean?,
    onFlash: () -> Unit,
    onClose: () -> Unit,
    /** Null: no Photos button (the screen without a camera has its own). */
    onPhotos: (() -> Unit)?,
) {
    val buttonColors =
        IconButtonDefaults.iconButtonColors(
            containerColor = Color.White.copy(alpha = 0.16f),
            contentColor = Color.White,
        )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose, colors = buttonColors) {
            Icon(Icons.Rounded.Close, stringResource(R.string.close))
        }
        Spacer(Modifier.weight(1f))
        if (onPhotos != null) {
            Row(
                Modifier.heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.16f))
                    .clickable(role = Role.Button, onClick = onPhotos)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.PhotoLibrary,
                    null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.photos),
                    style = Type.label.copy(fontSize = Type.caption.fontSize),
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
        if (flash != null) {
            Spacer(Modifier.width(10.dp))
            IconButton(onClick = onFlash, colors = buttonColors) {
                Icon(
                    if (flash) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                    stringResource(R.string.flash),
                )
            }
        }
    }
}

/** The shutter: a white disc in a ring that closes while the page is still. */
@Composable
private fun Shutter(progress: Float, onClick: () -> Unit) {
    val description = stringResource(R.string.shutter)
    Box(
        Modifier.size(84.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 5.dp.toPx()
            drawCircle(
                Color.White.copy(alpha = 0.35f),
                radius = size.minDimension / 2 - stroke / 2,
                style = Stroke(stroke),
            )
            if (progress > 0f) {
                drawArc(
                    TEAL_EDGE,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size =
                        androidx.compose.ui.geometry.Size(
                            size.width - stroke,
                            size.height - stroke,
                        ),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        Box(
            Modifier.size(64.dp)
                .clip(CircleShape)
                .background(Color.White)
                .border(1.dp, Color.Black.copy(alpha = 0.1f), CircleShape)
        )
    }
}

/** The page found: a soft teal fill and the outline in #3FD1BF (spec/flow.md). */
@Composable
private fun PageOutline(outline: Outline) {
    Canvas(Modifier.fillMaxSize()) {
        val path =
            Path().apply {
                moveTo(outline[0].x, outline[0].y)
                outline.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
        drawPath(path, TEAL_EDGE.copy(alpha = 0.22f))
        drawPath(path, TEAL_EDGE, style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
    }
}

private val TEAL_EDGE = Color(0xFF3FD1BF)

/** How long "Taken" shows after a shot, in ms. */
private const val TAKEN_MS = 1200L

/** How long the page must be still for the shot, in ms (spec/flow.md: 1 s). */
private const val HOLD_MS = 1000L

/** How long the shot by itself waits for a sharp frame after the page was still, in ms. */
private const val SHARP_WAIT_MS = 2000L

/** Still: no corner moved more than this part of the diagonal since the last frame. */
private const val STILL = 0.012f

/** The largest move of a corner from [a] to [b], as a part of the outline's diagonal. */
private fun movement(a: Outline, b: Outline): Float {
    val diagonal = hypot(a[2].x - a[0].x, a[2].y - a[0].y).coerceAtLeast(1f)
    return a.indices.maxOf { hypot(a[it].x - b[it].x, a[it].y - b[it].y) } / diagonal
}

private fun smooth(previous: Outline, next: Outline): Outline =
    previous.indices.map { previous[it] * 0.5f + next[it] * 0.5f }

/**
 * Finds the page in each frame of the analysis, on the camera thread. The camera controller gives
 * the transform from the frame to the preview ([updateTransform]), so the outline is in the
 * preview's pixels. While [measure] is on, a frame with a page is also looked at for its sharpness
 * (spec/quality.md, at the size of the page in the frame): true if sharp, null if not looked at.
 */
private class LiveFinder(private val onResult: (Outline?, Boolean?) -> Unit) :
    ImageAnalysis.Analyzer {
    @Volatile var measure = false

    private var transform: Matrix? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    override fun getTargetCoordinateSystem() = ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED

    override fun updateTransform(matrix: Matrix?) {
        transform = matrix
    }

    override fun analyze(image: ImageProxy) {
        val matrix = transform
        var sharp: Boolean? = null
        val result = image.use {
            if (matrix == null) return@use null
            val plane = image.planes[0]
            val grey =
                Mat(
                    image.height,
                    image.width,
                    CvType.CV_8UC1,
                    plane.buffer,
                    plane.rowStride.toLong(),
                )
            val quad =
                try {
                    PageFinder.find(grey).also {
                        if (it != null && measure) sharp = isSharp(grey, it)
                    }
                } finally {
                    grey.release()
                }
            quad?.let {
                val points =
                    it.points
                        .flatMap { p -> listOf(p.x * image.width, p.y * image.height) }
                        .toFloatArray()
                matrix.mapPoints(points)
                order(List(4) { i -> Offset(points[i * 2], points[i * 2 + 1]) })
            }
        }
        main.post { onResult(result, sharp) }
    }

    /** True if the page [quad] in the frame [grey] is sharp by the measure of the pages. */
    private fun isSharp(grey: Mat, quad: at.stefl.quire.scan.Quad): Boolean {
        val page = PageRenderer.greyPage(grey, quad)
        val side = maxOf(page.width, page.height).coerceAtMost(PageQuality.SIDE)
        return PageQuality.sharpness(page.pixels, page.width, page.height, side) >=
            PageQuality.BLURRY
    }

    /** The corners in the order top left, top right, bottom right, bottom left of the screen. */
    private fun order(points: List<Offset>): Outline {
        val tl = points.minBy { it.x + it.y }
        val br = points.maxBy { it.x + it.y }
        val tr = points.minBy { it.y - it.x }
        val bl = points.maxBy { it.y - it.x }
        return listOf(tl, tr, br, bl)
    }
}
