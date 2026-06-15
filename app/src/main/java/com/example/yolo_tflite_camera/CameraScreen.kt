package com.example.yolo_tflite_camera

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.Image
import android.util.Log
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Main screen that handles model switching and displays the appropriate UI.
 */
@Composable
fun CameraScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var currentModel by remember { mutableStateOf<ModelConfig>(ModelConfig.getDefault()) }
    var showModelSelector by remember { mutableStateOf(false) }

    val voiceAnnouncer = remember { VoiceAnnouncer(context) }
    var isFirstLaunch by remember { mutableStateOf(true) }

    val density = LocalDensity.current
    val swipeThreshold = with(density) { 100.dp.toPx() }
    var totalDragAmount by remember { mutableFloatStateOf(0f) }

    // Announce model changes
    LaunchedEffect(currentModel) {
        voiceAnnouncer.stop()
        if (isFirstLaunch) {
            kotlinx.coroutines.delay(500)
            isFirstLaunch = false
        }
        voiceAnnouncer.announceMode(currentModel)
    }

    DisposableEffect(Unit) {
        onDispose { voiceAnnouncer.shutdown() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { totalDragAmount = 0f },
                    onDragEnd = {
                        if (abs(totalDragAmount) >= swipeThreshold) {
                            val newModel = if (totalDragAmount < 0) {
                                ModelConfig.getNextModel(currentModel)
                            } else {
                                ModelConfig.getPreviousModel(currentModel)
                            }
                            if (newModel != currentModel) {
                                currentModel = newModel
                            }
                        }
                        totalDragAmount = 0f
                    },
                    onHorizontalDrag = { _, dragAmount -> totalDragAmount += dragAmount }
                )
            }
    ) {
        ObjectDetectionScreen(
            currentModel = currentModel,
            voiceAnnouncer = voiceAnnouncer
        )

        // Common UI elements
        FloatingActionButton(
            onClick = { showModelSelector = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ) {
            Icon(Icons.Default.Settings, "Change Model")
        }

        if (showModelSelector) {
            ModelSelectorDialog(
                currentModel = currentModel,
                onModelSelected = { model ->
                    currentModel = model
                    showModelSelector = false
                },
                onDismiss = { showModelSelector = false }
            )
        }
    }
}

/**
 * Composable for the Object Detection feature.
 */
