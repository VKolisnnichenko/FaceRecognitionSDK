package com.vkolisnichenko.facerecognition

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.graphics.scale
import com.google.android.gms.tflite.client.TfLiteInitializationOptions
import com.google.android.gms.tflite.java.TfLite
import org.tensorflow.lite.InterpreterApi
import java.io.Closeable
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * SDK for face recognition and verification using a FaceNet TFLite model.
 *
 * Typical usage flow:
 * 1. Initialize [FaceRecognitionSDK] and wait for [InitializationCallback.onInitialized].
 * 2. Extract embeddings from a set of reference photos via [extractEmbeddingFromBitmap].
 * 3. Average the embeddings and register them via [registerUserDataset].
 * 4. Call [verifyCurrentFace] to verify whether a new photo belongs to the registered user.
 *
 * **Threading:** [extractEmbeddingFromBitmap] and [verifyCurrentFace] are blocking calls.
 * They must be called from a background thread to avoid blocking the main thread.
 *
 * **Lifecycle:** Call [close] when the SDK is no longer needed to release TFLite resources.
 *
 * @param context Application or Activity context used to access assets and initialize TFLite.
 * @param callback Optional callback to receive initialization result on the main thread.
 */
class FaceRecognitionSDK(
    private val context: Context,
    private val callback: InitializationCallback? = null
) : Closeable {

    private var tflite: InterpreterApi? = null
    private val inputImageSize = 160
    private val embeddingSize = 512
    private var registeredFaceDataset: FloatArray? = null

    /**
     * Confidence threshold (0–100) above which two faces are considered to belong
     * to the same person. Based on cosine similarity scaled to a percentage.
     *
     * Default value is 82.0, meaning at least 82% similarity is required for a match.
     * Can be adjusted to tune the trade-off between false accepts and false rejects.
     */
    var verificationThreshold: Float = 82.0f

    var isInitialized = false
        private set

    /**
     * Callback interface for receiving the result of SDK initialization.
     * Both methods are always invoked on the main thread.
     */
    interface InitializationCallback {
        fun onInitialized()
        fun onInitializationFailed(e: Exception)
    }

    init {
        System.loadLibrary(SDK_NAME)
        val options = TfLiteInitializationOptions.builder().build()

        TfLite.initialize(context, options)
            .addOnSuccessListener {
                try {
                    val interpreterOptions = InterpreterApi.Options().apply {
                        setRuntime(InterpreterApi.Options.TfLiteRuntime.FROM_SYSTEM_ONLY)
                        setNumThreads(4)
                        setUseXNNPACK(!isEmulator())
                    }
                    tflite = InterpreterApi.create(
                        loadModelFile(context, MODEL_PATH),
                        interpreterOptions
                    )
                    isInitialized = true
                    Handler(Looper.getMainLooper()).post {
                        callback?.onInitialized()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    Handler(Looper.getMainLooper()).post {
                        callback?.onInitializationFailed(e)
                    }
                }
            }
            .addOnFailureListener { e ->
                e.printStackTrace()
                Handler(Looper.getMainLooper()).post {
                    callback?.onInitializationFailed(e)
                }
            }
    }


    /**
     * Registers a pre-computed centroid embedding representing the user's face.
     *
     * The centroid should be computed by extracting embeddings from multiple reference
     * photos via [extractEmbeddingFromBitmap] and averaging them component-wise.
     * This registered embedding is then used as the reference during [verifyCurrentFace].
     *
     * @param userFeatures A [FloatArray] of size 512 representing the averaged face embedding.
     */

    fun registerUserDataset(userFeatures: FloatArray) {
        this.registeredFaceDataset = userFeatures
    }

    /**
     * Verifies whether the face in the provided bitmap matches the registered user.
     *
     * Internally scales the bitmap to 160×160, runs it through the FaceNet model
     * to extract an embedding, and computes cosine similarity against the registered
     * centroid via native code.
     *
     * **Blocking call.** Must be called from a background thread.
     *
     * @param cameraBitmap The bitmap to verify, typically a camera frame or captured photo.
     * @return `true` if the similarity score meets or exceeds [verificationThreshold], `false` otherwise.
     * @throws IllegalStateException if [registerUserDataset] has not been called before this method.
     */
    fun verifyCurrentFace(cameraBitmap: Bitmap): Boolean {
        if (!isInitialized || tflite == null) {
            return false
        }

        val dataset = registeredFaceDataset
            ?: throw IllegalStateException("Dataset not registered. Call registerUserDataset() before verification.")

        val scaledBitmap = cameraBitmap.scale(inputImageSize, inputImageSize)
        val imgData = convertBitmapToByteBuffer(scaledBitmap)
        val currentOutput = Array(1) { FloatArray(embeddingSize) }
        tflite?.run(imgData, currentOutput)
        val currentEmbedding = currentOutput[0]
        val score = verifyFaceNative(currentEmbedding, dataset)
        return score >= verificationThreshold
    }


    /**
     * Extracts a 512-dimensional face embedding from the provided bitmap using the FaceNet model.
     *
     * The bitmap is scaled to 160×160 and normalized to [-1, 1] before inference.
     * The resulting embedding can be used to build a user dataset by averaging
     * multiple embeddings and passing the result to [registerUserDataset].
     *
     * **Blocking call.** Must be called from a background thread.
     *
     * @param bitmap The source bitmap containing a face. Should be cropped to the face region
     *               for best accuracy.
     * @return A [FloatArray] of size 512 representing the face embedding,
     *         or a zero-filled array if the SDK is not yet initialized.
     */
    fun extractEmbeddingFromBitmap(bitmap: Bitmap): FloatArray {
        if (!isInitialized || tflite == null) {
            return FloatArray(embeddingSize)
        }

        val scaledBitmap = bitmap.scale(inputImageSize, inputImageSize)
        val imgData = convertBitmapToByteBuffer(scaledBitmap)
        val outputBuffer = Array(1) { FloatArray(embeddingSize) }

        tflite?.run(imgData, outputBuffer)
        return outputBuffer[0]
    }

    /**
     * Native method that computes cosine similarity between two 512-dimensional embeddings.
     *
     * Returns a confidence score in the range [0, 100], where 100 means identical vectors
     * and 0 means completely opposite. Implemented in native-lib.cpp.
     *
     * @param newEmbedding The embedding extracted from the current camera frame.
     * @param centroidEmbedding The registered reference embedding for the user.
     * @return Cosine similarity score scaled to [0, 100].
     */
    private external fun verifyFaceNative(
        newEmbedding: FloatArray,
        centroidEmbedding: FloatArray
    ): Float

    /**
     * Loads the TFLite model file from the app's assets directory using memory mapping.
     *
     * @param context The context used to access assets.
     * @param modelName The file name of the model inside the assets folder.
     * @return A [ByteBuffer] with the memory-mapped model data.
     * @throws IOException if the model file cannot be found or read.
     */
    @Throws(IOException::class)
    private fun loadModelFile(context: Context, modelName: String): ByteBuffer {
        val fileDescriptor: AssetFileDescriptor = context.assets.openFd(modelName)
        val inputStream = FileInputStream(fileDescriptor.fileDescriptor)
        val fileChannel = inputStream.channel
        return fileChannel.map(
            FileChannel.MapMode.READ_ONLY,
            fileDescriptor.startOffset,
            fileDescriptor.declaredLength
        )
    }

    /**
     * Converts a bitmap to a [ByteBuffer] suitable for FaceNet model input.
     *
     * The bitmap is expected to be 160×160. Each pixel's RGB channels are extracted
     * and normalized to the range [-1, 1] using `(value - 127.5) / 127.5`,
     * which matches the preprocessing expected by FaceNet.
     *
     * @param bitmap The 160×160 bitmap to convert.
     * @return A [ByteBuffer] containing normalized float pixel data in RGB order.
     */
    private fun convertBitmapToByteBuffer(bitmap: Bitmap): ByteBuffer {
        val imgData = ByteBuffer.allocateDirect(1 * inputImageSize * inputImageSize * 3 * 4).apply {
            order(ByteOrder.nativeOrder())
            rewind()
        }
        val intValues = IntArray(inputImageSize * inputImageSize)
        bitmap.getPixels(intValues, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)

        var pixel = 0
        for (i in 0 until inputImageSize) {
            for (j in 0 until inputImageSize) {
                val valPx = intValues[pixel++]

                imgData.putFloat((((valPx shr 16) and 0xFF) - 127.5f) / 127.5f)
                imgData.putFloat((((valPx shr 8) and 0xFF) - 127.5f) / 127.5f)
                imgData.putFloat(((valPx and 0xFF) - 127.5f) / 127.5f)
            }
        }
        return imgData
    }


    /**
     * Releases the TFLite interpreter and marks the SDK as uninitialized.
     *
     * Should be called when the SDK is no longer needed, typically in
     * `Activity.onDestroy()` or a similar lifecycle method, to free native resources.
     */
    override fun close() {
        try {
            tflite?.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        tflite = null
        isInitialized = false
    }

    companion object {
        const val MODEL_PATH = "facenet.tflite"
        const val SDK_NAME = "facerecognitionsdk"
    }
}