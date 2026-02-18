package com.saurav.docscanner


import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Divider
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat.getString
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import androidx.wear.compose.material.Icon
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.saurav.docscanner.ui.theme.DocScannerTheme
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class ScannedDocument {
    data class Pdf(val uri: Uri) : ScannedDocument()
    data class Jpeg(val pages: List<GmsDocumentScanningResult.Page>) : ScannedDocument()
}

val timeStamp = SimpleDateFormat(
    "yyyyMMdd_HHmmss",
    Locale.getDefault()
).format(Date())

const val ACTION_TILE_SCAN = "com.saurav.docscanner.ACTION_TILE_SCAN"


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this)
        val launchedFromTile = intent?.action == ACTION_TILE_SCAN
        enableEdgeToEdge()
        setContent {
            DocScannerTheme {
                ScanScreen(autoStartScan = launchedFromTile)
            }
        }
    }
}

fun savePdfToSelectedFolder(
    context: Context,
    sourcePdfUri: Uri,
    treeUri: Uri
): Uri {
    val resolver = context.contentResolver
    val pickedDir = DocumentFile
        .fromTreeUri(context, treeUri)
        ?: throw IllegalStateException("Invalid folder")

    val newFile = pickedDir.createFile(
        "application/pdf",
        "DocScan_$timeStamp.pdf"
    ) ?: throw IllegalStateException("Failed to create file")

    resolver.openInputStream(sourcePdfUri)?.use { input ->
        resolver.openOutputStream(newFile.uri)?.use { output ->
            input.copyTo(output)
        }
    }

    return newFile.uri
}

fun saveJpegToSelectedFolder(
    context: Context,
    imageUri: Uri,
    treeUri: Uri,
    fileName: String
) {
    val resolver = context.contentResolver
    val pickedDir = DocumentFile
        .fromTreeUri(context, treeUri)
        ?: return

    val newFile = pickedDir.createFile(
        "image/jpeg",
        fileName
    ) ?: return

    resolver.openInputStream(imageUri)?.use { input ->
        resolver.openOutputStream(newFile.uri)?.use { output ->
            input.copyTo(output)
        }
    }
}

