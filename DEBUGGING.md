# Debugging Guide - YOLO TFLite Model Detection Issues

## Quick Checks

If the model is not detecting anything, follow these steps to diagnose the issue:

### 1. Check Logcat Output

Run the app and filter logcat for `ObjectDetector` tag:

```
adb logcat -s ObjectDetector:D
```

You should see output like:
```
D/ObjectDetector: Loaded 6 labels: [5Egp, 10Egp, 20Egp, 50Egp, 100Egp, 200Egp]
D/ObjectDetector: Model loaded successfully
D/ObjectDetector: Input shape: [1, 640, 640, 3]
D/ObjectDetector: Output shape: [1, 25200, 11] or [1, 84, 8400]
D/ObjectDetector: Input size: 640
D/ObjectDetector: Is transposed: false or true
```

### 2. Analyze Model Output Shape

The output shape tells us the model format:

**YOLOv5 Format:** `[1, N, 4+1+classes]` 
- Example: `[1, 25200, 11]` means 25200 predictions with 11 values each
- Values: [x, y, w, h, confidence, class1, class2, class3, class4, class5, class6]

**YOLOv8 Format:** `[1, 4+classes, N]` (transposed)
- Example: `[1, 10, 8400]` means 10 channels (4 coords + 6 classes) and 8400 predictions
- The code automatically detects this and uses the correct parser

### 3. Check Detection Logs

When processing frames, you should see:
```
D/ObjectDetector: First detection raw: [x, y, w, h, conf, ...]
D/ObjectDetector: Max confidence: 0.85
D/ObjectDetector: Above threshold: 12, Final detections: 3
D/ObjectDetector: Detections found: 3
```

**If Max confidence is very low (< 0.1):**
- The model might be getting incorrect input format
- Try adjusting the confidence threshold (currently 0.25)

**If Above threshold > 0 but Final detections = 0:**
- NMS (Non-Maximum Suppression) is filtering them out
- Bounding box coordinates might be incorrect

### 4. Common Issues and Fixes

#### Issue: Max confidence always near 0
**Possible causes:**
- Input image normalization is wrong
- Model expects different input format (BGR vs RGB)
- Input size mismatch

**Fix:** Check if the model was trained with:
- Normalization range [0, 1] (current) or [-1, 1] or [0, 255]
- RGB (current) or BGR color order

#### Issue: Output shape mismatch
**Symptoms:** App crashes or no detections
**Fix:** The code now auto-detects output shape. If it still fails, the model format might be non-standard.

#### Issue: Wrong bounding box coordinates
**Symptoms:** Boxes appear in wrong locations
**Fix:** The coordinates might be:
- Already normalized [0-1] - current assumption
- In pixel space [0-640] - code handles this
- In different format (x1,y1,x2,y2 instead of xywh)

### 5. Adjust Detection Threshold

In `ObjectDetector.kt`, try lowering the threshold:

```kotlin
private val confidenceThreshold = 0.1f  // Try lower values
```

### 6. Test with Known Image

Instead of live camera, test with a known image:
1. Add a test image to assets
2. Load it in `detect()` method
3. Check if detections work with static image

### 7. Verify Model Training

Check your model training configuration:
- **Classes:** Should be exactly 6 (5Egp, 10Egp, 20Egp, 50Egp, 100Egp, 200Egp)
- **Input size:** Should be 640x640
- **Export format:** TFLite with correct metadata
- **Quantization:** INT8 quantized models need different preprocessing

### 8. Model Export Issues

If you exported the model yourself, ensure:

```python
# YOLOv5 export example
python export.py --weights best.pt --include tflite --img 640

# YOLOv8 export example
yolo export model=best.pt format=tflite imgsz=640
```

### 9. Check Camera Feed

Verify the camera is working:
- Look for "CameraScreen" logs
- Check if camera permission is granted
- Ensure device has a working rear camera

### 10. Manual Model Testing

Use Python to test the model separately:

```python
import tensorflow as tf
import numpy as np
from PIL import Image

# Load model
interpreter = tf.lite.Interpreter(model_path="model.tflite")
interpreter.allocate_tensors()

# Get input/output details
input_details = interpreter.get_input_details()
output_details = interpreter.get_output_details()

print("Input shape:", input_details[0]['shape'])
print("Output shape:", output_details[0]['shape'])

# Load and preprocess test image
img = Image.open("test_currency.jpg").resize((640, 640))
img_array = np.array(img).astype(np.float32) / 255.0
img_array = np.expand_dims(img_array, axis=0)

# Run inference
interpreter.set_tensor(input_details[0]['index'], img_array)
interpreter.invoke()
output = interpreter.get_tensor(output_details[0]['index'])

print("Output shape:", output.shape)
print("Max confidence:", output[0, :, 4].max() if output.shape[2] > 4 else "Check format")
```

## Need Help?

If none of these solve the issue:
1. Share the logcat output
2. Share the model's input/output shapes
3. Describe how the model was trained and exported
4. Test if the model works with the original training framework

