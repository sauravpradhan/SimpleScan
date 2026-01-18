package com.saurav.docscanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class QuickScanActivity : ComponentActivity() {

    private lateinit var scannerLauncher: androidx.activity.result.ActivityResultLauncher<IntentSenderRequest>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        scannerLauncher = registerForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult()
        ) {
            // Close activity after scan completes
            finish()
        }

        lifecycleScope.launch {
            val outputFormat = ScannerPreferences.outputFormat(this@QuickScanActivity).first()

            val resultFormat = when (outputFormat) {
                OutputFormat.PDF -> GmsDocumentScannerOptions.RESULT_FORMAT_PDF
                OutputFormat.JPEG -> GmsDocumentScannerOptions.RESULT_FORMAT_JPEG
            }

            val options = GmsDocumentScannerOptions.Builder()
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .setResultFormats(resultFormat)
                .build()

            val scanner = GmsDocumentScanning.getClient(options)

            scanner.getStartScanIntent(this@QuickScanActivity)
                .addOnSuccessListener { intentSender ->
                    scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                }
                .addOnFailureListener {
                    finish() // close activity on failure
                }
        }
    }
}
