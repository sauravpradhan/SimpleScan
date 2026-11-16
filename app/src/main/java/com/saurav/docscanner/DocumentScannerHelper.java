package com.saurav.docscanner;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.net.Uri;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.documentfile.provider.DocumentFile;

import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions;
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning;
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Helper class written in Java to manage document scanning, option creation,
 * file saving, and sharing operations independent of UI layer.
 */
public class DocumentScannerHelper {

    private static final String TAG = "DocumentScannerHelper";

    public interface ScanIntentCallback {
        void onSuccess(@NonNull IntentSender intentSender);
        void onFailure(@NonNull Exception exception);
    }

    /**
     * Generates a formatted timestamp string for naming saved files.
     */
    @NonNull
    public static String generateTimeStamp() {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
    }

    /**
     * Creates GmsDocumentScannerOptions based on the requested output format.
     */
    @NonNull
    public static GmsDocumentScannerOptions createScannerOptions(@NonNull OutputFormat outputFormat) {
        GmsDocumentScannerOptions.Builder builder = new GmsDocumentScannerOptions.Builder()
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL);

        if (outputFormat == OutputFormat.PDF) {
            builder.setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF);
        } else {
            builder.setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG);
        }

        return builder.build();
    }

    /**
     * Triggers the GMS Document Scanner client to retrieve the start scan intent sender.
     */
    public static void startScan(@NonNull Activity activity,
                                 @NonNull GmsDocumentScannerOptions options,
                                 @NonNull ScanIntentCallback callback) {
        GmsDocumentScanning.getClient(options)
                .getStartScanIntent(activity)
                .addOnSuccessListener(callback::onSuccess)
                .addOnFailureListener(callback::onFailure);
    }

    /**
     * Parses the result intent returned by the activity launcher.
     */
    @Nullable
    public static GmsDocumentScanningResult parseScanResult(@Nullable Intent intent) {
        if (intent == null) {
            return null;
        }
        return GmsDocumentScanningResult.fromActivityResultIntent(intent);
    }

    /**
     * Saves a PDF file from a source URI to a user-selected SAF folder.
     */
    @NonNull
    public static Uri savePdfToSelectedFolder(@NonNull Context context,
                                             @NonNull Uri sourcePdfUri,
                                             @NonNull Uri treeUri,
                                             @NonNull String timeStamp) {
        DocumentFile pickedDir = DocumentFile.fromTreeUri(context, treeUri);
        if (pickedDir == null) {
            throw new IllegalStateException("Invalid folder");
        }

        DocumentFile newFile = pickedDir.createFile("application/pdf", "DocScan_" + timeStamp + ".pdf");
        if (newFile == null) {
            throw new IllegalStateException("Failed to create file");
        }

        try (InputStream input = context.getContentResolver().openInputStream(sourcePdfUri);
             OutputStream output = context.getContentResolver().openOutputStream(newFile.getUri())) {
            if (input != null && output != null) {
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = input.read(buffer)) != -1) {
                    output.write(buffer, 0, bytesRead);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error copying PDF file", e);
            throw new IllegalStateException("Failed to save PDF", e);
        }

        return newFile.getUri();
    }

    /**
     * Saves a JPEG image from a source URI to a user-selected SAF folder.
     */
    public static void saveJpegToSelectedFolder(@NonNull Context context,
                                                @NonNull Uri imageUri,
                                                @NonNull Uri treeUri,
                                                @NonNull String fileName) {
        DocumentFile pickedDir = DocumentFile.fromTreeUri(context, treeUri);
        if (pickedDir == null) {
            return;
        }

        DocumentFile newFile = pickedDir.createFile("image/jpeg", fileName);
        if (newFile == null) {
            return;
        }

        try (InputStream input = context.getContentResolver().openInputStream(imageUri);
             OutputStream output = context.getContentResolver().openOutputStream(newFile.getUri())) {
            if (input != null && output != null) {
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = input.read(buffer)) != -1) {
                    output.write(buffer, 0, bytesRead);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error copying JPEG file", e);
        }
    }

    /**
     * Converts a file URI to a shareable FileProvider URI.
     */
    @Nullable
    public static Uri getShareableUri(@NonNull Context context, @NonNull Uri fileUri) {
        if (fileUri.getPath() == null) {
            return null;
        }
        File file = new File(fileUri.getPath());
        return FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
    }

    /**
     * Shares the last scanned document via an ACTION_SEND or ACTION_SEND_MULTIPLE intent.
     */
    public static void shareDocument(@NonNull Context context, @Nullable ScannedDocument doc) {
        if (doc == null) {
            Toast.makeText(context, ContextCompat.getString(context, R.string.no_doc_msg), Toast.LENGTH_SHORT).show();
            return;
        }

        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        if (doc instanceof ScannedDocument.Pdf) {
            Uri pdfUri = ((ScannedDocument.Pdf) doc).getUri();
            intent.setType("application/pdf");
            intent.putExtra(Intent.EXTRA_STREAM, getShareableUri(context, pdfUri));
        } else if (doc instanceof ScannedDocument.Jpeg) {
            List<GmsDocumentScanningResult.Page> pages = ((ScannedDocument.Jpeg) doc).getPages();
            if (pages.size() == 1) {
                intent.setType("image/jpeg");
                intent.putExtra(Intent.EXTRA_STREAM, getShareableUri(context, pages.get(0).getImageUri()));
            } else {
                ArrayList<Uri> uris = new ArrayList<>();
                for (GmsDocumentScanningResult.Page page : pages) {
                    uris.add(page.getImageUri());
                }
                intent.setAction(Intent.ACTION_SEND_MULTIPLE);
                intent.setType("image/*");
                intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            }
        }

        try {
            context.startActivity(Intent.createChooser(intent, "Share Document"));
        } catch (Exception e) {
            Toast.makeText(context, ContextCompat.getString(context, R.string.no_app_msg), Toast.LENGTH_SHORT).show();
        }
    }
}
