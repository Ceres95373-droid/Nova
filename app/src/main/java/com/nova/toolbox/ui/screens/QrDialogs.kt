package com.nova.toolbox.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.width
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.nova.toolbox.ui.components.PillButton
import com.nova.toolbox.ui.theme.CreamSurface
import com.nova.toolbox.ui.theme.Espresso
import com.nova.toolbox.ui.theme.Ink
import com.nova.toolbox.ui.theme.Mocha
import com.nova.toolbox.ui.theme.RoseDeep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shows a QR code for a node share link. The bitmap is generated once per content
 * with ZXing and rendered as Espresso modules on a warm white card.
 */
@Composable
fun QrCodeDialog(title: String, content: String, onDismiss: () -> Unit) {
    val bitmap = remember(content) { runCatching { generateQrBitmap(content) }.getOrNull() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(CreamSurface)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Espresso,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = Mocha,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.White)
                    .padding(10.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "节点二维码",
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = "二维码生成失败",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Mocha,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "用另一台设备扫码，或回到「节点」页点「扫码」导入",
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Full-screen camera scanner. Decodes the first QR code it sees and hands the raw
 * text to [onDecoded]; the caller decides whether it is a usable share link.
 * Every camera failure is caught and surfaced inline instead of crashing.
 */
@Composable
fun QrScannerDialog(
    onDismiss: () -> Unit,
    onDecoded: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var error by remember { mutableStateOf<String?>(null) }
    val handled = remember { AtomicBoolean(false) }
    val galleryPicker = rememberQrGalleryPicker(
        onDecoded = { code ->
            if (handled.compareAndSet(false, true)) onDecoded(code)
        },
        onError = { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        },
    )
    val providerRef = remember { mutableStateOf<ProcessCameraProvider?>(null) }
    val previewView = remember {
        PreviewView(context).apply {
            setScaleType(PreviewView.ScaleType.FILL_CENTER)
            setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(context)
        var disposed = false

        future.addListener(
            {
                if (disposed) return@addListener
                runCatching {
                    val provider = future.get()
                    providerRef.value = provider
                    val preview = Preview.Builder().build().also { previewUseCase ->
                        previewUseCase.setSurfaceProvider(previewView.getSurfaceProvider())
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                        val text = runCatching { decodeQrImage(imageProxy) }.getOrNull()
                        imageProxy.close()
                        if (!text.isNullOrBlank() && handled.compareAndSet(false, true)) {
                            mainExecutor.execute { onDecoded(text) }
                        }
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                }.onFailure { t ->
                    error = "相机启动失败：${t.message ?: "未知错误"}"
                }
            },
            mainExecutor,
        )

        onDispose {
            disposed = true
            runCatching { providerRef.value?.unbindAll() }
            providerRef.value = null
            runCatching { analysisExecutor.shutdown() }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Ink),
        ) {
            if (error == null) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Finder frame in the middle of the preview.
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(240.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .border(2.dp, CreamSurface.copy(alpha = 0.9f), RoundedCornerShape(32.dp)),
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "扫码导入",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(CreamSurface),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭扫码",
                        tint = Espresso,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val message = error
                if (message != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(CreamSurface)
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            tint = RoseDeep,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "无法使用相机",
                            style = MaterialTheme.typography.titleMedium,
                            color = Espresso,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = Mocha,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                        PillButton(
                            text = "关闭",
                            selected = true,
                            onClick = onDismiss,
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(CreamSurface.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            tint = CreamSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "将节点分享二维码放入框内，识别后会自动导入",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CreamSurface,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(14.dp))
                PillButton(
                    text = "从相册选择二维码",
                    onClick = { galleryPicker() },
                    containerColor = CreamSurface,
                    selected = true,
                    selectedColor = Ink,
                )
            }
        }
    }
}

// ------------------------------------------------------------------------ QR utils

/**
 * Photo-picker based QR decoding. Uses the system picker (no storage
 * permission needed) and decodes the picked image on a background thread.
 * Returns a launch lambda.
 */
@Composable
fun rememberQrGalleryPicker(
    onDecoded: (String) -> Unit,
    onError: (String) -> Unit = {},
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { decodeQrFromUri(context, uri) }
                }
                val text = result.getOrNull()
                if (text.isNullOrBlank()) {
                    onError(if (result.isFailure) "读取图片失败：${result.exceptionOrNull()?.message ?: "未知错误"}" else "没有在图片里识别到二维码，换一张清晰的试试")
                } else {
                    onDecoded(text.trim())
                }
            }
        }
    }
    return {
        runCatching { launcher.launch("image/*") }
            .onFailure { onError("无法打开相册") }
    }
}

private fun decodeQrFromUri(context: Context, uri: Uri): String? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    var longest = maxOf(bounds.outWidth, bounds.outHeight)
    while (longest / sample > 1800) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    return try {
        decodeQrBitmap(bitmap)
    } finally {
        if (!bitmap.isRecycled) bitmap.recycle()
    }
}