@Composable
fun ObjectDetectionScreen(
    currentModel: ModelConfig,
    voiceAnnouncer: VoiceAnnouncer
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var detections by remember { mutableStateOf<List<Detection>>(emptyList()) }
    var detector by remember { mutableStateOf<ObjectDetector?>(null) }
    val detectionSmoother = remember { DetectionSmoother() }
    var stableDetections by remember { mutableStateOf<Set<String>>(emptySet()) }

    val currentDetector by rememberUpdatedState(detector)
    val currentSmoother by rememberUpdatedState(detectionSmoother)
    val currentAnnouncer by rememberUpdatedState(voiceAnnouncer)

    LaunchedEffect(currentModel) {
        Log.d("ObjectDetectionScreen", "Initializing model: ${currentModel.displayName}")
        detector?.close()
        detectionSmoother.reset()
        detector = ObjectDetector(context, currentModel)
        detections = emptyList()
        stableDetections = emptySet()
    }

    DisposableEffect(Unit) {
        onDispose { detector?.close() }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    val executor = Executors.newSingleThreadExecutor()

                    cameraProviderFuture.addListener({
                        val cameraProvider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also { it.setSurfaceProvider(surfaceProvider) }
                        val imageAnalyzer = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also {
                                it.setAnalyzer(executor) { imageProxy ->
                                    val det = currentDetector
                                    if (det != null && det.isReady()) {
                                        processImage(imageProxy, det) { newDetections ->
                                            detections = newDetections
                                            val toAnnounce = currentSmoother.processFrame(newDetections)
                                            stableDetections = currentSmoother.getStableDetections()
                                            if (toAnnounce.isNotEmpty() && currentAnnouncer.isReady()) {
                                                currentAnnouncer.announce(toAnnounce)
                                            }
                                        }
                                    } else {
                                        imageProxy.close()
                                    }
                                }
                            }

                        try {
                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(
                                lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageAnalyzer
                            )
                        } catch (e: Exception) {
                            Log.e("CameraScreen", "Camera binding failed", e)
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        DetectionOverlay(detections, Modifier.fillMaxSize())

        // Info overlay
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(16.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                .padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(currentModel.displayName, color = Color.White, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(8.dp))
                Text(if (voiceAnnouncer.isReady()) "🔊" else "🔇", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(4.dp))

            if (detector?.isReady() != true) {
                Text("Loading model...", color = Color.Yellow, style = MaterialTheme.typography.bodyMedium)
            } else {
                if (stableDetections.isNotEmpty()) {
                    Text("Confirmed: ${stableDetections.size}", color = Color.Green, style = MaterialTheme.typography.bodyLarge)
                    stableDetections.forEach { label ->
                        val confidence = detections.find { it.label == label }?.confidence?.times(100)?.toInt() ?: 0
                        Text("$label: $confidence%", color = Color.Green, style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    Text("Scanning...", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
                if (detections.isNotEmpty() && stableDetections.isEmpty()) {
                    Text("(${detections.size} pending)", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("← Swipe to switch modes →", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        }
    }
}


@Composable
fun ModelSelectorDialog(
    currentModel: ModelConfig,
    onModelSelected: (ModelConfig) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Model", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column {
                ModelConfig.getAllModels().forEach { model ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onModelSelected(model) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = model == currentModel, onClick = { onModelSelected(model) })
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(model.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(model.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (model != ModelConfig.getAllModels().last()) {
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun processImage(
    imageProxy: ImageProxy,
    detector: ObjectDetector,
    onDetections: (List<Detection>) -> Unit
) {
    try {
        val bitmap = imageProxy.toBitmap() ?: return
        val rotatedBitmap = rotateBitmap(bitmap, imageProxy.imageInfo.rotationDegrees)
        val detections = detector.detect(rotatedBitmap)
        onDetections(detections)
        bitmap.recycle()
        if (rotatedBitmap != bitmap) rotatedBitmap.recycle()
    } catch (e: Exception) {
        Log.e("CameraScreen", "Error processing image", e)
    } finally {
        imageProxy.close()
    }
}

private fun ImageProxy.toBitmap(): Bitmap? {
    return try {
        val yBuffer = planes[0].buffer
        val uBuffer = planes[1].buffer
        val vBuffer = planes[2].buffer

        val ySize = yBuffer.remaining()
        val uSize = uBuffer.remaining()
        val vSize = vBuffer.remaining()

        val nv21 = ByteArray(ySize + uSize + vSize)

        // U and V are swapped
        yBuffer.get(nv21, 0, ySize)
        vBuffer.get(nv21, ySize, vSize)
        uBuffer.get(nv21, ySize + vSize, uSize)

        val yuvImage = android.graphics.YuvImage(
            nv21,
            android.graphics.ImageFormat.NV21,
            width,
            height,
            null
        )

        val out = java.io.ByteArrayOutputStream()
        yuvImage.compressToJpeg(
            android.graphics.Rect(0, 0, width, height),
            100,
            out
        )

        val imageBytes = out.toByteArray()
        android.graphics.BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
    } catch (e: Exception) {
        Log.e("CameraScreen", "Error converting ImageProxy to Bitmap", e)
        null
    }
}

private fun rotateBitmap(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
    if (rotationDegrees == 0) return bitmap
    val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

@Composable
fun DetectionOverlay(detections: List<Detection>, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        detections.forEach { detection ->
            val left = detection.boundingBox.left * size.width
            val top = detection.boundingBox.top * size.height
            val right = detection.boundingBox.right * size.width
            val bottom = detection.boundingBox.bottom * size.height

            drawRect(
                color = Color.Green,
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                style = Stroke(width = 4.dp.toPx())
            )

            val label = "${detection.label} ${(detection.confidence * 100).roundToInt()}%"
            val textPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 40f
                isFakeBoldText = true
            }
            drawContext.canvas.nativeCanvas.drawText(label, left + 8f, top + 40f, textPaint)
        }
    }
}
object NV21 {
    fun fromImage(image: Image): ByteArray {
        val yBuffer = image.planes[0].buffer
        val uBuffer = image.planes[1].buffer
        val vBuffer = image.planes[2].buffer

        val ySize = yBuffer.remaining()
        val uSize = uBuffer.remaining()
        val vSize = vBuffer.remaining()

        val nv21 = ByteArray(ySize + uSize + vSize)

        yBuffer.get(nv21, 0, ySize)
        vBuffer.get(nv21, ySize, vSize)
        uBuffer.get(nv21, ySize + vSize, uSize)

        return nv21
    }
}