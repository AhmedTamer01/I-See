package com.example.yolo_tflite_camera

/**
 * Configuration for different YOLO detection models
 * Each model has its own TFLite file and labels
 */
sealed class ModelConfig(
    val displayName: String,
    val modelPath: String,
    val labelsPath: String,
    val description: String
) {
    /**
     * Egyptian Currency Detection Model
     * Detects: 5Egp, 10Egp, 20Egp, 50Egp, 100Egp, 200Egp
     */
    object CurrencyDetection : ModelConfig(
        displayName = "Currency Detection",
        modelPath = "currency_model.tflite",
        labelsPath = "currency_labels.txt",
        description = "Detects Egyptian Pound notes (5, 10, 20, 50, 100, 200 EGP)"
    )
    
    /**
     * Navigation Assistance Model
     * Detects: stairs, Door
     */
    object NavigationAssist : ModelConfig(
        displayName = "Navigation Assist",
        modelPath = "navigation_model.tflite",
        labelsPath = "navigation_labels.txt",
        description = "Detects obstacles like stairs and doors"
    )

    companion object {
        private val allModels = listOf(
            CurrencyDetection,
            NavigationAssist
        )
        
        /**
         * Get all available detection models
         */
        fun getAllModels(): List<ModelConfig> = allModels
        
        /**
         * Get default model
         */
        fun getDefault(): ModelConfig = CurrencyDetection
        
        /**
         * Get the next model in the list (cycles back to first)
         * Used for swipe left gesture
         */
        fun getNextModel(current: ModelConfig): ModelConfig {
            val currentIndex = allModels.indexOf(current)
            val nextIndex = (currentIndex + 1) % allModels.size
            return allModels[nextIndex]
        }
        
        /**
         * Get the previous model in the list (cycles to last)
         * Used for swipe right gesture
         */
        fun getPreviousModel(current: ModelConfig): ModelConfig {
            val currentIndex = allModels.indexOf(current)
            val prevIndex = if (currentIndex <= 0) allModels.size - 1 else currentIndex - 1
            return allModels[prevIndex]
        }
    }
}
