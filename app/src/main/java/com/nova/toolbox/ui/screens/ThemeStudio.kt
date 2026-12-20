package com.nova.toolbox.ui.screens

import android.content.Context
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.toolbox.NovaGraph
import com.nova.toolbox.data.AppearanceSettings
import com.nova.toolbox.data.PageStyle
import com.nova.toolbox.ui.components.BrandIcon
import com.nova.toolbox.ui.components.NovaCard
import com.nova.toolbox.ui.components.NovaPrimaryButton
import com.nova.toolbox.ui.components.NovaSwitch
import com.nova.toolbox.ui.components.NovaTextField
import com.nova.toolbox.ui.components.PillButton
import com.nova.toolbox.ui.components.copyBrandIconToFiles
import com.nova.toolbox.ui.components.requestBrandShortcut
import com.nova.toolbox.ui.theme.Caramel
import com.nova.toolbox.ui.theme.CreamBg
import com.nova.toolbox.ui.theme.CreamMuted
import com.nova.toolbox.ui.theme.CreamSurface
import com.nova.toolbox.ui.theme.Espresso
import com.nova.toolbox.ui.theme.Ink
import com.nova.toolbox.ui.theme.Mocha
import com.nova.toolbox.ui.theme.NovaPalette
import com.nova.toolbox.ui.theme.NovaPaletteSeed
import com.nova.toolbox.ui.theme.NovaPaletteSeeds
import com.nova.toolbox.ui.theme.NovaPageIds
import com.nova.toolbox.ui.theme.OutlineSoft
import com.nova.toolbox.ui.theme.ResolvedPage
import com.nova.toolbox.ui.theme.backgroundLabel
import com.nova.toolbox.ui.theme.colorToHex
import com.nova.toolbox.ui.theme.decodeLocalImage
import com.nova.toolbox.ui.theme.densityLabel
import com.nova.toolbox.ui.theme.pageLabel
import com.nova.toolbox.ui.theme.parseHexColor
import com.nova.toolbox.ui.theme.resolvePageAppearance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// Preset swatch palette used inside the per-slot picker dialogs. Wrapped in a grid, never horizontally scrolled.
private val LIGHT_BG_SWATCHES = listOf("#F8F3EB", "#FFF9F3", "#F3F6FB", "#F1F8F6", "#FAF6EE", "#FFF4F6", "#F7F3FC", "#F3F5F7", "#FDF6EC", "#EEF6F4")
private val DARK_BG_SWATCHES = listOf("#14110F", "#101620", "#0D1918", "#10180F", "#181711", "#1D1115", "#17111F", "#12101C", "#1C2230", "#0B0F14")
private val LIGHT_CARD_SWATCHES = listOf("#FFFFFF", "#FFFCF7", "#FFF4E9", "#FBE8D8", "#F6E8C8", "#EEF4FA", "#EEF7F2", "#F6EEF8", "#FDECEF", "#F2EBE0")
private val DARK_CARD_SWATCHES = listOf("#1F1A17", "#28221E", "#32251E", "#2B211A", "#1C2530", "#1C2A25", "#262033", "#2F1F22", "#2A2420", "#171D28")
private val ACCENT_SWATCHES = listOf("#C97B4A", "#E0664F", "#D99A3E", "#8A9A46", "#4F9D62", "#2F9D94", "#4D86D9", "#7A63D9", "#D45C9A", "#66798B")
private val HERO_SWATCHES = listOf("#2C2420", "#352A23", "#1F2937", "#312E81", "#22382E", "#3A2D63", "#3F2A2A", "#101820", "#1B2440", "#2E2320")

private enum class StyleSlot(
    val title: String,
    val hint: String,
    val allowImage: Boolean,
    val isHero: Boolean = false,
) {
    BACKGROUND("页面背景", "背景颜色、渐变或相册图片", true),
    CARD("主卡片（矩形）", "主要卡片的颜色或图片", true),
    CARD_ALT("次级卡片 / 色块", "状态块与次级卡片的颜色或图片", true),
    HERO("深色卡片（英雄区）", "顶部深色卡片：请选较深的颜色或图片", true, isHero = true),
    ACCENT("强调色", "按钮、选中态与强调文字", false),
}

private enum class StudioPane { BRAND, DENSITY, GLOBAL_ACCENT }

private fun slotColorField(style: PageStyle, slot: StyleSlot): String = when (slot) {
    StyleSlot.BACKGROUND -> style.background
    StyleSlot.CARD -> style.card
    StyleSlot.CARD_ALT -> style.cardAlt
    StyleSlot.HERO -> style.hero
    StyleSlot.ACCENT -> style.accent
}

