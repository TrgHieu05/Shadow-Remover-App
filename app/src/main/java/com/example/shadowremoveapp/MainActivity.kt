package com.example.shadowremoveapp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.shadowremoveapp.ui.theme.ShadowRemoveAppTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.ArrayList
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val openCvReady = initializeOpenCv()
        setContent {
            ShadowRemoveAppTheme {
                ShadowRemovalApp(openCvReady = openCvReady)
            }
        }
    }
}

private fun initializeOpenCv(): Boolean {
    return runCatching {
        val initMethod = OpenCVLoader::class.java.methods.firstOrNull {
            it.name == "initLocal" && it.parameterCount == 0
        } ?: OpenCVLoader::class.java.methods.firstOrNull {
            it.name == "initDebug" && it.parameterCount == 0
        } ?: return false

        (initMethod.invoke(null) as? Boolean) == true
    }.getOrDefault(false)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShadowRemovalApp(openCvReady: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var processedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var statusMessage by remember {
        mutableStateOf(
            if (openCvReady) {
                "Pick a document photo and the app will remove most soft shadows on-device."
            } else {
                "OpenCV could not be initialized. Image processing is disabled until the library loads correctly."
            }
        )
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) {
            statusMessage = "Image selection was cancelled."
            return@rememberLauncherForActivityResult
        }

        processSelectedImage(
            scope = scope,
            context = context,
            openCvReady = openCvReady,
            uri = uri,
            onLoading = {
                isProcessing = true
                statusMessage = "Loading image..."
            },
            onSuccess = { source, result ->
                originalBitmap = source
                processedBitmap = result
                isProcessing = false
                statusMessage = "Shadow removal complete. Save, copy, or share the processed image."
            },
            onError = { message ->
                isProcessing = false
                statusMessage = message
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        )
    }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val bitmap = processedBitmap ?: return@rememberLauncherForActivityResult
        if (uri == null) {
            statusMessage = "Save cancelled."
            return@rememberLauncherForActivityResult
        }

        scope.launch {
            val saved = saveBitmapToUri(context, uri, bitmap)
            val message = if (saved) {
                "Processed image saved."
            } else {
                "Unable to save the processed image."
            }
            statusMessage = message
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Shadow Remover") }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFFF7F4EE), Color(0xFFE9F1F7))
                    )
                )
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.88f)),
                shape = RoundedCornerShape(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Upload a document photo")
                    Text(statusMessage)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                imagePicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !isProcessing
                        ) {
                            Text("Choose image")
                        }
                        Button(
                            onClick = {
                                saveLauncher.launch(defaultOutputName())
                            },
                            enabled = processedBitmap != null && !isProcessing
                        ) {
                            Text("Save result")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                val bitmap = processedBitmap ?: return@Button
                                shareProcessedBitmap(scope, context, bitmap) { message ->
                                    statusMessage = message
                                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                }
                            },
                            enabled = processedBitmap != null && !isProcessing
                        ) {
                            Text("Share")
                        }
                        Button(
                            onClick = {
                                val bitmap = processedBitmap ?: return@Button
                                copyProcessedBitmap(scope, context, bitmap) { message ->
                                    statusMessage = message
                                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                }
                            },
                            enabled = processedBitmap != null && !isProcessing
                        ) {
                            Text("Copy")
                        }
                    }
                }
            }

            if (isProcessing) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.82f)),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Processing image with OpenCV...")
                    }
                }
            }

            ImageCard(
                title = "Original",
                bitmap = originalBitmap,
                placeholder = "Choose an image to preview the source photo."
            )
            ImageCard(
                title = "Shadow removed",
                bitmap = processedBitmap,
                placeholder = "The processed image will appear here after OpenCV finishes."
            )
        }
    }
}

@Composable
private fun ImageCard(title: String, bitmap: Bitmap?, placeholder: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.9f)),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title)
            if (bitmap == null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFFF3F0E8),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = placeholder,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFFF3F0E8))
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = title,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(bitmap.width.toFloat() / bitmap.height.toFloat())
                    )
                }
            }
        }
    }
}

private fun processSelectedImage(
    scope: CoroutineScope,
    context: Context,
    openCvReady: Boolean,
    uri: Uri,
    onLoading: () -> Unit,
    onSuccess: (Bitmap, Bitmap) -> Unit,
    onError: (String) -> Unit
) {
    onLoading()
    scope.launch {
        runCatching {
            val sourceBitmap = loadBitmap(context, uri)
            if (!openCvReady) {
                throw IllegalStateException("OpenCV is unavailable on this device.")
            }

            val preparedBitmap = resizeIfNeeded(sourceBitmap)
            val shadowFree = removeShadow(preparedBitmap)
            preparedBitmap to shadowFree
        }.onSuccess { (source, result) ->
            onSuccess(source, result)
        }.onFailure {
            onError(it.message ?: "Unable to process the selected image.")
        }
    }
}

