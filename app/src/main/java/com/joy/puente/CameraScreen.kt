package com.joy.puente

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** One OCR pass: image size (upright) plus each block's text and box. */
data class OcrFrame(val width: Int, val height: Int, val blocks: List<Pair<android.graphics.Rect, String>>)

private fun hasLetters(s: String) = s.count { it.isLetter() } >= 2

private fun ocrBlocks(t: com.google.mlkit.vision.text.Text) = t.textBlocks.mapNotNull { b ->
    val box = b.boundingBox ?: return@mapNotNull null
    val txt = b.lines.joinToString(" ") { it.text }
    if (hasLetters(txt)) box to txt else null
}

private class LiveAnalyzer(
    private val onFrame: (OcrFrame) -> Unit,
    private val captureRequested: AtomicBoolean,
    private val onCapture: (Bitmap) -> Unit,
) : ImageAnalysis.Analyzer {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private var last = 0L

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    override fun analyze(image: ImageProxy) {
        val rotation = image.imageInfo.rotationDegrees
        if (captureRequested.getAndSet(false)) {
            val bmp = image.toBitmap()
            image.close()
            val m = Matrix().apply { postRotate(rotation.toFloat()) }
            onCapture(Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true))
            return
        }
        val now = SystemClock.elapsedRealtime()
        val media = image.image
        if (now - last < 450 || media == null) { image.close(); return }
        last = now
        val upright = rotation % 180 != 0
        val w = if (upright) image.height else image.width
        val h = if (upright) image.width else image.height
        recognizer.process(InputImage.fromMediaImage(media, rotation))
            .addOnSuccessListener { onFrame(OcrFrame(w, h, ocrBlocks(it))) }
            .addOnFailureListener { Log.w("LiveAnalyzer", "OCR failed", it) }
            .addOnCompleteListener { image.close() }
    }

    fun close() = recognizer.close()
}

/** A frozen photo (from the camera or gallery) being translated block-by-block with the AI. */
private data class Still(val bitmap: Bitmap, val items: List<OverlayItem>, val working: Boolean)

@Composable
fun CameraScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) askPermission.launch(Manifest.permission.CAMERA) }

    val scope = rememberCoroutineScope()
    var still by remember { mutableStateOf<Still?>(null) }

    fun processStill(bmp: Bitmap) {
        still = Still(bmp, emptyList(), working = true)
        scope.launch {
            try {
                val text = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    .process(InputImage.fromBitmap(bmp, 0)).await()
                val blocks = ocrBlocks(text)
                if (blocks.isEmpty()) { still = Still(bmp, emptyList(), false); return@launch }
                val from = vm.smart.resolveSource(blocks.joinToString(" ") { it.second }, vm.direction)
                // 1) instant literal overlay, 2) polish each block with the on-device LLM, biggest first.
                var items = blocks.map { (box, s) -> OverlayItem(box, s, vm.smart.quick(s, from)) }
                still = Still(bmp, items, true)
                val order = items.indices.sortedByDescending { items[it].box.width() * items[it].box.height() }.take(20)
                if (vm.smart.pickRefiner(vm.enginePref) != null) {
                    for (i in order) {
                        val r = vm.smart.translate(items[i].source, from, vm.enginePref, vm.tone, vm.variant)
                        items = items.toMutableList().also { it[i] = it[i].copy(translation = r.natural, refined = r.engine != null) }
                        if (still?.bitmap === bmp) still = Still(bmp, items, true) else return@launch
                    }
                }
                if (still?.bitmap === bmp) still = Still(bmp, items, false)
            } catch (t: Throwable) {
                Log.w("CameraScreen", "Still translation failed", t)
                still = still?.copy(working = false)
            }
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                    val s = info.size
                    val f = maxOf(s.width, s.height) / 2048f
                    if (f > 1f) d.setTargetSize((s.width / f).toInt(), (s.height / f).toInt())
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }
            processStill(bmp)
        }
    }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        val s = still
        if (s != null) {
            StillView(s, vm, onBack = { still = null })
        } else if (granted) {
            LiveView(vm, onCapture = { processStill(it) })
        } else {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Camera access is needed for live translation.", color = Color.White)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { askPermission.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
            }
        }

        // Controls
        if (s == null) Row(
            Modifier.align(Alignment.TopCenter).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = RoundedCornerShape(20.dp), color = Color.Black.copy(alpha = 0.55f)) {
                Text(
                    vm.direction.label,
                    color = Color.White,
                    modifier = Modifier.clickable { vm.updateDirection(vm.direction.next()) }.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            Surface(shape = RoundedCornerShape(20.dp), color = Color.Black.copy(alpha = 0.55f)) {
                Text("Live · literal", color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }

        if (s == null && granted) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(36.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(onClick = {
                    pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }, modifier = Modifier.size(52.dp)) { Icon(Icons.Outlined.PhotoLibrary, "Pick photo") }
                Box(
                    Modifier.size(76.dp).clip(CircleShape).background(Color.White)
                        .clickable { captureFlag.set(true) },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Outlined.AutoAwesome, "Freeze and translate smartly", tint = Color.Black, modifier = Modifier.size(32.dp)) }
                Spacer(Modifier.size(52.dp))
            }
        }
    }
}

