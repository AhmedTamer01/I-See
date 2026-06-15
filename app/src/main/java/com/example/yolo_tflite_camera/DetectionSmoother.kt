package com.example.yolo_tflite_camera

import android.util.Log

/**
 * Smooths detection results across multiple frames to filter out false positives
 * and determine when to announce detected objects.
 * 
 * @param frameBufferSize Number of frames to track (default 5)
 * @param minOccurrences Minimum times an object must appear in buffer to announce (default 3)
 * @param confidenceThreshold Minimum confidence to consider a detection valid (default 0.5)
 * @param announcementCooldownMs Time to wait before re-announcing same object (default 3000ms)
 */
class DetectionSmoother(
    private val frameBufferSize: Int = 5,
    private val minOccurrences: Int = 3,
    private val confidenceThreshold: Float = 0.5f,
    private val announcementCooldownMs: Long = 3000
) {
    companion object {
        private const val TAG = "DetectionSmoother"
    }
    
    // Circular buffer to store detection labels from recent frames
    private val frameBuffer = ArrayDeque<Set<String>>(frameBufferSize)
    
    // Track when each label was last announced to implement cooldown
    private val lastAnnouncementTime = mutableMapOf<String, Long>()
    
    // Track currently "active" objects (those that have been announced and are still visible)
    private val activeObjects = mutableSetOf<String>()
    
    /**
     * Process a new frame of detections and return labels that should be announced.
     * 
     * @param detections List of detections from current frame
     * @return Set of labels that should be announced (passed smoothing filter)
     */
    fun processFrame(detections: List<Detection>): Set<String> {
        val currentTime = System.currentTimeMillis()
        
        // Filter detections by confidence threshold and extract labels
        val validLabels = detections
            .filter { it.confidence >= confidenceThreshold }
            .map { it.label }
            .toSet()
        
        // Add current frame to buffer
        frameBuffer.addLast(validLabels)
        
        // Keep buffer size limited
        while (frameBuffer.size > frameBufferSize) {
            frameBuffer.removeFirst()
        }
        
        // Count occurrences of each label across all frames in buffer
        val labelCounts = mutableMapOf<String, Int>()
        for (frame in frameBuffer) {
            for (label in frame) {
                labelCounts[label] = (labelCounts[label] ?: 0) + 1
            }
        }
        
        // Find labels that meet the minimum occurrence threshold
        val stableLabels = labelCounts
            .filter { it.value >= minOccurrences }
            .keys
        
        // Determine which labels should be announced (new stable detections)
        val toAnnounce = mutableSetOf<String>()
        
        for (label in stableLabels) {
            val lastAnnounced = lastAnnouncementTime[label] ?: 0L
            val timeSinceAnnouncement = currentTime - lastAnnounced
            
            // Announce if:
            // 1. Never announced before, OR
            // 2. Was not in active objects (object left and came back), OR
            // 3. Cooldown has passed
            if (label !in activeObjects || timeSinceAnnouncement >= announcementCooldownMs) {
                toAnnounce.add(label)
                lastAnnouncementTime[label] = currentTime
                Log.d(TAG, "Announcing: $label (count: ${labelCounts[label]}, timeSince: ${timeSinceAnnouncement}ms)")
            }
        }
        
        // Update active objects
        activeObjects.clear()
        activeObjects.addAll(stableLabels)
        
        return toAnnounce
    }
    
    /**
     * Get the current stable detections (objects appearing in 3+ of last 5 frames)
     */
    fun getStableDetections(): Set<String> {
        val labelCounts = mutableMapOf<String, Int>()
        for (frame in frameBuffer) {
            for (label in frame) {
                labelCounts[label] = (labelCounts[label] ?: 0) + 1
            }
        }
        
        return labelCounts
            .filter { it.value >= minOccurrences }
            .keys
    }
    
    /**
     * Clear all tracking data (useful when switching models)
     */
    fun reset() {
        frameBuffer.clear()
        lastAnnouncementTime.clear()
        activeObjects.clear()
        Log.d(TAG, "Detection smoother reset")
    }
    
    /**
     * Get detection statistics for debugging
     */
    fun getStats(): Map<String, Int> {
        val labelCounts = mutableMapOf<String, Int>()
        for (frame in frameBuffer) {
            for (label in frame) {
                labelCounts[label] = (labelCounts[label] ?: 0) + 1
            }
        }
        return labelCounts
    }
}

