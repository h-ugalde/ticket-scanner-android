package com.hugalde.ticketscanner

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.hugalde.ticketscanner.data.AppDatabase
import com.hugalde.ticketscanner.data.RoomExpenseRepository
import com.hugalde.ticketscanner.ocr.MlKitOcrEngine
import com.hugalde.ticketscanner.ui.TicketsApp
import com.hugalde.ticketscanner.ui.TicketsViewModel
import com.hugalde.ticketscanner.ui.UiMessage

class MainActivity : ComponentActivity() {

    private val viewModel: TicketsViewModel by viewModels {
        val database = AppDatabase.create(this)
        TicketsViewModel.factory(RoomExpenseRepository(database.expenseDao()), MlKitOcrEngine(this))
    }

    private val scannerLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val scan = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
                val image = scan?.pages?.firstOrNull()?.imageUri
                if (image != null) viewModel.onImageScanned(image.toString())
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                TicketsApp(viewModel = viewModel, onScan = ::startScan)
            }
        }
    }

    /** Opens Google's document scanner (edge detection, crop, enhance). Gallery import is allowed too. */
    private fun startScan() {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(1)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options)
            .getStartScanIntent(this)
            .addOnSuccessListener { sender -> scannerLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
            .addOnFailureListener { viewModel.reportError(UiMessage.ScannerUnavailable) }
    }
}
