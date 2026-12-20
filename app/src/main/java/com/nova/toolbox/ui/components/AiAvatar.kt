package com.nova.toolbox.ui.components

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nova.toolbox.ui.theme.CaramelDeep
import com.nova.toolbox.ui.theme.Lilac
import com.nova.toolbox.ui.theme.OutlineSoft
import com.nova.toolbox.ui.theme.PeachSoft
import com.nova.toolbox.ui.theme.decodeLocalImage

/**
 * The AI assistant's avatar. Uses the user-uploaded picture when present, otherwise the
 * original warm sparkle badge. Decoding is cached per reference.
 */
@Composable
fun AiAvatar(avatarRef: String, size: Dp, modifier: Modifier = Modifier) {
    val shape = CircleShape
    val bitmap = remember(avatarRef) {
        if (avatarRef.startsWith("file:")) decodeLocalImage(avatarRef, 480) else null
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "AI 管家头像",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(shape)
                .border(1.dp, OutlineSoft, shape),
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(Brush.linearGradient(listOf(PeachSoft, Lilac)))
                .border(1.dp, OutlineSoft, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = "AI 管家头像",
                tint = CaramelDeep,
                modifier = Modifier.size(size * 0.46f),
            )
        }
    }
}
