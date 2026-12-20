package com.nova.toolbox.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nova.toolbox.ui.theme.Caramel
import com.nova.toolbox.ui.theme.OutlineSoft

/** Official brand marks rendered from the LobeHub static icon set (shipped offline as PNG). */
@Composable
fun rememberProviderLogo(providerId: String): ImageBitmap? {
    val context = LocalContext.current
    return remember(providerId) {
        val resId = context.resources.getIdentifier("provider_$providerId", "drawable", context.packageName)
        if (resId == 0) null else runCatching { BitmapFactory.decodeResource(context.resources, resId)?.asImageBitmap() }.getOrNull()
    }
}

@Composable
fun ProviderLogo(
    providerId: String,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    logoFraction: Float = 0.62f,
) {
    val bitmap = rememberProviderLogo(providerId)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFFF7F4EF))
            .border(1.dp, OutlineSoft.copy(alpha = 0.6f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier.size(size * logoFraction),
                contentScale = ContentScale.Fit,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = Caramel,
                modifier = Modifier.size(size * 0.46f),
            )
        }
    }
}
