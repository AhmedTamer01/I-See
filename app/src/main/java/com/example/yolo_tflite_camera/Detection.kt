package com.example.yolo_tflite_camera

import android.graphics.RectF

/**
 * Data class representing a single object detection result
 * 
 * @param boundingBox The rectangle coordinates of the detected object (normalized 0-1)
 * @param confidence The confidence score (0-1) of the detection
 * @param label The class label (e.g., "5Egp", "10Egp", etc.)
 */
data class Detection(
    val boundingBox: RectF,
    val confidence: Float,
    val label: String
)

