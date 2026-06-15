'''package com.example.yolo_tflite_camera

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Text-to-Speech wrapper for announcing detected objects
 * Handles TTS initialization, queueing, and lifecycle management
 */
class VoiceAnnouncer(context: Context) {
    
    companion object {
        private const val TAG = "VoiceAnnouncer"
    }
    
    private var tts: TextToSpeech? = null
    private val isInitialized = AtomicBoolean(false)
    private val isSpeaking = AtomicBoolean(false)
    var onSpeakingStateChanged: (Boolean) -> Unit = {}

    // Queue for announcements when TTS is busy
    private val announcementQueue = ArrayDeque<String>()
    
    // Map labels to friendly announcement text
    private val labelToSpeech = mapOf(
        // Currency labels
        "5Egp" to "5 Egyptian Pounds",
        "10Egp" to "10 Egyptian Pounds",
        "20Egp" to "20 Egyptian Pounds",
        "50Egp" to "50 Egyptian Pounds",
        "100Egp" to "100 Egyptian Pounds",
        "200Egp" to "200 Egyptian Pounds",
        // Navigation labels
        "stairs" to "Stairs ahead",
        "Stairs" to "Stairs ahead",
        "door" to "Door detected",
        "Door" to "Door detected"
    )
    
    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale.US)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.e(TAG, "Language not supported, trying default")
                    tts?.setLanguage(Locale.getDefault())
                }
                
                // Set speech rate (slightly faster for responsiveness)
                tts?.setSpeechRate(1.1f)
                
                // Set up utterance listener to track speaking state
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        isSpeaking.set(true)
                        onSpeakingStateChanged(true)
                    }
                    
                    override fun onDone(utteranceId: String?) {
                        isSpeaking.set(false)
                        onSpeakingStateChanged(false)
                        // Process next item in queue
                        processQueue()
                    }
                    
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        isSpeaking.set(false)
                        onSpeakingStateChanged(false)
                        Log.e(TAG, "TTS error for utterance: $utteranceId")
                        processQueue()
                    }
                    
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        isSpeaking.set(false)
                        onSpeakingStateChanged(false)
                        Log.e(TAG, "TTS error for utterance: $utteranceId, code: $errorCode")
                        processQueue()
                    }
                })
                
                isInitialized.set(true)
                Log.d(TAG, "TTS initialized successfully")
                
                // Process any queued announcements
                processQueue()
            } else {
                Log.e(TAG, "TTS initialization failed with status: $status")
            }
        }
    }
    
    /**
     * Announce a set of detected labels
     * @param labels Set of label strings to announce
     */
    fun announce(labels: Set<String>) {
        if (labels.isEmpty()) return
        
        for (label in labels) {
            val speechText = labelToSpeech[label] ?: "$label detected"
            queueAnnouncement(speechText)
        }
    }
    
    /**
     * Announce a single label
     * @param label The label to announce
     */
    fun announceLabel(label: String) {
        val speechText = labelToSpeech[label] ?: "$label detected"
        queueAnnouncement(speechText)
    }
    
    /**
     * Announce the active detection mode
     * Used when switching modes or at app startup
     * @param modelConfig The current model configuration
     */
    fun announceMode(modelConfig: ModelConfig) {
        val modeText = when (modelConfig) {
            is ModelConfig.CurrencyDetection -> "Currency Detection mode active"
            is ModelConfig.NavigationAssist -> "Navigation Assist mode active"
        }
        // Stop any current speech and announce mode immediately
        stop()
        speakImmediately(modeText)
    }
    
    /**
     * Speak text immediately, interrupting any current speech
     * Used for high-priority announcements like mode changes
     */
    fun speakImmediately(text: String) {
        if (!isInitialized.get()) {
            Log.w(TAG, "TTS not initialized, cannot speak: $text")
            // Queue it for when TTS is ready
            queueAnnouncement(text)
            return
        }
        
        val utteranceId = "immediate_${System.currentTimeMillis()}"
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        Log.d(TAG, "Speaking immediately: $text")
    }
    
    /**
     * Queue an announcement
     */
    private fun queueAnnouncement(text: String) {
        synchronized(announcementQueue) {
            // Avoid duplicate announcements in queue
            if (text !in announcementQueue) {
                announcementQueue.addLast(text)
                Log.d(TAG, "Queued announcement: $text (queue size: ${announcementQueue.size})")
            }
        }
        
        // Try to process immediately if not speaking
        if (!isSpeaking.get()) {
            processQueue()
        }
    }
    
    /**
     * Process the announcement queue
     */
    private fun processQueue() {
        if (!isInitialized.get()) return
        if (isSpeaking.get()) return
        
        val textToSpeak: String?
        synchronized(announcementQueue) {
            textToSpeak = announcementQueue.removeFirstOrNull()
        }
        
        if (textToSpeak != null) {
            speak(textToSpeak)
        }
    }
    
    /**
     * Speak the given text
     */
    fun speak(text: String) {
        if (!isInitialized.get()) {
            Log.w(TAG, "TTS not initialized, cannot speak: $text")
            return
        }
        
        val utteranceId = "announce_${System.currentTimeMillis()}"
        val result = tts?.speak(text, TextToSpeech.QUEUE_ADD, null, utteranceId)
        
        if (result != TextToSpeech.SUCCESS) {
            Log.e(TAG, "Failed to speak: $text, result: $result")
            isSpeaking.set(false)
            onSpeakingStateChanged(false)
        }
    }
    
    /**
     * Stop current speech and clear queue
     */
    fun stop() {
        tts?.stop()
        synchronized(announcementQueue) {
            announcementQueue.clear()
        }
        isSpeaking.set(false)
        onSpeakingStateChanged(false)
    }
    
    /**
     * Check if TTS is currently speaking
     */
    fun isSpeaking(): Boolean = isSpeaking.get()
    
    /**
     * Check if TTS is initialized and ready
     */
    fun isReady(): Boolean = isInitialized.get()
    
    /**
     * Shutdown TTS engine and release resources
     */
    fun shutdown() {
        Log.d(TAG, "Shutting down TTS")
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized.set(false)
        isSpeaking.set(false)
        onSpeakingStateChanged(false)
        synchronized(announcementQueue) {
            announcementQueue.clear()
        }
    }
}
''