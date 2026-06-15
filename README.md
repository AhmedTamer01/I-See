# I See: AI-Powered Vision Assistance App 👁️📱

A real-time, completely offline Android application engineered as the final graduation project for the Samsung Innovation Campus (SIC). The app serves as a digital assistant for the visually impaired, enabling them to independently navigate physical environments and handle complex tasks such as financial transactions.

## 🚀 Project Overview & Problem Statement

Visually impaired individuals face massive hurdles in daily routines—from avoiding unexpected physical hazards to verifying the denomination of currency during a cash transaction. Existing solutions often require an active internet connection (introducing dangerous latency) or are fragmented across multiple apps.

**"I See"** solves this by unifying Computer Vision, Object Detection, and Optical Character Recognition (OCR) into a single, high-performance Android application. By running quantized Deep Learning models directly on the smartphone hardware (via TensorFlow Lite), the app processes camera frames in real-time, extracting critical environmental data and providing immediate Text-to-Speech (TTS) auditory feedback.

## ⚙️ Core Modules & Architecture

### 1. Real-Time Currency Detection (YOLOv8 & YOLOv5)
The financial independence module utilizes a custom-trained YOLO model to detect and classify Egyptian banknotes.
- **Classes Detected:** `[5Egp, 10Egp, 20Egp, 50Egp, 100Egp, 200Egp]`
- **Model Architecture:** The system dynamically parses both standard YOLOv5 output tensors `[1, 25200, 11]` and transposed YOLOv8 tensors `[1, 10, 8400]`.
- **Inference Pipeline:** Captured frames are scaled to `640x640x3`, normalized, and fed into the `ObjectDetector`. The raw predictions are filtered using a custom **Non-Maximum Suppression (NMS)** algorithm to eliminate overlapping bounding boxes and ensure only the highest-confidence detections trigger an audio alert.

### 2. Hazard & Obstacle Navigation
Using another trained TFLite model, the app scans the path ahead for physical obstacles (e.g., stairs, chairs, tables). 
- **Temporal Smoothing:** To prevent the user from being spammed with repetitive audio alerts for the same object, the `DetectionSmoother` logic tracks object permanence across sequential frames. 

### 3. OCR Engine & Environmental Reading
- Built utilizing `OcrScreen.kt` and `TextSmoother.kt`, the application can read menus, warning signs, or documents. 
- The text is extracted from the bounding box regions and passed to the `VoiceAnnouncer`.

### 4. Auditory Feedback Loop (TTS)
- The `VoiceAnnouncer.kt` module acts as the bridge between the ML outputs and the user. It intercepts the parsed class labels and text strings, converting them into clear, spoken audio cues using the native Android Text-to-Speech engine.

## 🛠️ Technical Implementation Details

- **Native Android UI:** Built entirely using **Jetpack Compose** (`MainActivity.kt`, `CameraScreen.kt`) for a reactive and modern user interface.
- **Edge AI Execution:** **TensorFlow Lite** is used to load and execute the `.tflite` model binaries directly on the CPU/NNAPI, eliminating server round-trips.
- **CameraX Integration:** Hooks directly into the Android CameraX API for highly optimized, buffer-free frame extraction.

## 🏆 Key Achievements

- Achieved sub-100ms inference times on mid-range Android devices, crucial for real-time safety.
- Handled complex tensor manipulations (NMS, confidence thresholding, spatial coordinate mapping) purely in Kotlin.
- Successfully delivered an end-to-end Edge AI solution for the Samsung Innovation Campus graduation.

---
*This repository is part of my AI Engineer / Data Scientist Portfolio.*