@SuppressLint("LocalContextGetResourceValueCall")
@Composable
fun ScanScreen(autoStartScan: Boolean = false) {
    val context = LocalContext.current
    var pendingPdfUri: Uri? = remember { null }
    var pendingJpegPages by remember { mutableStateOf<List<GmsDocumentScanningResult.Page>?>(null) }
    var lastScannedDocument by remember { mutableStateOf<ScannedDocument?>(null) }

    //Prefrences logic
    val scope = rememberCoroutineScope()

    val outputFormat by ScannerPreferences
        .outputFormat(context)
        .collectAsState(initial = OutputFormat.PDF)
    Log.d("s@urax", "Output format is:" + outputFormat);
    val launchMode by ScannerPreferences
        .launchMode(context)
        .collectAsState(initial = LaunchMode.SHOW_SCREEN)
    var showSettings by remember { mutableStateOf(false) }


    var triggerScan by remember { mutableStateOf(false) }

    LaunchedEffect(autoStartScan) {
        if (autoStartScan) {
            triggerScan = true
        }
    }

    val folderPickerLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocumentTree()
        ) { treeUri ->
            Log.d("s@urax", "FolderPicker Launcher:" + treeUri);
            treeUri ?: return@rememberLauncherForActivityResult

            // ---- PDF ----
            pendingPdfUri?.let { pdfUri ->
                savePdfToSelectedFolder(
                    context,
                    pdfUri,
                    treeUri
                )
                pendingPdfUri = null
            }

            // ---- JPEG ----
            pendingJpegPages?.forEachIndexed { index, page ->
                saveJpegToSelectedFolder(
                    context,
                    page.imageUri,
                    treeUri,

                    "DocScan_$timeStamp.jpg"
                )
            }
            pendingJpegPages = null
            val formatStr = when (outputFormat) {
                OutputFormat.PDF -> "PDF"
                OutputFormat.JPEG -> "JPEG"
            }

            val msg = context.getString(
                R.string.files_saved_msg,
                formatStr
            )
            Toast.makeText(
                context,
                msg, // "Files saved"
                Toast.LENGTH_LONG
            ).show()
        }

    val options = remember(outputFormat) {
        GmsDocumentScannerOptions.Builder()
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .setResultFormats(
                if (outputFormat == OutputFormat.PDF)
                    GmsDocumentScannerOptions.RESULT_FORMAT_PDF
                else
                    GmsDocumentScannerOptions.RESULT_FORMAT_JPEG
            )
            .build()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
    ) {

        Column(
            modifier = Modifier
                .fillMaxSize()
        ) {
            val configuration = LocalConfiguration.current
            val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val titleTopPadding = if (isLandscape) 20.dp else 64.dp
            val titleBottomSpacing = if (isLandscape) 12.dp else 32.dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        top = titleTopPadding,
                        start = 16.dp,
                        end = 16.dp
                    ), // top padding + horizontal padding
                horizontalAlignment = Alignment.Start // align to left, or use CenterHorizontally
            ) {
                ShimmerTitle(stringResource(R.string.main_text))

                Spacer(modifier = Modifier.height(titleBottomSpacing))

            }
            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {

                    // LEFT: Full height
                    ActionCard(
                        icon = Icons.Default.DocumentScanner,
                        title = stringResource(R.string.scan_title),
                        subtitle = stringResource(R.string.scan_subtitle),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        triggerScan = true
                    }

                    // RIGHT: Two half height
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {

                        ActionCard(
                            icon = Icons.Default.Share,
                            title = stringResource(R.string.share_title),
                            subtitle = stringResource(R.string.share_subtitle),
                            modifier = Modifier.weight(1f)
                        ) {
                            shareLastScanned(context, lastScannedDocument)
                        }

                        ActionCard(
                            icon = Icons.Default.Settings,
                            title = stringResource(R.string.settings_title),
                            subtitle = stringResource(R.string.settings_subtitle),
                            modifier = Modifier.weight(1f)
                        ) {
                            showSettings = true
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // LEFT: Scan (tall)
                    ActionCard(
                        icon = Icons.Default.DocumentScanner,
                        title = stringResource(R.string.scan_title),
                        subtitle = stringResource(R.string.scan_subtitle),
                        modifier = Modifier.weight(1f)
                    ) {
                        triggerScan = true
                    }

                    // RIGHT: Share + Settings
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {

                        ActionCard(
                            icon = Icons.Default.Share,
                            title = stringResource(R.string.share_title),
                            subtitle = stringResource(R.string.share_subtitle),
                            modifier = Modifier.weight(1f)
                        ) {
                            shareLastScanned(context, lastScannedDocument)
                        }

                        ActionCard(
                            icon = Icons.Default.Settings,
                            title = stringResource(R.string.settings_title),
                            subtitle = stringResource(R.string.settings_subtitle),
                            modifier = Modifier.weight(1f)
                        ) {
                            showSettings = true
                        }
                    }
                }
            }
            if (!isLandscape) {
                Spacer(modifier = Modifier.weight(1f))
            }
            //Spacer(modifier = Modifier.weight(1f))
            // AdMob placeholder bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        top = 16.dp,
                        bottom = WindowInsets.navigationBars
                            .asPaddingValues()
                            .calculateBottomPadding()
                    )
            ) {
                AdBanner()
            }

        }

        // Floating hidden scanner button (logic unchanged)
        DocumentScannerLauncher(
            options = options,
            triggerScan = triggerScan,
            onScanConsumed = { triggerScan = false },
            onResult = { result ->
                when (outputFormat) {
                    OutputFormat.JPEG -> {
                        result?.pages?.let { pages ->
                            pendingJpegPages = pages
                            lastScannedDocument = ScannedDocument.Jpeg(pages)
                            folderPickerLauncher.launch(null)
                        }
                    }

                    OutputFormat.PDF -> {
                        result?.pdf?.let { pdf ->
                            pendingPdfUri = pdf.uri
                            lastScannedDocument = ScannedDocument.Pdf(pdf.uri)
                            folderPickerLauncher.launch(null)
                        }
                    }
                }
            },
            onError = {
                Log.e("s@urax", "Scan failed", it)
            }
        )
    }

    if (showSettings) {
        val scrollState = rememberScrollState()
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = {
                Text(
                    stringResource(R.string.settings_main_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 500.dp)
                        .verticalScroll(scrollState)
                ) {

                    Text(
                        stringResource(R.string.settings_output_format),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        tonalElevation = 2.dp
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {

                            SettingsOptionRow(
                                icon = Icons.Default.PictureAsPdf,
                                title = "PDF",
                                subtitle = stringResource(R.string.settings_pdf_option),
                                selected = outputFormat == OutputFormat.PDF
                            ) {
                                scope.launch {
                                    ScannerPreferences.saveOutputFormat(
                                        context,
                                        OutputFormat.PDF
                                    )
                                }
                            }

                            Divider()

                            SettingsOptionRow(
                                icon = Icons.Default.Image,
                                title = "JPEG",
                                subtitle = stringResource(R.string.settings_jpeg_option),
                                selected = outputFormat == OutputFormat.JPEG
                            ) {
                                scope.launch {
                                    ScannerPreferences.saveOutputFormat(
                                        context,
                                        OutputFormat.JPEG
                                    )
                                }
                            }


                            //Dev info
                            // ---- About / Dev info footer ----
                            Spacer(modifier = Modifier.height(20.dp))

                            Divider(
                                modifier = Modifier.padding(horizontal = 16.dp),

                                )

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 16.dp, bottom = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {

                                // Version (informational)
                                Text(
                                    text = BuildConfig.VERSION_DISPLAY,
                                    style = MaterialTheme.typography.bodySmall,
                                )

                                // Copyright (clickable)
                                Text(
                                    text = "© 2026 Privacy Policy",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.clickable {
                                        openUrl(
                                            context,
                                            "https://sauravpradhan.github.io/ScannerPrivacy/"
                                        )
                                    }
                                )
                                // Developer info
                                Text(
                                    text = "Developer Info",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.clickable {
                                        openUrl(context, "https://github.com/sauravpradhan")
                                    }
                                )
                            }

                        }
                    }

                    Spacer(Modifier.height(20.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text("Done")
                }
            }
        )
    }
}

