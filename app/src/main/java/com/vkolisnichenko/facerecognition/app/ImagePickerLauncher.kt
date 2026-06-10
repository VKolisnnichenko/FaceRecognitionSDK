package com.vkolisnichenko.facerecognition.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts

class ImagePickerLauncher(
    private val activity: ComponentActivity,
    private val onBitmapSelected: (Bitmap) -> Unit,
    private val onError: (Exception) -> Unit = {}
) {
    private lateinit var imagePickerLauncher: ActivityResultLauncher<String>

    init {
        setupLauncher()
    }

    private fun setupLauncher() {
        imagePickerLauncher = activity.registerForActivityResult(
            ActivityResultContracts.GetContent()
        ) { uri: Uri? ->
            if (uri != null) {
                try {
                    val bitmap = getBitmapFromUri(activity.applicationContext, uri)
                    if (bitmap != null) {
                        onBitmapSelected(bitmap)
                    } else {
                        onError(Exception("Не удалось загрузить изображение"))
                    }
                } catch (e: Exception) {
                    onError(e)
                }
            }
        }
    }

    fun launch() {
        imagePickerLauncher.launch("image/*")
    }

    private fun getBitmapFromUri(context: Context, uri: Uri): Bitmap? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                BitmapFactory.decodeStream(inputStream)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}