private fun slotImageField(style: PageStyle, slot: StyleSlot): String = when (slot) {
    StyleSlot.BACKGROUND -> style.backgroundImage
    StyleSlot.CARD -> style.cardImage
    StyleSlot.CARD_ALT -> style.cardAltImage
    StyleSlot.HERO -> style.heroImage
    StyleSlot.ACCENT -> ""
}

private fun defaultColorFor(slot: StyleSlot, palette: NovaPalette): Color = when (slot) {
    StyleSlot.BACKGROUND -> palette.background
    StyleSlot.CARD -> palette.surface
    StyleSlot.CARD_ALT -> palette.peachSoft
    StyleSlot.HERO -> palette.ink
    StyleSlot.ACCENT -> palette.primary
}

private fun applyColorField(style: PageStyle, slot: StyleSlot, hex: String): PageStyle = when (slot) {
    StyleSlot.BACKGROUND -> style.copy(background = hex)
    StyleSlot.CARD -> style.copy(card = hex)
    StyleSlot.CARD_ALT -> style.copy(cardAlt = hex)
    StyleSlot.HERO -> style.copy(hero = hex)
    StyleSlot.ACCENT -> style.copy(accent = hex)
}

private fun clearImageField(style: PageStyle, slot: StyleSlot): PageStyle = when (slot) {
    StyleSlot.BACKGROUND -> style.copy(backgroundImage = "")
    StyleSlot.CARD -> style.copy(cardImage = "")
    StyleSlot.CARD_ALT -> style.copy(cardAltImage = "")
    StyleSlot.HERO -> style.copy(heroImage = "")
    StyleSlot.ACCENT -> style
}

private fun hasAnyOverride(style: PageStyle): Boolean =
    style.background.isNotBlank() || style.card.isNotBlank() || style.cardAlt.isNotBlank() ||
        style.accent.isNotBlank() || style.hero.isNotBlank() || style.backgroundImage.isNotBlank() ||
        style.cardImage.isNotBlank() || style.cardAltImage.isNotBlank() || style.heroImage.isNotBlank() ||
        style.density != "cozy"

@Composable
fun ThemeStudioDialog(onDismiss: () -> Unit) {
    val repo = NovaGraph.repo
    val data by repo.data.collectAsStateWithLifecycle()
    val appearance = data.appearance
    val systemDark = isSystemInDarkTheme()
    var selectedPage by rememberSaveable { mutableStateOf("home") }
    var activeSlot by remember { mutableStateOf<StyleSlot?>(null) }
    var activePane by remember { mutableStateOf<StudioPane?>(null) }
    val resolved = resolvePageAppearance(appearance, selectedPage, systemDark)
    val context = LocalContext.current

    BackHandler(enabled = activeSlot != null || activePane != null) {
        activeSlot = null
        activePane = null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CreamBg),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                val slot = activeSlot
                val pane = activePane
                when {
                    slot != null -> key(slot, selectedPage) {
                        SlotPickerPage(
                            slot = slot,
                            pageId = selectedPage,
                            appearance = appearance,
                            resolvedPalette = resolved.palette,
                            pageIsDark = resolved.effectiveDark,
                            defaultColor = defaultColorFor(slot, resolved.palette),
                            onApply = { newStyle ->
                                repo.updateAppearance(null) { app ->
                                    app.copy(pages = app.pages + (selectedPage to newStyle))
                                }
                                activeSlot = null
                            },
                            onDismiss = { activeSlot = null },
                        )
                    }
                    pane == StudioPane.GLOBAL_ACCENT -> GlobalAccentPage(
                        appearance = appearance,
                        defaultColor = resolved.palette.primary,
                        onApply = { hex ->
                            repo.updateAppearance(null) { it.copy(paletteId = "custom", customAccent = hex) }
                            Toast.makeText(context, "已应用自定义强调色 $hex", Toast.LENGTH_SHORT).show()
                            activePane = null
                        },
                        onDismiss = { activePane = null },
                    )
                    pane == StudioPane.BRAND -> BrandStudioPage(
                        appearance = appearance,
                        onApply = { name, iconRef ->
                            repo.updateAppearance(null) { it.copy(brandName = name.ifBlank { "Nova" }, brandIcon = iconRef) }
                            Toast.makeText(context, "已保存软件名称与图标", Toast.LENGTH_SHORT).show()
                            activePane = null
                        },
                        onDismiss = { activePane = null },
                    )
                    pane == StudioPane.DENSITY -> DensityPickerPage(
                        pageId = selectedPage,
                        current = resolved.style.density,
                        onApply = { density ->
                            repo.updateAppearance(null) { app ->
                                val cur = app.pages[selectedPage] ?: PageStyle()
                                app.copy(pages = app.pages + (selectedPage to cur.copy(density = density)))
                            }
                            activePane = null
                        },
                        onDismiss = { activePane = null },
                    )
                    else -> StudioMainContent(
                        appearance = appearance,
                        selectedPage = selectedPage,
                        resolved = resolved,
                        onSelectPage = { selectedPage = it },
                        onOpenSlot = { activeSlot = it },
                        onOpenPane = { activePane = it },
                        onDismiss = onDismiss,
                    )
                }
            }
        }
    }
}


