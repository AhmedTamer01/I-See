package com.example.yolo_tflite_camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Log
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.support.common.FileUtil
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/**
 * YOLO Object Detector for real-time inference
 * Handles model loading, inference, and post-processing
 * Supports multiple models via ModelConfig
 * Thread-safe for use with camera analyzer
 */
class ObjectDetector(
    private val context: Context,
    private val modelConfig: ModelConfig = ModelConfig.getDefault()
) {
    
    // Thread-safety: volatile ensures visibility across threads
    @Volatile
    private var interpreter: Interpreter? = null
    
    @Volatile
    private var labels: List<String> = emptyList()
    
    // Lock object for synchronization
    private val lock = Any()
    
    // Model input/output specifications (will be determined dynamically)
    @Volatile
    private var inputSize = 640
    
    @Volatile
    private var outputShape: IntArray? = null
    
    @Volatile
    private var isTransposed = false // YOLOv8 uses transposed output
    
    // Detection thresholds
    private val confidenceThreshold = 0.25f // Lower threshold for testing
    private val iouThreshold = 0.45f
    
    companion object {
        private const val TAG = "ObjectDetector"
    }
    
    init {
        loadModel()
    }
    
    /**
     * Check if detector is ready for inference
     * Thread-safe check before calling detect()
     */
    fun isReady(): Boolean = interpreter != null && outputShape != null && labels.isNotEmpty()
    
    /**
     * Load model and labels based on current ModelConfig
     */
    private fun loadModel() {
        // Load labels from assets
        labels = FileUtil.loadLabels(context, modelConfig.labelsPath)
        Log.d(TAG, "Loaded ${labels.size} labels for ${modelConfig.displayName}: $labels")
        
        // Load TFLite model
        try {
            val modelBuffer = FileUtil.loadMappedFile(context, modelConfig.modelPath)
            val options = Interpreter.Options().apply {
                setNumThreads(4)
                setUseNNAPI(false)
            }
            interpreter = Interpreter(modelBuffer, options)
            
            // Get model input/output details
            val inputShape = interpreter?.getInputTensor(0)?.shape()
            outputShape = interpreter?.getOutputTensor(0)?.shape()
            
            // Determine input size
            if (inputShape != null && inputShape.size >= 3) {
                inputSize = inputShape[1] // Assuming [1, height, width, channels]
            }
            
            // Check if output is transposed (YOLOv8 format)
            if (outputShape != null && outputShape!!.size >= 3) {
                val dim1 = outputShape!![1]
                val dim2 = outputShape!![2]
                // YOLOv8: [1, 84, 8400] vs YOLOv5: [1, 25200, 85]
                isTransposed = dim1 < 100 && dim2 > 1000
            }
            
            Log.d(TAG, "Model loaded: ${modelConfig.displayName}")
            Log.d(TAG, "Model path: ${modelConfig.modelPath}")
            Log.d(TAG, "Input shape: ${inputShape?.contentToString()}")
            Log.d(TAG, "Output shape: ${outputShape?.contentToString()}")
            Log.d(TAG, "Input size: $inputSize")
            Log.d(TAG, "Is transposed: $isTransposed")
        } catch (e: Exception) {
            Log.e(TAG, "Error loading model: ${modelConfig.modelPath}", e)
            e.printStackTrace()
        }
    }
    
    /**
     * Get current model configuration
     */
    fun getModelConfig(): ModelConfig = modelConfig
    
    /**
     * Detect objects in a bitmap image
     * Thread-safe: synchronized to prevent race conditions during model switching
     * @param bitmap Input image
     * @return List of Detection objects
     */
    fun detect(bitmap: Bitmap): List<Detection> {
        // Quick check before acquiring lock
        if (!isReady()) {
            return emptyList()
        }
        
        return synchronized(lock) {
            // Double-check after acquiring lock
            val currentInterpreter = interpreter
            val currentOutputShape = outputShape
            
            if (currentInterpreter == null || currentOutputShape == null) {
                Log.e(TAG, "Interpreter or output shape is null")
                return@synchronized emptyList()
            }
            
            try {
                // Preprocess image
                val inputBitmap = Bitmap.createScaledBitmap(bitmap, inputSize, inputSize, true)
                val inputBuffer = bitmapToByteBuffer(inputBitmap)
                
                // Prepare output buffer based on actual shape
                val dim1 = currentOutputShape[1]
                val dim2 = currentOutputShape[2]
                val outputArray = Array(1) { Array(dim1) { FloatArray(dim2) } }
                
                // Run inference
                currentInterpreter.run(inputBuffer, outputArray)
                
                // Log some sample output values for debugging (reduced frequency)
                if (outputArray[0].isNotEmpty() && outputArray[0][0].isNotEmpty()) {
                    Log.d(TAG, "First detection raw: ${outputArray[0][0].take(10).joinToString()}")
                }
                
                // Post-process results
                val detections = if (isTransposed) {
                    postProcessTransposed(outputArray[0], bitmap.width, bitmap.height)
                } else {
                    postProcess(outputArray[0], bitmap.width, bitmap.height)
                }
                
                Log.d(TAG, "Detections found: ${detections.size}")
                detections
            } catch (e: Exception) {
                Log.e(TAG, "Error during detection", e)
                e.printStackTrace()
                emptyList()
            }
        }
    }
    
    /**
     * Convert bitmap to ByteBuffer for model input
     */
    private fun bitmapToByteBuffer(bitmap: Bitmap): ByteBuffer {
        val byteBuffer = ByteBuffer.allocateDirect(4 * inputSize * inputSize * 3)
        byteBuffer.order(ByteOrder.nativeOrder())
        
        val intValues = IntArray(inputSize * inputSize)
        bitmap.getPixels(intValues, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        
        var pixel = 0
        for (i in 0 until inputSize) {
            for (j in 0 until inputSize) {
                val value = intValues[pixel++]
                // Normalize to [0, 1] range
                byteBuffer.putFloat(((value shr 16) and 0xFF) / 255.0f)
                byteBuffer.putFloat(((value shr 8) and 0xFF) / 255.0f)
                byteBuffer.putFloat((value and 0xFF) / 255.0f)
            }
        }
        
        return byteBuffer
    }
    
    /**
     * Post-process model output for YOLOv5 format [1, N, 4+1+classes]
     * Format: [x_center, y_center, width, height, confidence, class_probs...]
     */
    private fun postProcess(output: Array<FloatArray>, imageWidth: Int, imageHeight: Int): List<Detection> {
        val detections = mutableListOf<Detection>()
        var maxConf = 0f
        var detectedCount = 0
        
        for (i in output.indices) {
            val detection = output[i]
            if (detection.size < 5 + labels.size) continue
            
            // YOLO output format: [x_center, y_center, width, height, confidence, class_probs...]
            val confidence = detection[4]
            maxConf = max(maxConf, confidence)
            
            if (confidence > confidenceThreshold) {
                detectedCount++
                
                // Find class with highest probability
                var maxClassScore = 0f
                var classIndex = 0
                
                for (j in 5 until min(detection.size, 5 + labels.size)) {
                    if (detection[j] > maxClassScore) {
                        maxClassScore = detection[j]
                        classIndex = j - 5
                    }
                }
                
                val finalScore = confidence * maxClassScore
                
                if (finalScore > confidenceThreshold && classIndex < labels.size) {
                    // Coordinates are already normalized [0-1] or need normalization
                    var xCenter = detection[0]
                    var yCenter = detection[1]
                    var width = detection[2]
                    var height = detection[3]
                    
                    // Check if coordinates are in pixel space (> 1)
                    if (xCenter > 1 || yCenter > 1 || width > 1 || height > 1) {
                        xCenter /= inputSize
                        yCenter /= inputSize
                        width /= inputSize
                        height /= inputSize
                    }
                    
                    val left = max(0f, xCenter - width / 2)
                    val top = max(0f, yCenter - height / 2)
                    val right = min(1f, xCenter + width / 2)
                    val bottom = min(1f, yCenter + height / 2)
                    
                    val boundingBox = RectF(left, top, right, bottom)
                    
                    detections.add(
                        Detection(
                            boundingBox = boundingBox,
                            confidence = finalScore,
                            label = labels[classIndex]
                        )
                    )
                }
            }
        }
        
        Log.d(TAG, "Max confidence: $maxConf, Above threshold: $detectedCount, Final detections: ${detections.size}")
        
        // Apply Non-Maximum Suppression
        return applyNMS(detections)
    }
    
    /**
     * Post-process model output for YOLOv8 format [1, 4+classes, N]
     * Format transposed: each row is [x_center, y_center, width, height, class1, class2, ...]
     */
    private fun postProcessTransposed(output: Array<FloatArray>, imageWidth: Int, imageHeight: Int): List<Detection> {
        val detections = mutableListOf<Detection>()
        val numPredictions = output[0].size
        val numClasses = output.size - 4
        
        Log.d(TAG, "Transposed format: $numClasses classes, $numPredictions predictions")
        
        var maxScore = 0f
        var detectedCount = 0
        
        for (i in 0 until numPredictions) {
            // Get coordinates
            val xCenter = output[0][i]
            val yCenter = output[1][i]
            val width = output[2][i]
            val height = output[3][i]
            
            // Find class with highest score
            var maxClassScore = 0f
            var classIndex = 0
            
            for (c in 0 until min(numClasses, labels.size)) {
                val score = output[4 + c][i]
                if (score > maxClassScore) {
                    maxClassScore = score
                    classIndex = c
                }
            }
            
            maxScore = max(maxScore, maxClassScore)
            
            if (maxClassScore > confidenceThreshold) {
                detectedCount++
                
                // Normalize coordinates if needed
                var normX = xCenter
                var normY = yCenter
                var normW = width
                var normH = height
                
                if (normX > 1 || normY > 1 || normW > 1 || normH > 1) {
                    normX /= inputSize
                    normY /= inputSize
                    normW /= inputSize
                    normH /= inputSize
                }
                
                val left = max(0f, normX - normW / 2)
                val top = max(0f, normY - normH / 2)
                val right = min(1f, normX + normW / 2)
                val bottom = min(1f, normY + normH / 2)
                
                val boundingBox = RectF(left, top, right, bottom)
                
                detections.add(
                    Detection(
                        boundingBox = boundingBox,
                        confidence = maxClassScore,
                        label = labels[classIndex]
                    )
                )
            }
        }
        
        Log.d(TAG, "Max score: $maxScore, Above threshold: $detectedCount, Final detections: ${detections.size}")
        
        return applyNMS(detections)
    }
    
    /**
     * Apply Non-Maximum Suppression to filter overlapping detections
     */
    private fun applyNMS(detections: List<Detection>): List<Detection> {
        if (detections.isEmpty()) return emptyList()
        
        // Sort by confidence descending
        val sortedDetections = detections.sortedByDescending { it.confidence }
        val selectedDetections = mutableListOf<Detection>()
        
        for (detection in sortedDetections) {
            var shouldSelect = true
            
            for (selectedDetection in selectedDetections) {
                // Check if same class
                if (detection.label == selectedDetection.label) {
                    val iou = calculateIoU(detection.boundingBox, selectedDetection.boundingBox)
                    if (iou > iouThreshold) {
                        shouldSelect = false
                        break
                    }
                }
            }
            
            if (shouldSelect) {
                selectedDetections.add(detection)
            }
        }
        
        return selectedDetections
    }
    
    /**
     * Calculate Intersection over Union (IoU) between two bounding boxes
     */
    private fun calculateIoU(box1: RectF, box2: RectF): Float {
        val intersectionLeft = max(box1.left, box2.left)
        val intersectionTop = max(box1.top, box2.top)
        val intersectionRight = min(box1.right, box2.right)
        val intersectionBottom = min(box1.bottom, box2.bottom)
        
        if (intersectionLeft >= intersectionRight || intersectionTop >= intersectionBottom) {
            return 0f
        }
        
        val intersectionArea = (intersectionRight - intersectionLeft) * (intersectionBottom - intersectionTop)
        val box1Area = (box1.right - box1.left) * (box1.bottom - box1.top)
        val box2Area = (box2.right - box2.left) * (box2.bottom - box2.top)
        
        val unionArea = box1Area + box2Area - intersectionArea
        
        return if (unionArea > 0) intersectionArea / unionArea else 0f
    }
    
    /**
     * Close the interpreter and release resources
     * Thread-safe: synchronized to prevent closing while detection is in progress
     */
    fun close() {
        synchronized(lock) {
            Log.d(TAG, "Closing detector for: ${modelConfig.displayName}")
            interpreter?.close()
            interpreter = null
            outputShape = null
        }
    }
}

