# FaceRecognitionSDK

An Android SDK for on-device face verification using a FaceNet TFLite model and native C++ cosine similarity computation. No server required — everything runs locally on the device.

The TFLite model is bundled inside the AAR — no extra downloads needed.

---

## How it works

1. You provide a set of reference photos of the user
2. The SDK extracts a 512-dimensional embedding from each photo using FaceNet
3. You average the embeddings into a single centroid and register it
4. On each verification attempt, the SDK compares the new face embedding against the centroid using cosine similarity
5. If the similarity score exceeds the threshold — the face is recognized as the same person

---

## Requirements

- Android API 26+
- Google Play Services (for TFLite runtime)
- Kotlin

---

## Installation

### 1. Download the AAR

Download the latest `facerecognitionsdk.aar` from the [Releases](https://github.com/Vkolisnichenko/facerecognitionsdk/releases) page.

> The AAR already includes the FaceNet TFLite model. No additional model setup is required.

### 2. Add the AAR to your project

Place the downloaded `facerecognitionsdk.aar` into your `app/libs/` folder.

### 3. Add the dependency

In your app's `build.gradle.kts`:

```kotlin
dependencies {
    implementation(files("libs/facerecognitionsdk.aar"))

    // Required transitive dependency
    implementation("com.google.android.gms:play-services-tflite-java:16.1.0")
}
```

### 4. Disable compression for the bundled model

In your app's `build.gradle.kts`:

```kotlin
android {
    androidResources {
        noCompress.add("tflite")
    }
}
```

> This prevents the TFLite model from being compressed inside the APK, which is required for memory-mapped loading.

---

## Usage

### Step 1 — Initialize the SDK

```kotlin
val faceSDK = FaceRecognitionSDK(
    context = this,
    callback = object : FaceRecognitionSDK.InitializationCallback {
        override fun onInitialized() {
            // SDK is ready
        }

        override fun onInitializationFailed(e: Exception) {
            // Handle initialization error
        }
    }
)
```

> Both callback methods are always invoked on the **main thread**.

---

### Step 2 — Register the user's face dataset

Extract embeddings from reference photos and register the averaged result.
**This must be done on a background thread.**

```kotlin
override fun onInitialized() {
    lifecycleScope.launch(Dispatchers.IO) {
        val referencePhotos = listOf("img1.jpg", "img2.jpg", "img3.jpg")

        val embeddings = referencePhotos
            .mapNotNull { fileName -> loadBitmapFromAssets(fileName) }
            .map { bitmap -> faceSDK.extractEmbeddingFromBitmap(bitmap) }

        // Average the embeddings into a single centroid
        val centroid = FloatArray(512) { i ->
            embeddings.sumOf { it[i].toDouble() }.toFloat() / embeddings.size
        }

        withContext(Dispatchers.Main) {
            faceSDK.registerUserDataset(centroid)
        }
    }
}
```

> For best accuracy, use **3–10 reference photos** with good lighting and slightly different angles.

---

### Step 3 — Verify a face

```kotlin
// cameraBitmap — a bitmap from camera or gallery, ideally cropped to the face region
val isMatch = faceSDK.verifyCurrentFace(cameraBitmap)

if (isMatch) {
    // Face matches the registered user
} else {
    // Face does not match
}
```

> `verifyCurrentFace` is a **blocking call**. Run it on a background thread.

---

### Step 4 — Release resources

```kotlin
override fun onDestroy() {
    super.onDestroy()
    faceSDK.close()
}
```

---

## Configuration

### Verification threshold

```kotlin
// Default: 82.0 (82% cosine similarity required for a match)
faceSDK.verificationThreshold = 85.0f
```

| Value | Behavior |
|-------|----------|
| Lower (e.g. 75) | More permissive — reduces false rejects, increases false accepts |
| Default (82) | Balanced for most use cases |
| Higher (e.g. 90) | Stricter — reduces false accepts, may increase false rejects |

---

## API Reference

### `FaceRecognitionSDK`

| Member | Description |
|--------|-------------|
| `isInitialized: Boolean` | Whether the SDK is ready to process images |
| `verificationThreshold: Float` | Similarity score threshold (0–100). Default: `82.0` |
| `registerUserDataset(userFeatures: FloatArray)` | Registers a 512-dimensional centroid embedding as the reference for verification |
| `extractEmbeddingFromBitmap(bitmap: Bitmap): FloatArray` | Extracts a 512-dimensional face embedding. **Blocking.** |
| `verifyCurrentFace(cameraBitmap: Bitmap): Boolean` | Returns `true` if the face matches the registered user. **Blocking.** |
| `close()` | Releases TFLite interpreter resources |

### `InitializationCallback`

| Method | Description |
|--------|-------------|
| `onInitialized()` | Called on the main thread when the SDK is ready |
| `onInitializationFailed(e: Exception)` | Called on the main thread when initialization fails |

---

## Notes

- The SDK does **not** store original photos — only the 512-float embedding array
- Input bitmaps are internally scaled to **160×160** before inference
- Pixel values are normalized to **[-1, 1]** as expected by FaceNet
- XNNPACK is disabled for compatibility with older MediaTek/Exynos devices running 32-bit system TFLite runtimes
- Supported ABIs: `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`
- Built with C++17 (`c++_shared` STL)

---

## License

```
MIT License

Copyright (c) 2026 Viacheslav Kolisnichenko

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```