private suspend fun loadBitmap(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
    val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        context.contentResolver.openInputStream(uri)?.use(BitmapFactory::decodeStream)
    } ?: throw IOException("Unable to decode the selected image.")

    bitmap.copy(Bitmap.Config.ARGB_8888, false)
}

private fun resizeIfNeeded(bitmap: Bitmap, maxDimension: Int = 1800): Bitmap {
    val largestSide = maxOf(bitmap.width, bitmap.height)
    if (largestSide <= maxDimension) {
        return bitmap
    }

    val scale = maxDimension.toFloat() / largestSide.toFloat()
    val newWidth = (bitmap.width * scale).toInt().coerceAtLeast(1)
    val newHeight = (bitmap.height * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
}

private suspend fun removeShadow(bitmap: Bitmap): Bitmap = withContext(Dispatchers.Default) {
    val safeBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
    val rgba = Mat()
    val rgb = Mat()
    val lab = Mat()
    val claheResult = Mat()
    val hsv = Mat()
    val resultRgb = Mat()
    val output = Mat()
    val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
    val labChannels = ArrayList<Mat>(3)
    val hsvChannels = ArrayList<Mat>(3)
    val dilated = Mat()
    val background = Mat()
    val diff = Mat()
    val inverted = Mat()
    val normalized = Mat()

    try {
        Utils.bitmapToMat(safeBitmap, rgba)

        Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
        Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
        Core.split(lab, labChannels)
        Imgproc.createCLAHE(2.0, Size(8.0, 8.0)).apply(labChannels[0], labChannels[0])
        Core.merge(labChannels, claheResult)

        Imgproc.cvtColor(claheResult, rgb, Imgproc.COLOR_Lab2RGB)
        Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)
        Core.split(hsv, hsvChannels)

        Imgproc.dilate(hsvChannels[2], dilated, kernel)
        Imgproc.medianBlur(dilated, background, 21)
        Core.absdiff(hsvChannels[2], background, diff)
        Core.bitwise_not(diff, inverted)
        Core.normalize(inverted, normalized, 0.0, 255.0, Core.NORM_MINMAX)

        normalized.copyTo(hsvChannels[2])
        Core.merge(hsvChannels, hsv)
        Imgproc.cvtColor(hsv, resultRgb, Imgproc.COLOR_HSV2RGB)
        Imgproc.cvtColor(resultRgb, output, Imgproc.COLOR_RGB2RGBA)

        val resultBitmap = Bitmap.createBitmap(output.cols(), output.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(output, resultBitmap)
        resultBitmap
    } finally {
        rgba.release()
        rgb.release()
        lab.release()
        claheResult.release()
        hsv.release()
        resultRgb.release()
        output.release()
        kernel.release()
        dilated.release()
        background.release()
        diff.release()
        inverted.release()
        normalized.release()
        labChannels.forEach(Mat::release)
        hsvChannels.forEach(Mat::release)
    }
}

private fun shareProcessedBitmap(
    scope: CoroutineScope,
    context: Context,
    bitmap: Bitmap,
    onComplete: (String) -> Unit
) {
    scope.launch {
        runCatching {
            val uri = createCacheImageUri(context, bitmap)
            withContext(Dispatchers.Main) {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share processed image"))
            }
        }.onSuccess {
            onComplete("Share sheet opened.")
        }.onFailure {
            onComplete(it.message ?: "Unable to share the processed image.")
        }
    }
}

private fun copyProcessedBitmap(
    scope: CoroutineScope,
    context: Context,
    bitmap: Bitmap,
    onComplete: (String) -> Unit
) {
    scope.launch {
        runCatching {
            val uri = createCacheImageUri(context, bitmap)
            withContext(Dispatchers.Main) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(
                    ClipData.newUri(context.contentResolver, "Processed image", uri)
                )
            }
        }.onSuccess {
            onComplete("Processed image copied to the clipboard as a content URI.")
        }.onFailure {
            onComplete(it.message ?: "Unable to copy the processed image.")
        }
    }
}

private suspend fun saveBitmapToUri(context: Context, uri: Uri, bitmap: Bitmap): Boolean =
    withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        } == true
    }

private suspend fun createCacheImageUri(context: Context, bitmap: Bitmap): Uri = withContext(Dispatchers.IO) {
    val directory = File(context.cacheDir, "shared").apply {
        if (!exists()) {
            mkdirs()
        }
    }
    val outputFile = File(directory, defaultOutputName())
    FileOutputStream(outputFile).use { outputStream ->
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)) {
            throw IOException("Unable to write the processed image.")
        }
    }

    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outputFile)
}

private fun defaultOutputName(): String {
    val formatter = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
    return "shadow-removed-${formatter.format(Date())}.png"
}

@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    ShadowRemoveAppTheme {
        ImageCard(
            title = "Shadow removed",
            bitmap = null,
            placeholder = "Preview placeholder"
        )
    }
}