/** Shared between the shutter button and the analyzer thread. */
private val captureFlag = AtomicBoolean(false)

@Composable
private fun LiveView(vm: AppViewModel, onCapture: (Bitmap) -> Unit) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val frames = remember { MutableStateFlow<OcrFrame?>(null) }
    var overlay by remember { mutableStateOf<Pair<OcrFrame, List<OverlayItem>>?>(null) }
    val accent = MaterialTheme.colorScheme.primary
    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember {
        LiveAnalyzer(
            onFrame = { frames.value = it },
            captureRequested = captureFlag,
            onCapture = { bmp -> ContextCompat.getMainExecutor(ctx).execute { onCapture(bmp) } }
        )
    }

    // Translate each OCR frame; drop stale frames if translation falls behind.
    LaunchedEffect(Unit) {
        var lockedLang: Lang? = null
        frames.collectLatest { f ->
            if (f == null) return@collectLatest
            if (f.blocks.isEmpty()) { overlay = f to emptyList(); return@collectLatest }
            val from = when (vm.direction) {
                Direction.EN_TO_ES -> Lang.EN
                Direction.ES_TO_EN -> Lang.ES
                Direction.AUTO -> vm.offline.detect(f.blocks.joinToString(" ") { it.second }) ?: lockedLang ?: Lang.EN
            }
            lockedLang = from
            val items = f.blocks.map { (box, s) ->
                OverlayItem(box, s, runCatching { vm.smart.quick(s, from) }.getOrDefault(""))
            }
            overlay = f to items
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            analyzer.close()
            executor.shutdown()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                val view = PreviewView(c).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
                val providerFuture = ProcessCameraProvider.getInstance(c)
                providerFuture.addListener({
                    val provider = providerFuture.get()
                    val selector = ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
                    val preview = Preview.Builder().setResolutionSelector(selector).build()
                        .also { it.setSurfaceProvider(view.surfaceProvider) }
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(selector)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                        .build().also { it.setAnalyzer(executor, analyzer) }
                    try {
                        provider.unbindAll()
                        provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                    } catch (t: Throwable) {
                        Log.e("CameraScreen", "Camera bind failed", t)
                    }
                }, ContextCompat.getMainExecutor(c))
                view
            },
            onRelease = { ProcessCameraProvider.getInstance(it.context).get().unbindAll() }
        )
        overlay?.let { (f, items) ->
            TextOverlay(items, f.width, f.height, FitMode.FILL, Modifier.fillMaxSize(), accent)
        }
        Text(
            "Point at text. Tap ✨ to freeze and let the AI polish it.",
            color = Color.White,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 116.dp)
                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun StillView(s: Still, vm: AppViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    var showOriginal by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().clickable { showOriginal = !showOriginal }) {
            Image(s.bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            if (!showOriginal) {
                TextOverlay(s.items, s.bitmap.width, s.bitmap.height, FitMode.FIT, Modifier.fillMaxSize(), accent)
            }
            if (s.working) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.BottomCenter))
            }
        }
        Surface(Modifier.fillMaxWidth().heightIn(max = 300.dp), tonalElevation = 3.dp) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            s.working && s.items.isEmpty() -> "Reading text…"
                            s.working -> "Polishing ${s.items.count { it.refined }}/${s.items.size}…"
                            s.items.isEmpty() -> "No text found"
                            else -> "${s.items.size} text blocks · tap photo to compare"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Live")
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(s.items.sortedBy { it.box.top }) { item ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.translation, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(item.source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (item.refined) Icon(Icons.Outlined.AutoAwesome, "Polished", Modifier.size(16.dp), tint = accent)
                            IconButton(onClick = { copy(ctx, item.translation) }) { Icon(Icons.Outlined.ContentCopy, "Copy", Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        }
    }
}
