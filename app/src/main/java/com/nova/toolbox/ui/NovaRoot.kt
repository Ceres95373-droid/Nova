package com.nova.toolbox.ui

import android.app.Activity
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLayoutDirection
import com.nova.toolbox.ui.theme.LocalNovaPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.nova.toolbox.ui.i18n.I18n
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.toolbox.NovaGraph
import com.nova.toolbox.data.PageStyle
import com.nova.toolbox.ui.screens.AiScreen
import com.nova.toolbox.ui.screens.HomeScreen
import com.nova.toolbox.ui.screens.NodesScreen
import com.nova.toolbox.ui.screens.RoutingScreen
import com.nova.toolbox.ui.screens.SettingsScreen
import com.nova.toolbox.ui.theme.CreamBg
import com.nova.toolbox.ui.theme.CreamSurface
import com.nova.toolbox.ui.theme.Espresso
import com.nova.toolbox.ui.theme.Mocha
import com.nova.toolbox.ui.theme.NovaPalette
import com.nova.toolbox.ui.theme.LocalNovaAssets
import com.nova.toolbox.ui.theme.NovaPageAssets
import com.nova.toolbox.ui.theme.NovaTheme
import com.nova.toolbox.ui.theme.OutlineSoft
import com.nova.toolbox.ui.theme.Peach
import com.nova.toolbox.ui.theme.densityScale
import com.nova.toolbox.ui.theme.resolvePageAppearance
import androidx.compose.foundation.isSystemInDarkTheme

private data class NovaTabItem(
    val index: Int,
    val pageId: String,
    val label: String,
    val icon: ImageVector,
)

private val tabItems = listOf(
    NovaTabItem(NovaTabs.HOME, "home", "首页", Icons.Rounded.Home),
    NovaTabItem(NovaTabs.NODES, "nodes", "节点", Icons.Rounded.Public),
    NovaTabItem(NovaTabs.ROUTING, "routing", "路由", Icons.Rounded.AltRoute),
    NovaTabItem(NovaTabs.AI, "ai", "AI", Icons.Rounded.AutoAwesome),
    NovaTabItem(NovaTabs.SETTINGS, "settings", "设置", Icons.Rounded.Tune),
)