@Composable
fun SettingsOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(24.dp)
        )

        Spacer(Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge
            )
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        RadioButton(
            selected = selected,
            onClick = onClick
        )
    }

}

fun openUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    context.startActivity(intent)
}

fun shareLastScanned(context: Context, doc: ScannedDocument?) {
    if (doc == null) {
        Toast.makeText(context, getString(context, R.string.no_doc_msg), Toast.LENGTH_SHORT).show()
        return
    }

    val intent = Intent(Intent.ACTION_SEND).apply {
        flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
    }

    when (doc) {
        is ScannedDocument.Pdf -> {
            intent.type = "application/pdf"
            intent.putExtra(Intent.EXTRA_STREAM, getShareableUri(context, doc.uri))
        }

        is ScannedDocument.Jpeg -> {
            val pages = doc.pages
            if (pages.size == 1) {
                intent.type = "image/jpeg"
                intent.putExtra(
                    Intent.EXTRA_STREAM,
                    getShareableUri(context, pages.first().imageUri)
                )
            } else {
                // For multiple JPEGs, use SEND_MULTIPLE
                val uris = ArrayList<Uri>(pages.map { it.imageUri })
                intent.action = Intent.ACTION_SEND_MULTIPLE
                intent.type = "image/*"
                intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }
    }

    try {
        context.startActivity(Intent.createChooser(intent, "Share Document"))
    } catch (e: Exception) {
        Toast.makeText(context, getString(context, R.string.no_app_msg), Toast.LENGTH_SHORT).show()
    }
}

fun getShareableUri(context: Context, fileUri: Uri): Uri {
    val file = File(fileUri.path!!)
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

@Composable
fun DocumentScannerLauncher(
    options: GmsDocumentScannerOptions,
    triggerScan: Boolean,
    onScanConsumed: () -> Unit,
    onResult: (GmsDocumentScanningResult?) -> Unit,
    onError: (Exception) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity ?: return

    val scanner = remember(options) {
        GmsDocumentScanning.getClient(options)
    }

    val scannerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartIntentSenderForResult()
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                onResult(GmsDocumentScanningResult.fromActivityResultIntent(result.data))
            } else {
                onResult(null)
            }
        }

    fun startScan() {
        Log.d("s@urax", "StartScan");
        scanner.getStartScanIntent(activity)
            .addOnSuccessListener { intentSender ->
                scannerLauncher.launch(
                    IntentSenderRequest.Builder(intentSender).build()
                )
            }
            .addOnFailureListener(onError)
    }

    LaunchedEffect(triggerScan) {
        if (triggerScan) {
            startScan()
            onScanConsumed()   // prevents infinite relaunch on recomposition
        }
    }
}

@Composable
fun ActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val isLandscape =
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    ElevatedCard(
        modifier = modifier
            .clickable { onClick() },
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isLandscape) 6.dp
                else 10.dp),
            verticalArrangement = if (isLandscape) Arrangement.Center
            else Arrangement.SpaceBetween
        ) {
            Icon(
                icon, contentDescription = null,
                modifier = Modifier.size(24.dp)
            )

            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
fun AdBanner(
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
        tonalElevation = 2.dp
        //shape = MaterialTheme.shapes.medium
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            factory = { context ->
                AdView(context).apply {
                    setAdSize(AdSize.BANNER)
                    adUnitId = "ca-app-pub-3940256099942544/6300978111" // test
                    loadAd(AdRequest.Builder().build())
                }
            }
        )
    }
}


@Composable
fun ShimmerTitle(text: String) {
    val transition = rememberInfiniteTransition(label = "")
    val offset by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing)
        ),
        label = ""
    )

    val brush = Brush.linearGradient(
        colors = listOf(
            Color.DarkGray,
            Color.White,
            Color.DarkGray
        ),
        start = Offset(offset - 300f, 0f),
        end = Offset(offset, 0f)
    )
    val configuration = LocalConfiguration.current
    val isLandscape =
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val dFontSize = if (isLandscape) 20.sp else 34.sp
    Text(
        text = text,
        fontSize = dFontSize,
        fontWeight = FontWeight.Bold,
        style = TextStyle(brush = brush)
    )
}