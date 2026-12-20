package com.nova.toolbox.ui.theme

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** Decodes a local image file (path may be prefixed with "file:") into a downsized ImageBitmap. */
fun decodeLocalImage(path: String?, maxSide: Int = 1400): ImageBitmap? {
    if (path.isNullOrBlank()) return null
    val file = path.removePrefix("file:")
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sample > maxSide) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file, BitmapFactory.Options().apply { inSampleSize = sample })
        bitmap?.asImageBitmap()
    }.getOrNull()
}

/** Removes the "file:" prefix from a stored local image reference. */
fun localImagePath(ref: String?): String? = ref?.takeIf { it.startsWith("file:") }?.removePrefix("file:")
