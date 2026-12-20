package com.nova.toolbox.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.nova.toolbox.MainActivity
import com.nova.toolbox.R
import com.nova.toolbox.ui.theme.CreamMuted
import com.nova.toolbox.ui.theme.decodeLocalImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** In-app brand icon: uploaded picture when present, otherwise the default Nova artwork. */
@Composable
fun BrandIcon(iconRef: String, modifier: Modifier = Modifier, size: Dp = 46.dp) {
    val custom = remember(iconRef) {
        if (iconRef.startsWith("file:")) decodeLocalImage(iconRef, 600) else null
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(CreamMuted),
        contentAlignment = Alignment.Center,
    ) {
        if (custom != null) {
            Image(
                bitmap = custom,
                contentDescription = "自定义软件图标",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        } else {
            Image(
                painter = painterResource(R.drawable.brand_default),
                contentDescription = "Nova 图标",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        }
    }
}

/** Copies a picked image into app storage as a downscaled PNG used by the in-app brand and shortcuts. */
suspend fun copyBrandIconToFiles(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sample > 512) sample *= 2
        val bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return@runCatching null
        val dir = File(context.filesDir, "brand").apply { mkdirs() }
        val target = File(dir, "icon_${System.currentTimeMillis()}.png")
        target.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        bitmap.recycle()
        if (target.length() > 0L) target.absolutePath else null
    }.getOrNull()
}

/** Saves a picked gallery image as the AI assistant's avatar (PNG, max side 512 px, private filesDir/ai). */
suspend fun copyAiAvatarToFiles(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sample > 512) sample *= 2
        val bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return@runCatching null
        val dir = File(context.filesDir, "ai").apply { mkdirs() }
        val target = File(dir, "avatar_${System.currentTimeMillis()}.png")
        target.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        bitmap.recycle()
        if (target.length() > 0L) target.absolutePath else null
    }.getOrNull()
}

/**
 * Pins a home-screen shortcut with the chosen name and icon. Android does not
 * let third-party apps rewrite the app-drawer label/icon at runtime, so this
 * pinned shortcut is the supported way to get a customised launcher icon.
 */
fun requestBrandShortcut(context: Context, label: String, iconRef: String): Boolean {
    return runCatching {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return@runCatching false
        val cleanLabel = label.trim().ifBlank { "Nova" }.take(30)
        val bitmap = if (iconRef.startsWith("file:")) {
            runCatching { BitmapFactory.decodeFile(iconRef.removePrefix("file:")) }.getOrNull()
        } else null
        val icon = if (bitmap != null) {
            IconCompat.createWithBitmap(bitmap)
        } else {
            IconCompat.createWithResource(context, R.drawable.brand_default)
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "nova_brand_${System.currentTimeMillis()}")
            .setShortLabel(cleanLabel.take(10))
            .setLongLabel(cleanLabel)
            .setIcon(icon)
            .setIntent(intent)
            .build()
        ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }.getOrDefault(false)
}
