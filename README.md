# I See: Vision Assistance Mobile App 👁️📱

An intelligent, real-time Android application built as a Samsung Innovation Campus Final Graduation Project to empower individuals with vision impairments, enabling them to navigate daily tasks independently.

## 🚀 Project Overview

"I See" is a comprehensive accessibility companion designed to replace multiple disjointed tools with a single, highly optimized mobile app. Leveraging on-device Machine Learning (TensorFlow Lite) and Optical Character Recognition (OCR), the app acts as a set of digital eyes for the visually impaired.

The application operates entirely in real-time through the device's camera, requiring no constant internet connection for its core computer vision features, ensuring safety and reliability in critical situations.

## ⚙️ Core Features & Capabilities

1. **Egyptian Currency Detector**:
   - A custom-trained YOLO object detection model optimized for mobile deployment.
   - Instantly recognizes Egyptian currency notes in real-time, helping users confidently handle cash transactions at banks or stores.
2. **Real-Time OCR with Text-to-Speech (TTS)**:
   - Scans environmental text (signs, documents, menus) and immediately reads the text aloud using the device's native Text-to-Speech engine.
3. **Hazard & Obstacle Detection**:
   - Continuously monitors the user's path using a high-speed YOLO model running via TensorFlow Lite.
   - Provides auditory warnings and directional feedback when approaching hazards like stairs, chairs, or sudden drop-offs.

## 🛠️ Tech Stack & Architecture

- **Mobile Framework:** Native Android (Kotlin/Java)
- **Machine Learning Runtime:** TensorFlow Lite (TFLite)
- **Computer Vision:** YOLO (You Only Look Once) architecture
- **Text Recognition:** Google ML Kit / Tesseract OCR
- **Accessibility:** Android Text-to-Speech (TTS)

## 📈 Key Outcomes

- Built a highly performant, low-latency mobile application capable of running complex deep learning models directly on edge devices (smartphones).
- Successfully presented as the final graduation project for Samsung, demonstrating a high-impact, socially responsible application of AI.

---
*This repository is part of my AI Engineer / Data Scientist Portfolio.*
