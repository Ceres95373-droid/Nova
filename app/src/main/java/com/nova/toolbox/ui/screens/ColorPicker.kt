package com.nova.toolbox.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.nova.toolbox.ui.theme.Ink
import com.nova.toolbox.ui.theme.OutlineSoft
import com.nova.toolbox.ui.theme.colorToHex
import kotlin.math.abs

/** Converts HSV (h 0..360, s/v 0..1) to an sRGB Compose Color. */
fun hsvToColor(hue: Float, saturation: Float, value: Float): Color {
    val h = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)
    val c = v * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = v - c
    val (r, g, b) = when ((h / 60f).toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r + m, g + m, b + m, 1f)
}

fun colorToHsvArray(color: Color): FloatArray {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    return hsv
}

/**
 * Interactive palette: a saturation/value square plus a rainbow hue bar.
 * Dragging inside either control calls [onChange] continuously.
 */
@Composable
fun HsvColorPicker(
    hue: Float,
    saturation: Float,
    value: Float,
    onChange: (Float, Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestHue = rememberUpdatedState(hue)
    val latestSat = rememberUpdatedState(saturation)
    val latestVal = rememberUpdatedState(value)
    val latestOnChange = rememberUpdatedState(onChange)
    val hueColor = hsvToColor(hue, 1f, 1f)
    val hueStops = remember {
        listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map { hsvToColor(it, 1f, 1f) }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(186.dp)
                .clip(RoundedCornerShape(18.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        fun update(x: Float, y: Float) {
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            latestOnChange.value(
                                latestHue.value,
                                (x / w).coerceIn(0f, 1f),
                                (1f - y / h).coerceIn(0f, 1f),
                            )
                        }
                        update(down.position.x, down.position.y)
                        down.consume()
                        drag(down.id) { change ->
                            update(change.position.x, change.position.y)
                            change.consume()
                        }
                    }
                },
        ) {
            drawRect(brush = Brush.horizontalGradient(listOf(Color.White, hueColor)))
            drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val thumb = Offset(size.width * saturation.coerceIn(0f, 1f), size.height * (1f - value.coerceIn(0f, 1f)))
            drawCircle(Color.Black.copy(alpha = 0.35f), radius = 11.dp.toPx(), center = thumb, style = Stroke(width = 5.dp.toPx()))
            drawCircle(Color.White, radius = 11.dp.toPx(), center = thumb, style = Stroke(width = 2.5.dp.toPx()))
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        fun update(x: Float) {
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            latestOnChange.value(
                                (x / w).coerceIn(0f, 1f) * 360f,
                                latestSat.value,
                                latestVal.value,
                            )
                        }
                        update(down.position.x)
                        down.consume()
                        drag(down.id) { change ->
                            update(change.position.x)
                            change.consume()
                        }
                    }
                },
        ) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(brush = Brush.horizontalGradient(hueStops), cornerRadius = radius, size = Size(size.width, size.height))
            val thumbX = size.width * (hue.coerceIn(0f, 360f) / 360f)
            drawCircle(Color.White, radius = (size.height / 2f) - 2.dp.toPx(), center = Offset(thumbX.coerceIn(10.dp.toPx(), size.width - 10.dp.toPx()), size.height / 2f))
            drawCircle(Color.Black.copy(alpha = 0.25f), radius = (size.height / 2f) - 2.dp.toPx(), center = Offset(thumbX.coerceIn(10.dp.toPx(), size.width - 10.dp.toPx()), size.height / 2f), style = Stroke(width = 1.5.dp.toPx()))
        }
    }
}

@Composable
fun SwatchCircle(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .padding(3.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) Ink else OutlineSoft,
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已选中",
                tint = if (color.luminance() > 0.55f) Color(0xFF2C2420) else Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** Wraps preset swatches into rows so nothing needs horizontal scrolling. */
@Composable
fun PresetSwatchesGrid(
    colors: List<String>,
    selectedHex: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 5,
) {
    val current = selectedHex?.trim()?.uppercase()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        colors.chunked(columns).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                row.forEach { hex ->
                    val color = com.nova.toolbox.ui.theme.parseHexColor(hex) ?: Color.Gray
                    val selected = current != null && current == colorToHex(color).uppercase()
                    SwatchCircle(
                        color = color,
                        selected = selected,
                        onClick = { onSelect(hex) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