/** Standalone entry (Settings → 软件名称与图标) so branding can be edited without opening the theme studio. */
@Composable
fun BrandStudioDialog(onDismiss: () -> Unit) {
    val repo = NovaGraph.repo
    val data by repo.data.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(CreamBg)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                BrandStudioPage(
                    appearance = data.appearance,
                    onApply = { name, iconRef ->
                        repo.updateAppearance(null) { it.copy(brandName = name.ifBlank { "Nova" }, brandIcon = iconRef) }
                        Toast.makeText(context, "已保存软件名称与图标", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    },
                    onDismiss = onDismiss,
                )
            }
        }
    }
}

/** Copies the current (custom or default) brand icon to Pictures/Nova for launcher/theme pickers. */
private fun exportBrandIconToGallery(context: Context, iconRef: String): String? = runCatching {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val bitmap: Bitmap = if (iconRef.startsWith("file:")) {
        BitmapFactory.decodeFile(iconRef.removePrefix("file:")) ?: return null
    } else {
        BitmapFactory.decodeResource(context.resources, com.nova.toolbox.R.drawable.brand_default) ?: return null
    }
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "nova_icon_${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Nova")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    resolver.openOutputStream(uri)?.use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        ?: return null
    val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
    resolver.update(uri, done, null, null)
    uri.toString()
}.getOrNull()

// ====================================================================== main studio

