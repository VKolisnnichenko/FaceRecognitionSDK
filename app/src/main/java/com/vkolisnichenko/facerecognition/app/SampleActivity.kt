package com.vkolisnichenko.facerecognition.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import com.vkolisnichenko.facerecognition.FaceRecognitionSDK
import com.vkolisnichenko.facerecognition.app.databinding.ActivityMainBinding
import java.io.IOException
import java.io.InputStream

class SampleActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var imagePickerLauncher: ImagePickerLauncher
    private lateinit var faceSDK: FaceRecognitionSDK

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        faceSDK = FaceRecognitionSDK(this, object : FaceRecognitionSDK.InitializationCallback {
            override fun onInitialized() {
                val datasetPhotos =
                    listOf("img1.jpg", "img2.jpeg", "img3.jpg", "img4.jpg", "img5.jpeg")
                val userSavedDataset: FloatArray = datasetPhotos
                    .asSequence()
                    .mapNotNull { fileName -> loadBitmapFromAssets(fileName) }
                    .map { bitmap -> faceSDK.extractEmbeddingFromBitmap(bitmap) }
                    .reduce { acc, embedding ->
                        FloatArray(512) { i -> acc[i] + embedding[i] }
                    }
                    .map { sum -> sum / datasetPhotos.size }
                    .toFloatArray()

                if (userSavedDataset.isNotEmpty()) {
                    faceSDK.registerUserDataset(userSavedDataset)
                }
            }

            override fun onInitializationFailed(e: Exception) {
                e.printStackTrace()
            }
        })

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        imagePickerLauncher = ImagePickerLauncher(
            activity = this,
            onBitmapSelected = { bitmap ->
                val isMatch = faceSDK.verifyCurrentFace(bitmap)
                Log.d("FaceRecognition", "The selected photo matches the registered user: $isMatch")
            },
            onError = { exception ->
            }
        )
        binding.btnSelectPhoto.setOnClickListener {
            imagePickerLauncher.launch()
        }
    }


    private fun loadBitmapFromAssets(fileName: String): Bitmap? {
        return try {
            val inputStream: InputStream = assets.open(fileName)
            BitmapFactory.decodeStream(inputStream)
        } catch (e: IOException) {
            e.printStackTrace()
            null
        }
    }
}