private fun decodeQrBitmap(bitmap: Bitmap): String? {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return null
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val hints = HashMap<DecodeHintType, Any>().apply {
        put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE))
        put(DecodeHintType.TRY_HARDER, java.lang.Boolean.TRUE)
        put(DecodeHintType.CHARACTER_SET, "UTF-8")
    }
    // Try the image as-is, then inverted (dark-mode QR screenshots), and finally downscaled.
    val attempts = listOf(width to height, maxOf(1, width / 2) to maxOf(1, height / 2))
    for ((w, h) in attempts) {
        val scaled = if (w == width && h == height) bitmap else Bitmap.createScaledBitmap(bitmap, w, h, true)
        try {
            val scaledPixels = if (scaled === bitmap) pixels else IntArray(w * h).also { scaled.getPixels(it, 0, w, 0, 0, w, h) }
            for (inverted in listOf(false, true)) {
                val source = RGBLuminanceSource(w, h, scaledPixels).let { if (inverted) it.invert() else it }
                val binary = BinaryBitmap(HybridBinarizer(source))
                val reader = MultiFormatReader()
                reader.setHints(hints)
                val text = try {
                    reader.decodeWithState(binary).text
                } catch (_: Throwable) {
                    null
                } finally {
                    reader.reset()
                }
                if (!text.isNullOrBlank()) return text
            }
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
        }
    }
    return null
}

private fun generateQrBitmap(content: String, size: Int = 720): Bitmap {
    val hints = HashMap<EncodeHintType, Any>().apply {
        put(EncodeHintType.CHARACTER_SET, "UTF-8")
        put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M)
        put(EncodeHintType.MARGIN, 1)
    }
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
    val pixels = IntArray(size * size)
    val dark = AndroidColor.rgb(0x2C, 0x24, 0x20)
    val light = AndroidColor.rgb(0xFF, 0xFC, 0xF7)
    for (y in 0 until size) {
        val offset = y * size
        for (x in 0 until size) {
            pixels[offset + x] = if (matrix.get(x, y)) dark else light
        }
    }
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, size, 0, 0, size, size)
    }
}

private fun decodeQrImage(image: ImageProxy): String? {
    val planes = image.planes
    if (planes.isEmpty()) return null
    val width = image.width
    val height = image.height
    if (width <= 0 || height <= 0) return null
    val yPlane = planes[0]
    val yBuffer = yPlane.buffer
    val rowStride = yPlane.rowStride
    val data = ByteArray(width * height)

    if (rowStride == width) {
        yBuffer.rewind()
        val length = minOf(yBuffer.remaining(), data.size)
        yBuffer.get(data, 0, length)
    } else {
        val bytes = ByteArray(yBuffer.remaining())
        yBuffer.rewind()
        yBuffer.get(bytes)
        for (row in 0 until height) {
            val srcOffset = row * rowStride
            if (srcOffset >= bytes.size) break
            val copyLength = minOf(width, bytes.size - srcOffset)
            System.arraycopy(bytes, srcOffset, data, row * width, copyLength)
        }
    }

    val source = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
    val bitmap = BinaryBitmap(HybridBinarizer(source))
    val reader = MultiFormatReader()
    val hints = HashMap<DecodeHintType, Any>().apply {
        put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE))
        put(DecodeHintType.TRY_HARDER, java.lang.Boolean.TRUE)
    }
    reader.setHints(hints)
    return try {
        reader.decodeWithState(bitmap).text
    } catch (t: Throwable) {
        null
    } finally {
        reader.reset()
    }
}