@Composable
fun NovaRoot() {
    var tab by rememberSaveable { mutableIntStateOf(NovaTabs.HOME) }
    val data by NovaGraph.repo.data.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val pageId = tabItems.firstOrNull { it.index == tab }?.pageId ?: "home"
    val resolved = resolvePageAppearance(data.appearance, pageId, systemDark)
    val baseDensity = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(baseDensity) > 0
    val view = LocalView.current
    val appLanguage = data.settings.language
    LaunchedEffect(appLanguage) { I18n.applyLanguage(appLanguage) }
    // Status/navigation bar icon polarity follows the effective page background.
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = !resolved.effectiveDark
            controller.isAppearanceLightNavigationBars = !resolved.effectiveDark
        }
    }

    NovaTheme(palette = resolved.palette) {
        CompositionLocalProvider(
            LocalLayoutDirection provides if (I18n.isRtl(appLanguage)) LayoutDirection.Rtl else LayoutDirection.Ltr,
            LocalNovaAssets provides NovaPageAssets(
                cardImage = resolved.style.cardImage,
                cardAltImage = resolved.style.cardAltImage,
                heroImage = resolved.style.heroImage,
            ),
            LocalDensity provides Density(
                density = baseDensity.density * densityScale(resolved.style.density),
                fontScale = baseDensity.fontScale,
            ),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                PageBackdrop(style = resolved.style, palette = resolved.palette)
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .statusBarsPadding(),
                    ) {
                        Crossfade(targetState = tab, animationSpec = tween(durationMillis = 230), label = "pageSwitch") { currentTab ->
                            when (currentTab) {
                                NovaTabs.HOME -> HomeScreen(onOpenTab = { tab = it })
                                NovaTabs.NODES -> NodesScreen()
                                NovaTabs.ROUTING -> RoutingScreen()
                                NovaTabs.AI -> AiScreen()
                                NovaTabs.SETTINGS -> SettingsScreen(onOpenTab = { tab = it })
                            }
                        }
                    }
                    // Hide the floating nav bar while the keyboard is open so the AI
                    // input sits directly above the IME instead of floating too high.
                    if (!imeVisible) {
                        NovaBottomBar(
                            selected = tab,
                            onSelect = { tab = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NovaBottomBar(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalNovaPalette.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val barShape = RoundedCornerShape(36.dp)
    val pillShape = RoundedCornerShape(50)
    val barHeight = 62.dp
    val hPad = 6.dp
    val selectedIndex = tabItems.indexOfFirst { it.index == selected }.coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().height(barHeight),
        contentAlignment = Alignment.Center,
    ) {
        // Unselected slots are compact icon capsules; the selected slot expands for its localized label.
        val unselectedWidth = (maxWidth * 0.135f).coerceIn(42.dp, 52.dp)
        val selectedWidth = (maxWidth - hPad * 2 - unselectedWidth * (tabItems.size - 1)).coerceAtLeast(96.dp)
        val animatedWidths = tabItems.map { item ->
            animateDpAsState(
                targetValue = if (item.index == selected) selectedWidth else unselectedWidth,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 380f),
                label = "navSlot${item.index}",
            )
        }
        val animatedColors = tabItems.map { item ->
            animateColorAsState(
                targetValue = if (item.index == selected) palette.text else palette.secondary,
                animationSpec = tween(220),
                label = "navTint${item.index}",
            )
        }
        val currentWidths = animatedWidths.map { it.value }
        val indicatorWidth = currentWidths[selectedIndex]
        val preceding = if (rtl) {
            currentWidths.drop(selectedIndex + 1).fold(0.dp) { acc, w -> acc + w }
        } else {
            currentWidths.take(selectedIndex).fold(0.dp) { acc, w -> acc + w }
        }
        val indicatorX = hPad + preceding
        val rowWidth = currentWidths.fold(0.dp) { acc, w -> acc + w } + hPad * 2

        Box(
            modifier = Modifier
                .width(rowWidth)
                .height(barHeight)
                .clip(barShape)
                .background(CreamSurface)
                .border(1.dp, OutlineSoft, barShape),
        ) {
            // Sliding "lens": position and width are derived from the per-slot animated widths, so it
            // glides + stretches with a spring instead of snapping the accent onto the new tab.
            Box(
                modifier = Modifier
                    .offset(x = indicatorX, y = 5.dp)
                    .width(indicatorWidth)
                    .height(barHeight - 10.dp)
                    .clip(pillShape)
                    .background(palette.peach),
            )
            Row(
                modifier = Modifier.fillMaxHeight().padding(horizontal = hPad, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabItems.forEachIndexed { index, item ->
                    val isSelected = index == selectedIndex
                    Row(
                        modifier = Modifier
                            .width(animatedWidths[index].value)
                            .fillMaxHeight()
                            .clip(pillShape)
                            .clickable { onSelect(item.index) }
                            .padding(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = animatedColors[index].value,
                            modifier = Modifier.size(22.dp),
                        )
                        AnimatedVisibility(
                            visible = isSelected,
                            enter = fadeIn(tween(220, delayMillis = 90)) + expandHorizontally(tween(260), expandFrom = Alignment.Start),
                            exit = fadeOut(tween(110)) + shrinkHorizontally(tween(160), shrinkTowards = Alignment.Start),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette.text,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ page backdrop

@Composable
private fun PageBackdrop(style: PageStyle, palette: NovaPalette) {
    val image = style.backgroundImage.trim()
    val dim = style.backgroundDim.coerceIn(0f, 0.85f)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        when {
            image.startsWith("file:") -> {
                val path = image.removePrefix("file:")
                val bitmap = remember(path) { decodeBackground(path) }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                    // Keep text readable over arbitrary photos: wash the image with
                    // the page background in light mode and darken it in dark mode.
                    val veilAlpha = if (palette.dark) {
                        (0.42f + dim * 0.55f).coerceAtMost(0.92f)
                    } else {
                        (0.62f + dim * 0.35f).coerceAtMost(0.94f)
                    }
                    val veilColor = if (palette.dark) Color.Black else palette.background
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(veilColor.copy(alpha = veilAlpha)),
                    )
                }
            }
            image == "aurora" -> BackdropGradient(
                alpha = 1f - dim,
                colors = listOf(palette.background, palette.peach, palette.mist, palette.background),
            )
            image == "sunset" -> BackdropGradient(
                alpha = 1f - dim,
                colors = listOf(palette.peachSoft, palette.rose, palette.lilac, palette.background),
            )
            image == "mint" -> BackdropGradient(
                alpha = 1f - dim,
                colors = listOf(palette.mist, palette.sage, palette.background, palette.peachSoft),
            )
            image == "night" -> BackdropGradient(
                alpha = 1f - dim,
                colors = listOf(Color(0xFF0B1024), Color(0xFF1B1B46), Color(0xFF3A2D63), Color(0xFF151326)),
            )
            image == "paper" -> PaperBackdrop(palette, alpha = 1f - dim)
            image == "grid" -> GridBackdrop(palette, alpha = 1f - dim)
        }
    }
}

private fun decodeBackground(path: String): android.graphics.Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    var longest = maxOf(bounds.outWidth, bounds.outHeight)
    while (longest / sample > 1600) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

@Composable
private fun BackdropGradient(alpha: Float, colors: List<Color>) {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .alpha(alpha),
    ) {
        drawRect(
            brush = Brush.linearGradient(
                colors = colors,
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height * 1.15f),
            ),
        )
    }
}

@Composable
private fun PaperBackdrop(palette: NovaPalette, alpha: Float) {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .alpha(alpha),
    ) {
        drawRect(palette.background)
        val step: Dp = 26.dp
        val gap = step.toPx()
        val dot = 1.4.dp.toPx()
        val col = palette.secondary.copy(alpha = 0.16f)
        var y = gap / 2f
        while (y < size.height) {
            var x = gap / 2f
            while (x < size.width) {
                drawCircle(col, radius = dot, center = Offset(x, y))
                x += gap
            }
            y += gap
        }
    }
}

@Composable
private fun GridBackdrop(palette: NovaPalette, alpha: Float) {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .alpha(alpha),
    ) {
        drawRect(palette.background)
        val gap = 34.dp.toPx()
        val line = palette.primary.copy(alpha = 0.16f)
        var x = 0f
        while (x < size.width) {
            drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.2f)
            x += gap
        }
        var y = 0f
        while (y < size.height) {
            drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.2f)
            y += gap
        }
        drawCircle(
            color = palette.primary.copy(alpha = 0.07f),
            radius = size.minDimension * 0.42f,
            center = Offset(size.width * 0.85f, size.height * 0.12f),
            style = Stroke(width = 28.dp.toPx()),
        )
    }
}
