package com.hugalde.ticketscanner.ocr

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Turns an image into text. An interface so the ViewModel can be tested without Android or ML Kit. */
interface OcrEngine {
    suspend fun recognize(imageUri: String): String
}

/**
 * On-device OCR with ML Kit's Latin text recognizer (covers Spanish accents and ñ).
 * The model ships inside the APK, so recognition works offline and the image never leaves the phone.
 */
class MlKitOcrEngine(private val context: Context) : OcrEngine {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override suspend fun recognize(imageUri: String): String {
        val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, Uri.parse(imageUri)) }
        return recognizer.process(image).await().text
    }
}