@Composable
private fun StudioMainContent(
    appearance: AppearanceSettings,
    selectedPage: String,
    resolved: ResolvedPage,
    onSelectPage: (String) -> Unit,
    onOpenSlot: (StyleSlot) -> Unit,
    onOpenPane: (StudioPane) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val repo = NovaGraph.repo
    val brand = appearance.brandName.trim().ifBlank { "Nova" }
    Column(modifier = Modifier.fillMaxSize()) {
        StudioHeader(
            title = "主题与配色",
            subtitle = "给 $brand 换心情：每一页都能独立设置背景、卡片与排版",
            onBack = onDismiss,
            backIcon = Icons.Rounded.Close,
            backDescription = "关闭主题设置",
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ---------------------------------------------------- mode
            StudioCard(title = "外观模式", subtitle = "深色、浅色，或跟随系统") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (id, label) ->
                        PillButton(
                            text = label,
                            selected = appearance.mode == id,
                            onClick = { repo.updateAppearance(null) { it.copy(mode = id) } },
                            modifier = Modifier.weight(1f),
                            containerColor = CreamMuted,
                        )
                    }
                }
            }

            // ---------------------------------------------------- palette
            StudioCard(title = "基础配色", subtitle = "点一个色板，背景、卡片与强调色一起变化") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    NovaPaletteSeeds.chunked(5).forEach { rowSeeds ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            rowSeeds.forEach { seed ->
                                SeedSwatch(
                                    seed = seed,
                                    selected = appearance.paletteId == seed.id,
                                    pageIsDark = resolved.effectiveDark,
                                    onClick = {
                                        repo.updateAppearance(null) { it.copy(paletteId = seed.id, customAccent = "") }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(5 - rowSeeds.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val customAccent = parseHexColor(appearance.customAccent)
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(customAccent ?: resolved.palette.primary)
                                .border(
                                    width = if (appearance.paletteId == "custom") 2.5.dp else 1.dp,
                                    color = if (appearance.paletteId == "custom") Ink else OutlineSoft,
                                    shape = CircleShape,
                                ),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("自定义强调色", style = MaterialTheme.typography.titleSmall, color = Espresso)
                            Text(
                                if (appearance.paletteId == "custom") "当前 ${appearance.customAccent}" else "调色盘 · 十六进制颜色代码",
                                style = MaterialTheme.typography.bodySmall,
                                color = Mocha,
                            )
                        }
                        PillButton(
                            text = "选择颜色",
                            icon = Icons.Rounded.Palette,
                            selected = appearance.paletteId == "custom",
                            onClick = { onOpenPane(StudioPane.GLOBAL_ACCENT) },
                            containerColor = CreamMuted,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("每日刷新", style = MaterialTheme.typography.bodyLarge, color = Espresso, fontWeight = FontWeight.Medium)
                            Text("每天按日期轮换一组基础配色", style = MaterialTheme.typography.bodySmall, color = Mocha)
                        }
                        NovaSwitch(
                            checked = appearance.dailyRefresh,
                            onCheckedChange = { checked -> repo.updateAppearance(null) { it.copy(dailyRefresh = checked) } },
                        )
                    }
                }
            }

            // ---------------------------------------------------- per-page customization
            StudioCard(title = "页面独立自定义", subtitle = "每个页面各自拥有背景、卡片（矩形）配色、图片与排版，点入口逐项调整") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NovaPageIds.take(3).forEach { id ->
                            val custom = appearance.pages[id]?.let { hasAnyOverride(it) } ?: false
                            PillButton(
                                text = pageLabel(id) + if (custom) " •" else "",
                                selected = selectedPage == id,
                                onClick = { onSelectPage(id) },
                                containerColor = CreamMuted,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NovaPageIds.drop(3).forEach { id ->
                            val custom = appearance.pages[id]?.let { hasAnyOverride(it) } ?: false
                            PillButton(
                                text = pageLabel(id) + if (custom) " •" else "",
                                selected = selectedPage == id,
                                onClick = { onSelectPage(id) },
                                containerColor = CreamMuted,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    Column {
                        StyleSlot.values().forEach { slot ->
                            StyleOptionRow(
                                slot = slot,
                                style = resolved.style,
                                palette = resolved.palette,
                                onClick = { onOpenSlot(slot) },
                            )
                            HorizontalDivider(color = OutlineSoft.copy(alpha = 0.7f))
                        }
                        LayoutOptionRow(
                            density = resolved.style.density,
                            onClick = { onOpenPane(StudioPane.DENSITY) },
                        )
                    }

                    PillButton(
                        text = "重置「${pageLabel(selectedPage)}」页面",
                        icon = Icons.Rounded.RestartAlt,
                        onClick = {
                            repo.updateAppearance(null) { it.copy(pages = it.pages - selectedPage) }
                            Toast.makeText(context, "已重置「${pageLabel(selectedPage)}」页面", Toast.LENGTH_SHORT).show()
                        },
                        containerColor = CreamMuted,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // ---------------------------------------------------- brand name & icon
            StudioCard(title = "软件名称与图标", subtitle = "自定义应用内的标题与图标；也可以固定一个自定义桌面快捷方式") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BrandIcon(iconRef = appearance.brandIcon, size = 52.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(brand, style = MaterialTheme.typography.titleMedium, color = Espresso, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (appearance.brandIcon.startsWith("file:")) "正在使用自定义图标" else "正在使用默认图标",
                            style = MaterialTheme.typography.bodySmall,
                            color = Mocha,
                        )
                    }
                    PillButton(
                        text = "自定义",
                        selected = true,
                        onClick = { onOpenPane(StudioPane.BRAND) },
                    )
                }
            }

            // ---------------------------------------------------- reset all
            StudioCard(
                title = "恢复原版",
                subtitle = "外观模式、基础配色、所有页面的背景/矩形/图片/排版，以及软件名称与图标都会恢复默认；节点、订阅、路由与 AI 配置不受影响。",
            ) {
                NovaPrimaryButton(
                    text = "一键重置原版",
                    icon = Icons.Rounded.RestartAlt,
                    onClick = {
                        repo.updateAppearance(null) { AppearanceSettings() }
                        Toast.makeText(context, "已恢复原版外观", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StudioHeader(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    backIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.AutoMirrored.Rounded.ArrowBack,
    backDescription: String = "返回",
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(backIcon, contentDescription = backDescription, tint = Espresso)
        }
        Spacer(Modifier.width(2.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = Espresso, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Mocha,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StudioCard(
    title: String = "",
    subtitle: String? = null,
    content: @Composable () -> Unit,
) {
    NovaCard(corner = 26.dp, padding = 16.dp) {
        if (title.isNotBlank()) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Espresso, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Mocha)
            }
            Spacer(Modifier.height(12.dp))
        }
        content()
    }
}

@Composable
private fun SeedSwatch(
    seed: NovaPaletteSeed,
    selected: Boolean,
    pageIsDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(seed.accent)
                .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) Ink else OutlineSoft,
                    shape = CircleShape,
                ),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.42f)
                    .background(if (pageIsDark) seed.darkSurface else seed.lightSurface),
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "当前配色",
                    tint = if (seed.accent.luminance() > 0.5f) Color(0xFF2C2420) else Color.White,
                    modifier = Modifier
                        .size(18.dp)
                        .align(Alignment.Center),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = seed.label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) Espresso else Mocha,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StyleOptionRow(
    slot: StyleSlot,
    style: PageStyle,
    palette: NovaPalette,
    onClick: () -> Unit,
) {
    val rawColor = slotColorField(style, slot)
    val effective = parseHexColor(rawColor) ?: defaultColorFor(slot, palette)
    val imageRef = slotImageField(style, slot)
    val hasCustomImage = imageRef.startsWith("file:")
    val thumbnail = remember(imageRef) { if (hasCustomImage) decodeLocalImage(imageRef, 160) else null }
    val subtitle = when {
        hasCustomImage -> "已上传图片"
        slot == StyleSlot.BACKGROUND && imageRef.isNotBlank() -> "${backgroundLabel(imageRef)}渐变 · ${colorToHex(effective)}"
        rawColor.isBlank() -> "跟随主题 · ${colorToHex(effective)}"
        else -> colorToHex(effective)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(effective)
                .border(1.dp, OutlineSoft, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(slot.title, style = MaterialTheme.typography.titleSmall, color = Espresso)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Mocha, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Mocha, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun LayoutOptionRow(density: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CreamMuted)
                .border(1.dp, OutlineSoft, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Palette, contentDescription = null, tint = Caramel, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("页面排版", style = MaterialTheme.typography.titleSmall, color = Espresso)
            Text("当前：${densityLabel(density)}（紧凑 / 舒适 / 宽松）", style = MaterialTheme.typography.bodySmall, color = Mocha)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Mocha, modifier = Modifier.size(20.dp))
    }
}

// ====================================================================== slot picker

@Composable
private fun SlotPickerPage(
    slot: StyleSlot,
    pageId: String,
    appearance: AppearanceSettings,
    resolvedPalette: NovaPalette,
    pageIsDark: Boolean,
    defaultColor: Color,
    onApply: (PageStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialStyle = remember(slot, pageId) { appearance.pages[pageId] ?: PageStyle() }
    var draft by remember(slot, pageId) { mutableStateOf(initialStyle) }
    val initialRaw = remember(slot, pageId) { slotColorField(initialStyle, slot) }
    val initialColor = remember(slot, pageId) { parseHexColor(initialRaw) ?: defaultColor }
    val initialHsv = remember(slot, pageId) { colorToHsvArray(initialColor) }
    var hue by remember(slot, pageId) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(slot, pageId) { mutableFloatStateOf(initialHsv[1]) }
    var value by remember(slot, pageId) { mutableFloatStateOf(initialHsv[2]) }
    var overridden by remember(slot, pageId) { mutableStateOf(initialRaw.isNotBlank()) }
    var hex by remember(slot, pageId) { mutableStateOf(colorToHex(initialColor)) }
    var hexError by remember(slot, pageId) { mutableStateOf<String?>(null) }

    val currentColor = hsvToColor(hue, saturation, value)
    fun setFromHsv(h: Float, s: Float, v: Float) {
        hue = h
        saturation = s
        value = v
        hex = colorToHex(hsvToColor(h, s, v))
        overridden = true
        hexError = null
    }
    fun setFromColor(color: Color) {
        val hsv = colorToHsvArray(color)
        hue = hsv[0]
        saturation = hsv[1]
        value = hsv[2]
        hex = colorToHex(color)
        overridden = true
        hexError = null
    }

    val imageRef = slotImageField(draft, slot)
    val hasImage = imageRef.startsWith("file:")
    val imagePreview = remember(imageRef) { if (hasImage) decodeLocalImage(imageRef, 640) else null }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val saved = copyDownscaledImage(context, uri, "${slot.name.lowercase()}_${pageId}", 1400)
                if (saved != null) {
                    val ref = "file:$saved"
                    draft = when (slot) {
                        StyleSlot.BACKGROUND -> draft.copy(backgroundImage = ref)
                        StyleSlot.CARD -> draft.copy(cardImage = ref)
                        StyleSlot.CARD_ALT -> draft.copy(cardAltImage = ref)
                        StyleSlot.HERO -> draft.copy(heroImage = ref)
                        StyleSlot.ACCENT -> draft
                    }
                    Toast.makeText(context, "图片已加入，点「应用」后生效", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "无法读取这张图片", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val heroTooLight = slot.isHero && overridden && currentColor.luminance() > 0.55f
    val canApply = hex.length == 7 && hexError == null && !heroTooLight

    val presetColors = when (slot) {
        StyleSlot.BACKGROUND -> if (pageIsDark) DARK_BG_SWATCHES + LIGHT_BG_SWATCHES.take(4) else LIGHT_BG_SWATCHES + DARK_BG_SWATCHES.take(4)
        StyleSlot.CARD, StyleSlot.CARD_ALT -> if (pageIsDark) DARK_CARD_SWATCHES + LIGHT_CARD_SWATCHES.take(3) else LIGHT_CARD_SWATCHES + DARK_CARD_SWATCHES.take(3)
        StyleSlot.HERO -> HERO_SWATCHES
        StyleSlot.ACCENT -> ACCENT_SWATCHES
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioHeader(title = "${slot.title} · ${pageLabel(pageId)}", subtitle = slot.hint, onBack = onDismiss, backDescription = "返回主题设置")
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StudioCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(currentColor)
                            .border(1.dp, OutlineSoft, RoundedCornerShape(16.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("当前选择", style = MaterialTheme.typography.labelMedium, color = Mocha)
                        Text(
                            if (overridden) hex else "跟随主题 · ${colorToHex(defaultColor)}",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                            color = Espresso,
                        )
                    }
                    PillButton(
                        text = "跟随主题",
                        selected = !overridden,
                        onClick = {
                            overridden = false
                            val hsv = colorToHsvArray(defaultColor)
                            hue = hsv[0]
                            saturation = hsv[1]
                            value = hsv[2]
                            hex = colorToHex(defaultColor)
                            hexError = null
                        },
                        containerColor = CreamMuted,
                    )
                }
            }

            StudioCard(title = "调色盘", subtitle = "在上方色块里拖动选饱和度与明度，在下方彩虹条里选色相") {
                HsvColorPicker(
                    hue = hue,
                    saturation = saturation,
                    value = value,
                    onChange = { h, s, v -> setFromHsv(h, s, v) },
                )
                Spacer(Modifier.height(12.dp))
                NovaTextField(
                    value = hex,
                    onValueChange = { raw ->
                        val cleaned = raw.trim().trimStart('#')
                            .filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
                            .uppercase()
                            .take(6)
                        hex = "#$cleaned"
                        if (cleaned.length == 6) {
                            val color = parseHexColor(cleaned)
                            if (color != null) {
                                val hsv = colorToHsvArray(color)
                                hue = hsv[0]
                                saturation = hsv[1]
                                value = hsv[2]
                                overridden = true
                                hexError = null
                            }
                        } else {
                            hexError = "请输入 6 位十六进制颜色（例如 4D6FC0）"
                        }
                    },
                    label = "十六进制颜色代码",
                    placeholder = "#RRGGBB",
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii,
                )
                if (hexError != null) {
                    Text(hexError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = com.nova.toolbox.ui.theme.Danger)
                }
                if (heroTooLight) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "深色卡片需要较深的颜色（建议 #2C2420、#1F2937、#312E81），否则白色文字会看不清。",
                        style = MaterialTheme.typography.bodySmall,
                        color = com.nova.toolbox.ui.theme.Danger,
                    )
                }
            }

            StudioCard(title = "预设颜色", subtitle = "点选即可套用，也可以继续用上面的调色盘微调") {
                PresetSwatchesGrid(
                    colors = presetColors,
                    selectedHex = if (overridden) colorToHex(currentColor) else null,
                    onSelect = { swatch ->
                        parseHexColor(swatch)?.let { setFromColor(it) }
                    },
                    columns = 5,
                )
            }

            if (slot.allowImage) {
                StudioCard(
                    title = if (slot == StyleSlot.BACKGROUND) "背景图 / 渐变" else "卡片图片",
                    subtitle = when (slot) {
                        StyleSlot.BACKGROUND -> "可以使用内置渐变，或从相册上传一张背景图"
                        else -> "给这一类矩形换上相册图片；图片上会叠一层半透明遮罩，保证文字清晰可读"
                    },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (slot == StyleSlot.BACKGROUND) {
                            val options = listOf("" to "无", "aurora" to "极光", "sunset" to "日落", "mint" to "薄荷", "night" to "星夜", "paper" to "纸纹", "grid" to "网格")
                            options.chunked(4).forEach { rowOptions ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rowOptions.forEach { (id, label) ->
                                        PillButton(
                                            text = label,
                                            selected = imageRef == id,
                                            onClick = { draft = draft.copy(backgroundImage = id) },
                                            containerColor = CreamMuted,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(4 - rowOptions.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton(
                                text = if (hasImage) "更换相册图片" else if (slot == StyleSlot.BACKGROUND) "从相册选择背景图" else "从相册选择图片",
                                selected = false,
                                onClick = {
                                    runCatching { picker.launch("image/*") }
                                        .onFailure { Toast.makeText(context, "无法打开相册", Toast.LENGTH_SHORT).show() }
                                },
                                containerColor = CreamMuted,
                                modifier = Modifier.weight(1f),
                            )
                            if (hasImage || (slot == StyleSlot.BACKGROUND && imageRef.isNotBlank())) {
                                PillButton(
                                    text = "移除图片",
                                    selected = false,
                                    onClick = { draft = clearImageField(draft, slot) },
                                    containerColor = CreamMuted,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        if (slot == StyleSlot.BACKGROUND) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "遮罩 ${(draft.backgroundDim.coerceIn(0f, 0.85f) * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Mocha,
                                    modifier = Modifier.width(76.dp),
                                )
                                androidx.compose.material3.Slider(
                                    value = draft.backgroundDim.coerceIn(0f, 0.85f),
                                    onValueChange = { v -> draft = draft.copy(backgroundDim = v) },
                                    valueRange = 0f..0.85f,
                                    modifier = Modifier.weight(1f),
                                    colors = androidx.compose.material3.SliderDefaults.colors(
                                        thumbColor = Caramel,
                                        activeTrackColor = Caramel,
                                        inactiveTrackColor = CreamMuted,
                                    ),
                                )
                            }
                        }
                        if (hasImage && imagePreview != null) {
                            Image(
                                bitmap = imagePreview,
                                contentDescription = "图片预览",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(130.dp)
                                    .clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                }
            }

            NovaPrimaryButton(
                text = "应用",
                enabled = canApply,
                onClick = {
                    val finalHex = if (overridden) colorToHex(currentColor) else ""
                    onApply(applyColorField(draft, slot, finalHex))
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

// ====================================================================== simple pages

@Composable
private fun DensityPickerPage(
    pageId: String,
    current: String,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableStateOf(current.ifBlank { "cozy" }) }
    val options = listOf(
        Triple("compact", "紧凑", "整体缩小，卡片与文字更紧凑，一屏能放下更多内容。"),
        Triple("cozy", "舒适", "默认比例，在留白与信息密度之间取得平衡。"),
        Triple("spacious", "宽松", "整体放大，卡片更大、间距更舒展。"),
    )
    Column(modifier = Modifier.fillMaxSize()) {
        StudioHeader(title = "页面排版 · ${pageLabel(pageId)}", subtitle = "只影响「${pageLabel(pageId)}」这一页的密度，不会改动其他页面", onBack = onDismiss)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            options.forEach { (id, label, description) ->
                val isSelected = selected == id
                NovaCard(
                    color = if (isSelected) resolvedAccentContainer() else CreamSurface,
                    corner = 22.dp,
                    padding = 16.dp,
                    border = !isSelected,
                    onClick = { selected = id },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) Ink else CreamMuted)
                                .border(1.dp, if (isSelected) Ink else OutlineSoft, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Icon(Icons.Rounded.Check, contentDescription = "已选中", tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.titleMedium, color = Espresso)
                            Text(description, style = MaterialTheme.typography.bodySmall, color = Mocha)
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            NovaPrimaryButton(text = "应用", onClick = { onApply(selected) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun resolvedAccentContainer(): Color {
    // A soft accent tint that stays readable in both light and dark palettes.
    val palette = com.nova.toolbox.ui.theme.LocalNovaPalette.current
    return palette.peach
}

@Composable
private fun GlobalAccentPage(
    appearance: AppearanceSettings,
    defaultColor: Color,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val initial = remember { parseHexColor(appearance.customAccent) ?: defaultColor }
    val hsv = remember { colorToHsvArray(initial) }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    var hex by remember { mutableStateOf(colorToHex(initial)) }
    var hexError by remember { mutableStateOf<String?>(null) }
    val current = hsvToColor(hue, saturation, value)
    val valid = hex.length == 7 && hexError == null
    Column(modifier = Modifier.fillMaxSize()) {
        StudioHeader(title = "自定义强调色", subtitle = "全局调色盘：按钮、选中态和强调色会使用这个颜色；页面里单独设置的强调色仍然优先", onBack = onDismiss)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StudioCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)).background(current).border(1.dp, OutlineSoft, RoundedCornerShape(16.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("当前自定义强调色", style = MaterialTheme.typography.labelMedium, color = Mocha)
                        Text(hex, style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace), color = Espresso)
                    }
                }
            }
            StudioCard(title = "调色盘", subtitle = "拖动选饱和度 / 明度，彩虹条选色相；或者直接输入十六进制代码") {
                HsvColorPicker(
                    hue = hue,
                    saturation = saturation,
                    value = value,
                    onChange = { h, s, v ->
                        hue = h
                        saturation = s
                        value = v
                        hex = colorToHex(hsvToColor(h, s, v))
                        hexError = null
                    },
                )
                Spacer(Modifier.height(12.dp))
                NovaTextField(
                    value = hex,
                    onValueChange = { raw ->
                        val cleaned = raw.trim().trimStart('#')
                            .filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
                            .uppercase()
                            .take(6)
                        hex = "#$cleaned"
                        if (cleaned.length == 6) {
                            parseHexColor(cleaned)?.let {
                                val newHsv = colorToHsvArray(it)
                                hue = newHsv[0]
                                saturation = newHsv[1]
                                value = newHsv[2]
                                hexError = null
                            }
                        } else {
                            hexError = "请输入 6 位十六进制颜色（例如 4D6FC0）"
                        }
                    },
                    label = "十六进制颜色代码",
                    placeholder = "#RRGGBB",
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii,
                )
                if (hexError != null) {
                    Text(hexError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = com.nova.toolbox.ui.theme.Danger)
                }
            }
            StudioCard(title = "预设强调色") {
                PresetSwatchesGrid(
                    colors = ACCENT_SWATCHES,
                    selectedHex = hex,
                    onSelect = { swatch ->
                        parseHexColor(swatch)?.let { color ->
                            val newHsv = colorToHsvArray(color)
                            hue = newHsv[0]
                            saturation = newHsv[1]
                            value = newHsv[2]
                            hex = colorToHex(color)
                            hexError = null
                        }
                    },
                    columns = 5,
                )
            }
            NovaPrimaryButton(text = "应用强调色", enabled = valid, onClick = { onApply(colorToHex(current)) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun BrandStudioPage(
    appearance: AppearanceSettings,
    onApply: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(appearance.brandName.ifBlank { "Nova" }) }
    var iconRef by remember { mutableStateOf(appearance.brandIcon) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val saved = copyBrandIconToFiles(context, uri)
                if (saved != null) {
                    iconRef = "file:$saved"
                    Toast.makeText(context, "图标已更新，别忘了点「保存名称与图标」", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "无法读取这张图片", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        StudioHeader(title = "软件名称与图标", subtitle = "自定义显示在 Nova 里的标题和头像，也可以把同样的名称与图片固定到桌面", onBack = onDismiss)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StudioCard(title = "名称与图标预览", subtitle = "无需重启，保存后首页与 AI 标题立即更新") {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    BrandIcon(iconRef = iconRef, size = 86.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = name.trim().ifBlank { "Nova" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = Espresso,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(14.dp))
                NovaTextField(
                    value = name,
                    onValueChange = { name = it.replace("\n", "").take(16) },
                    label = "软件显示名称",
                    placeholder = "Nova / 星标管家…",
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(
                        text = if (iconRef.startsWith("file:")) "更换图标" else "从相册选择图标",
                        selected = false,
                        onClick = {
                            runCatching { picker.launch("image/*") }
                                .onFailure { Toast.makeText(context, "无法打开相册", Toast.LENGTH_SHORT).show() }
                        },
                        containerColor = CreamMuted,
                        modifier = Modifier.weight(1f),
                    )
                    if (iconRef.startsWith("file:")) {
                        PillButton(
                            text = "恢复默认图标",
                            selected = false,
                            onClick = { iconRef = "" },
                            containerColor = CreamMuted,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                PillButton(
                    text = "导出当前图标到相册（供桌面自定义选用）",
                    selected = false,
                    onClick = {
                        val exported = exportBrandIconToGallery(context, iconRef)
                        Toast.makeText(
                            context,
                            if (exported != null) "图标已保存到相册 Pictures/Nova；可在支持自定义图标的桌面或主题中选用" else "导出失败（需要 Android 10+ 且可用系统相册）",
                            Toast.LENGTH_LONG,
                        ).show()
                    },
                    containerColor = CreamMuted,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "显示位置：Nova 内首页大标题、首页右上角头像与 Nova 设置页「关于」等应用内界面。Android 系统「设置 → 应用信息」里显示的软件名称和图标由安装包清单决定，普通应用无法在运行时改写；支持自定义图标的桌面可用上面导出的图标手动替换，或固定自定义桌面快捷方式。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Mocha,
                )
            }

            StudioCard(
                title = "自定义桌面快捷方式",
                subtitle = "Android 不允许普通应用在运行时修改应用抽屉里的名称和图标。可以点下面的按钮，让系统把一个带自定义名称和图标的快捷方式固定到桌面（会弹出系统确认框）。",
            ) {
                NovaPrimaryButton(
                    text = "生成自定义桌面快捷方式",
                    onClick = {
                        val label = name.trim().ifBlank { "Nova" }
                        val ok = requestBrandShortcut(context, label, iconRef)
                        Toast.makeText(
                            context,
                            if (ok) "已请求系统添加桌面快捷方式，请在弹窗中确认" else "当前桌面不支持固定快捷方式",
                            Toast.LENGTH_LONG,
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            NovaPrimaryButton(
                text = "保存名称与图标",
                onClick = { onApply(name.trim().ifBlank { "Nova" }, iconRef) },
                modifier = Modifier.fillMaxWidth(),
            )
            PillButton(
                text = "恢复默认名称与图标",
                selected = false,
                onClick = { onApply("Nova", "") },
                containerColor = CreamMuted,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

// ====================================================================== file helpers

private suspend fun copyDownscaledImage(context: Context, uri: Uri, prefix: String, maxSide: Int): String? = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sample > maxSide) sample *= 2
        val bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return@runCatching null
        val dir = File(context.filesDir, "custom").apply { mkdirs() }
        val safePrefix = prefix.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40)
        val target = File(dir, "${safePrefix}_${System.currentTimeMillis()}.jpg")
        target.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out) }
        bitmap.recycle()
        if (target.length() > 0L) target.absolutePath else null
    }.getOrNull()
}
