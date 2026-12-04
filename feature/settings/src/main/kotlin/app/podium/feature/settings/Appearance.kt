package app.podium.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.podium.core.common.BuiltInWallpaperFeature
import app.podium.core.designsystem.component.FocusList
import app.podium.core.designsystem.component.ListInputEffect
import app.podium.core.designsystem.component.LocalMiniature
import app.podium.core.designsystem.component.LocalScreenInsets
import app.podium.core.designsystem.component.MenuPreview
import app.podium.core.designsystem.component.MenuRow
import app.podium.core.designsystem.component.MessageState
import app.podium.core.designsystem.component.ProgressBar
import app.podium.core.designsystem.shell.DeviceAppearance
import app.podium.core.designsystem.symbol.PodiumSymbol
import app.podium.core.designsystem.theme.DisplayTheme
import app.podium.core.designsystem.theme.DisplayBackground
import app.podium.core.designsystem.theme.LocalPodiumType
import app.podium.core.designsystem.theme.LyricsTheme
import app.podium.core.designsystem.theme.PodiumTheme
import app.podium.core.designsystem.theme.Spacing
import app.podium.core.designsystem.theme.TextContrast
import app.podium.core.designsystem.type.DisplayFont
import app.podium.core.designsystem.type.LyricsFont
import app.podium.core.designsystem.type.LyricsTypeface
import app.podium.core.designsystem.type.LocalTypographyPreset
import app.podium.core.designsystem.type.PodiumText
import app.podium.core.designsystem.type.TypographyPreset
import app.podium.core.interaction.FocusListState
import app.podium.core.interaction.InputTargetEffect
import app.podium.core.interaction.PodiumInput
import app.podium.core.interaction.WheelButton
import app.podium.core.interaction.WheelContext
import app.podium.core.interaction.WheelSensitivity
import app.podium.core.interaction.rememberFocusListState
import app.podium.core.interaction.rememberPodiumHaptics
import kotlin.math.roundToInt

/*
 * Settings ▸ Appearance (D-41, PODIUM_CUSTOMIZATION.md §8): the device body (finish, grain, glitter)
 * and the virtual display (theme, font, background, contrast), each one more Podium menu. Choices
 * are tried on the device itself as the Wheel turns; Center keeps them, Menu puts the old look back.
 */

/** A 0–1 level in Appearance, edited with the Wheel and previewed live ([LevelScreen]). */
enum class AppearanceLevel(val label: String, val step: Float) {
    Grain("纹理颗粒", 0.04f),
    GlitterAmount("闪光强度", 0.05f),
    GlitterGlow("闪光辉光", 0.05f),
    GlitterDensity("闪光密度", 0.05f),
    GlitterSize("闪光大小", 0.05f),
    GlitterOpacity("闪光不透明度", 0.05f),
    BackgroundOpacity("背景不透明度", 0.05f),
    WallpaperBrightness("壁纸亮度", 0.05f),
    ;

    fun read(a: DeviceAppearance): Float = when (this) {
        Grain -> a.grain
        GlitterAmount -> a.glitter.amount
        GlitterGlow -> a.glitter.glow
        GlitterDensity -> a.glitter.density
        GlitterSize -> a.glitter.size
        GlitterOpacity -> a.glitter.opacity
        BackgroundOpacity -> a.screen.imageOpacity
        WallpaperBrightness -> a.screen.wallpaperBrightness
    }

    fun write(a: DeviceAppearance, value: Float): DeviceAppearance {
        val v = value.coerceIn(0f, 1f)
        return when (this) {
            Grain -> a.copy(grain = v)
            GlitterAmount -> a.copy(glitter = a.glitter.copy(amount = v))
            GlitterGlow -> a.copy(glitter = a.glitter.copy(glow = v))
            GlitterDensity -> a.copy(glitter = a.glitter.copy(density = v))
            GlitterSize -> a.copy(glitter = a.glitter.copy(size = v))
            GlitterOpacity -> a.copy(glitter = a.glitter.copy(opacity = v))
            BackgroundOpacity -> a.copy(screen = a.screen.copy(imageOpacity = v))
            WallpaperBrightness -> a.copy(screen = a.screen.copy(wallpaperBrightness = v))
        }
    }

    /** Why this level can't be adjusted right now (title, next step), or null when it can. */
    fun unavailable(a: DeviceAppearance): Pair<String, String>? = when (this) {
        Grain -> if (a.isGlass) "纹理颗粒仅纯色外壳可用" to "请选择玻璃以外的外壳材质，再回到此处。" else null
        GlitterAmount, GlitterGlow, GlitterDensity, GlitterSize, GlitterOpacity -> when {
            a.isGlass -> "闪光效果仅纯色外壳可用" to "请选择玻璃以外的外壳材质，再回到此处。"
            !a.glitter.enabled -> "闪光效果已关闭" to "请先在机身设置中开启闪光，再回到此处。"
            else -> null
        }
        BackgroundOpacity, WallpaperBrightness -> if (a.screen.backgroundFor(a.display) != DisplayBackground.IMAGE) {
            "未设置背景图片" to "请先在背景中选择图片。"
        } else null
    }
}

/** Whether the chosen background picture can be shown (the app reads it). */
enum class BackgroundImageStatus { NONE, READY, UNAVAILABLE }

private enum class AppearanceRow { DeviceBody, VirtualDisplay }

/** Settings ▸ Appearance: the body, and the display inside it. */
@Composable
fun AppearanceScreen(repository: DeviceSettingsRepository, onDeviceBody: () -> Unit, onVirtualDisplay: () -> Unit) {
    val appearance by repository.appearance.collectAsStateWithLifecycle()
    val rows = AppearanceRow.entries
    val focus = rememberFocusListState("appearance")
    val canvas = PodiumTheme.colors.canvas
    val activate: (Int) -> Unit = { index ->
        when (rows[index]) {
            AppearanceRow.DeviceBody -> onDeviceBody()
            AppearanceRow.VirtualDisplay -> onVirtualDisplay()
        }
    }
    ListInputEffect(focus, onActivate = activate)
    FocusList(
        items = rows,
        state = focus,
        key = { it },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        preview = { row ->
            when (row) {
                AppearanceRow.DeviceBody -> appearance.baseArgb?.let { MenuPreview.Swatch(Color(it)) } ?: MenuPreview.Instrument
                AppearanceRow.VirtualDisplay -> MenuPreview.Swatch(canvas)
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { row, _, focused ->
        when (row) {
            // The glimpse beyond the arc shows each half; the paper column is too narrow for summaries.
            AppearanceRow.DeviceBody -> MenuRow("机身", focused)
            AppearanceRow.VirtualDisplay -> MenuRow("虚拟屏幕", focused)
        }
    }
}

private enum class BodyRow { Finish, CustomColor, Grain, Glitter, GlitterAmount, GlitterGlow, GlitterTilt, GlitterDensity, GlitterSize, GlitterOpacity }

/** Settings ▸ Appearance ▸ Device body: finish, grain and glitter. */
@Composable
fun DeviceBodyScreen(
    repository: DeviceSettingsRepository,
    onFinish: () -> Unit,
    onCustomColor: () -> Unit,
    onLevel: (AppearanceLevel) -> Unit,
) {
    val appearance by repository.appearance.collectAsStateWithLifecycle()
    val haptics = rememberPodiumHaptics()
    val rows = BodyRow.entries
    val focus = rememberFocusListState("device-body")
    val industrial = appearance.display.isIndustrial
    val solid = !appearance.isGlass
    val glitterOn = solid && appearance.glitter.enabled
    fun level(level: AppearanceLevel) = if (level.unavailable(appearance) != null) haptics.reject() else onLevel(level)
    val activate: (Int) -> Unit = { index ->
        when (rows[index]) {
            BodyRow.Finish -> if (industrial) haptics.reject() else onFinish()
            BodyRow.CustomColor -> if (industrial) haptics.reject() else onCustomColor()
            BodyRow.Grain -> level(AppearanceLevel.Grain)
            BodyRow.Glitter -> if (!solid) haptics.reject() else {
                haptics.confirm()
                repository.setAppearance(appearance.copy(glitter = appearance.glitter.copy(enabled = !appearance.glitter.enabled)))
            }
            BodyRow.GlitterAmount -> level(AppearanceLevel.GlitterAmount)
            BodyRow.GlitterGlow -> level(AppearanceLevel.GlitterGlow)
            BodyRow.GlitterDensity -> level(AppearanceLevel.GlitterDensity)
            BodyRow.GlitterSize -> level(AppearanceLevel.GlitterSize)
            BodyRow.GlitterOpacity -> level(AppearanceLevel.GlitterOpacity)
            BodyRow.GlitterTilt -> if (!glitterOn) haptics.reject() else {
                haptics.confirm()
                repository.setAppearance(appearance.copy(glitter = appearance.glitter.copy(tilt = !appearance.glitter.tilt)))
            }
        }
    }
    ListInputEffect(focus, onActivate = activate)
    FocusList(
        items = rows,
        state = focus,
        key = { it },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        preview = { row ->
            when (row) {
                BodyRow.Finish -> appearance.baseArgb?.let { MenuPreview.Swatch(Color(it)) } ?: MenuPreview.Instrument
                BodyRow.CustomColor -> MenuPreview.Swatch(Color(appearance.customArgb))
                else -> MenuPreview.Instrument
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { row, _, focused ->
        when (row) {
            BodyRow.Finish -> MenuRow(
                "外壳材质",
                focused,
                // Carbon comes in blackened steel (D-101); Bone and Custom in matte black hardware (D-29).
                value = when {
                    appearance.display == DisplayTheme.CARBON -> "发黑钢材"
                    industrial -> "哑光黑"
                    else -> appearance.preset.label
                },
                enabled = !industrial,
                showChevron = !industrial,
            )
            BodyRow.CustomColor -> MenuRow(
                "自定义颜色",
                focused,
                leadingContent = { Swatch(Color(appearance.customArgb)) },
                enabled = !industrial,
                showChevron = !industrial,
            )
            BodyRow.Grain -> MenuRow("纹理颗粒", focused, value = if (solid) percent(appearance.grain) else "仅纯色外壳可用", enabled = solid, showChevron = solid)
            BodyRow.Glitter -> MenuRow(
                "闪光",
                focused,
                value = if (!solid) "仅纯色外壳可用" else if (appearance.glitter.enabled) "开启" else "关闭",
                enabled = solid,
                showChevron = false,
            )
            BodyRow.GlitterAmount -> MenuRow("闪光强度", focused, value = percent(appearance.glitter.amount), enabled = glitterOn, showChevron = glitterOn)
            BodyRow.GlitterGlow -> MenuRow("闪光辉光", focused, value = percent(appearance.glitter.glow), enabled = glitterOn, showChevron = glitterOn)
            // The light on the flakes follows the phone's tilt (motion sensors), or stays put.
            BodyRow.GlitterTilt -> MenuRow("随倾斜摆动", focused, value = if (appearance.glitter.tilt) "开启" else "关闭", enabled = glitterOn, showChevron = false)
            BodyRow.GlitterDensity -> MenuRow("闪光密度", focused, value = percent(appearance.glitter.density), enabled = glitterOn, showChevron = glitterOn)
            BodyRow.GlitterSize -> MenuRow("闪光大小", focused, value = percent(appearance.glitter.size), enabled = glitterOn, showChevron = glitterOn)
            BodyRow.GlitterOpacity -> MenuRow("闪光不透明度", focused, value = percent(appearance.glitter.opacity), enabled = glitterOn, showChevron = glitterOn)
        }
    }
}

private enum class DisplayRow { Theme, Font, LyricsFont, LyricsTheme, LyricsBackground, Background, BackgroundColor, BackgroundOpacity, WallpaperBrightness, NoBackground, TextContrast }

/** Settings ▸ Appearance ▸ Virtual display: theme, font, background and contrast. */
@Composable
fun VirtualDisplayScreen(
    repository: DeviceSettingsRepository,
    imageStatus: BackgroundImageStatus,
    onTheme: () -> Unit,
    onFont: () -> Unit,
    onBackground: () -> Unit,
    onBackgroundColor: () -> Unit,
    onLevel: (AppearanceLevel) -> Unit,
    onLyricsFont: () -> Unit = {},
    onLyricsTheme: () -> Unit = {},
) {
    val appearance by repository.appearance.collectAsStateWithLifecycle()
    val haptics = rememberPodiumHaptics()
    val focus = rememberFocusListState("virtual-display")
    val screen = appearance.screen
    // Carbon and Salt keep their own display: one row says so instead of three that can't be used.
    val ownDisplay = appearance.display == app.podium.core.designsystem.theme.DisplayTheme.CARBON ||
        appearance.display == app.podium.core.designsystem.theme.DisplayTheme.SALT ||
        appearance.display == app.podium.core.designsystem.theme.DisplayTheme.PODIUM
    val shown = screen.backgroundFor(appearance.display)
    val rows = DisplayRow.entries.filter { row ->
        when (row) {
            DisplayRow.Background, DisplayRow.BackgroundColor -> !ownDisplay
            DisplayRow.BackgroundOpacity, DisplayRow.WallpaperBrightness -> !ownDisplay && shown == DisplayBackground.IMAGE
            DisplayRow.NoBackground -> ownDisplay
            // Classic's paper only (D-100): the line theme keeps its own black sheet.
            DisplayRow.LyricsBackground -> screen.lyricsTheme == app.podium.core.designsystem.theme.LyricsTheme.CLASSIC
            else -> true
        }
    }
    val overlay = app.podium.core.designsystem.component.LocalOverlayHost.current
    val canvas = PodiumTheme.colors.canvas
    val activate: (Int) -> Unit = { index ->
        when (rows[index]) {
            DisplayRow.Theme -> onTheme()
            DisplayRow.Font -> onFont()
            DisplayRow.LyricsFont -> onLyricsFont()
            DisplayRow.LyricsTheme -> onLyricsTheme()
            // Classic's paper (D-100).
            DisplayRow.LyricsBackground -> {
                overlay.show(
                    app.podium.core.designsystem.component.MenuSpec(
                        "歌词背景：${screen.lyricsBackground.label}",
                        app.podium.core.designsystem.theme.LyricsBackground.entries.map { choice ->
                            app.podium.core.designsystem.component.MenuAction(lyricsBackgroundChoice(choice)) {
                                val current = repository.appearance.value
                                repository.setAppearance(current.copy(screen = current.screen.copy(lyricsBackground = choice)))
                            }
                        },
                    ),
                )
            }
            DisplayRow.Background -> if (ownDisplay) haptics.reject() else onBackground()
            DisplayRow.BackgroundColor -> if (ownDisplay) haptics.reject() else onBackgroundColor()
            DisplayRow.BackgroundOpacity -> if (AppearanceLevel.BackgroundOpacity.unavailable(appearance) != null) haptics.reject() else onLevel(AppearanceLevel.BackgroundOpacity)
            DisplayRow.WallpaperBrightness -> if (AppearanceLevel.WallpaperBrightness.unavailable(appearance) != null) haptics.reject() else onLevel(AppearanceLevel.WallpaperBrightness)
            DisplayRow.NoBackground -> haptics.reject()
            DisplayRow.TextContrast -> {
                haptics.confirm()
                val next = if (screen.contrast == TextContrast.STANDARD) TextContrast.HIGH else TextContrast.STANDARD
                repository.setAppearance(appearance.copy(screen = screen.copy(contrast = next)))
            }
        }
    }
    ListInputEffect(focus, onActivate = activate)
    FocusList(
        items = rows,
        state = focus,
        key = { it },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        preview = { row ->
            when (row) {
                DisplayRow.BackgroundColor -> MenuPreview.Swatch(Color(screen.solidArgb))
                else -> MenuPreview.Swatch(canvas)
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { row, _, focused ->
        when (row) {
            DisplayRow.Theme -> MenuRow("主题", focused, value = appearance.display.label)
            DisplayRow.Font -> MenuRow("字体", focused, value = screen.font.label)
            DisplayRow.LyricsFont -> MenuRow("歌词字体", focused, value = screen.lyricsFont.label)
            DisplayRow.LyricsTheme -> MenuRow("歌词主题", focused, value = screen.lyricsTheme.label)
            DisplayRow.LyricsBackground -> MenuRow("歌词背景", focused, value = screen.lyricsBackground.label, showChevron = false)
            DisplayRow.Background -> MenuRow(
                "背景",
                focused,
                value = if (shown == DisplayBackground.IMAGE && imageStatus == BackgroundImageStatus.UNAVAILABLE) "不可用" else shown.label,
            )
            DisplayRow.BackgroundColor -> MenuRow("背景颜色", focused, leadingContent = { Swatch(Color(screen.solidArgb)) })
            DisplayRow.BackgroundOpacity -> MenuRow("背景不透明度", focused, value = percent(screen.imageOpacity))
            DisplayRow.WallpaperBrightness -> MenuRow("壁纸亮度", focused, value = percent(screen.wallpaperBrightness))
            DisplayRow.NoBackground -> MenuRow("背景功能适用于玻璃与自定义外壳", focused, enabled = false, showChevron = false)
            DisplayRow.TextContrast -> MenuRow("对比度", focused, value = screen.contrast.label, showChevron = false)
        }
    }
}

/**
 * Font picker: each face set in itself. Turning the Wheel tries it on the whole display; Center
 * keeps it, Menu puts the old one back.
 */
@Composable
fun FontScreen(repository: DeviceSettingsRepository) {
    val appearance by repository.appearance.collectAsStateWithLifecycle()
    val fonts = DisplayFont.entries
    val focus = remember { FocusListState(initialIndex = fonts.indexOf(repository.appearance.value.screen.font)) }
    PreviewWhileFocused(repository, focus) { current, index ->
        fonts.getOrNull(index)?.let { font -> if (font == current.screen.font) null else current.copy(screen = current.screen.copy(font = font)) }
    }
    val activate: (Int) -> Unit = { index ->
        val current = repository.appearance.value
        repository.setAppearance(current.copy(screen = current.screen.copy(font = fonts[index])))
        repository.setPreview(null)
    }
    ListInputEffect(focus, onActivate = activate)
    FocusList(
        items = fonts,
        state = focus,
        key = { it },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        modifier = Modifier.fillMaxSize(),
    ) { font, _, focused ->
        // The row in its own face, so the list is its own specimen.
        val preset = TypographyPreset.of(font)
        CompositionLocalProvider(LocalTypographyPreset provides preset, LocalPodiumType provides preset.type) {
            MenuRow(font.label, focused, selected = font == appearance.screen.font, showChevron = false)
        }
    }
}

/**
 * Lyrics font picker (D-50): each face set in itself, at a size where calligraphy and blackletter
 * read. Center keeps it.
 */
@Composable
fun LyricsFontScreen(repository: DeviceSettingsRepository) {
    val appearance by repository.appearance.collectAsStateWithLifecycle()
    val fonts = LyricsFont.entries
    val focus = remember { FocusListState(initialIndex = fonts.indexOf(repository.appearance.value.screen.lyricsFont)) }
    val activate: (Int) -> Unit = { index ->
        val current = repository.appearance.value
        repository.setAppearance(current.copy(screen = current.screen.copy(lyricsFont = fonts[index])))
    }
    ListInputEffect(focus, onActivate = activate)
    val display = LocalTypographyPreset.current
    FocusList(
        items = fonts,
        state = focus,
        key = { it },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        modifier = Modifier.fillMaxSize(),
    ) { font, _, focused ->
        // The row in its own face, so the list is its own specimen.
        val specimen = remember(font, display) { LyricsTypeface.of(font, display).specimen }
        CompositionLocalProvider(LocalTypographyPreset provides specimen, LocalPodiumType provides specimen.type) {
            MenuRow(font.label, focused, selected = font == appearance.screen.lyricsFont, showChevron = false)
        }
    }
}

/**
 * Lyrics theme picker (D-81): Classic (one line at a time, inverting the display) or Continuous
 * line (one ivory line writing the words by hand). Center keeps it; the lyrics screen changes the
 * next time it draws — the music, its position and the queue are untouched.
 */
@Composable
fun LyricsThemeScreen(repository: DeviceSettingsRepository) {
    val appearance by repository.appearance.collectAsStateWithLifecycle()
    val haptics = rememberPodiumHaptics()
    val themes = LyricsTheme.entries
    val focus = remember { FocusListState(initialIndex = themes.indexOf(repository.appearance.value.screen.lyricsTheme)) }
    val activate: (Int) -> Unit = { index ->
        haptics.confirm()
        val current = repository.appearance.value
        repository.setAppearance(current.copy(screen = current.screen.copy(lyricsTheme = themes[index])))
    }
    ListInputEffect(focus, onActivate = activate)
    FocusList(
        items = themes,
        state = focus,
        key = { it },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        modifier = Modifier.fillMaxSize(),
    ) { theme, _, focused ->
        MenuRow(theme.label, focused, selected = theme == appearance.screen.lyricsTheme, showChevron = false)
    }
}

private sealed interface BackgroundRow {
    data object None : BackgroundRow
    data object Solid : BackgroundRow
    data object Image : BackgroundRow
    data object ChooseImage : BackgroundRow
    data class BuiltIn(val index: Int) : BackgroundRow
}

private const val BUILTIN_WALLPAPER_COUNT = 4

/**
 * Background picker: None (the theme's own display), Solid (the background colour), a bundled
 * wallpaper, or a picture chosen with the system photo picker — no storage permission. A picture
 * that can no longer be read shows the solid colour instead and says so here.
 */
@Composable
fun BackgroundScreen(
    repository: DeviceSettingsRepository,
    imageStatus: BackgroundImageStatus,
    onChooseImage: () -> Unit,
    onDone: () -> Unit = {},
) {
    val appearance by repository.appearance.collectAsStateWithLifecycle()
    val haptics = rememberPodiumHaptics()
    val screen = appearance.screen
    val hasImage = screen.imageUri != null
    val builtInEnabled = BuiltInWallpaperFeature.enabled
    val rows = buildList {
        add(BackgroundRow.None)
        add(BackgroundRow.Solid)
        add(BackgroundRow.Image)
        if (builtInEnabled) addAll((1..BUILTIN_WALLPAPER_COUNT).map { BackgroundRow.BuiltIn(it) })
        if (hasImage) add(BackgroundRow.ChooseImage)
    }
    fun rowOf(index: Int): BackgroundRow = rows[index]
    val initialIndex = when {
        screen.background == DisplayBackground.NONE -> rows.indexOf(BackgroundRow.None)
        screen.background == DisplayBackground.SOLID -> rows.indexOf(BackgroundRow.Solid)
        screen.wallpaperIndex != null -> rows.indexOfFirst { it is BackgroundRow.BuiltIn && it.index == screen.wallpaperIndex }
            .takeIf { it >= 0 } ?: rows.indexOf(BackgroundRow.Image)
        else -> rows.indexOf(BackgroundRow.Image)
    }
    val focus = remember { FocusListState(initialIndex = initialIndex) }

    fun previewFor(current: DeviceAppearance, row: BackgroundRow): DeviceAppearance? {
        val next = when (row) {
            BackgroundRow.None -> current.screen.copy(background = DisplayBackground.NONE, wallpaperIndex = null)
            BackgroundRow.Solid -> current.screen.copy(background = DisplayBackground.SOLID, wallpaperIndex = null)
            BackgroundRow.Image -> current.screen.copy(background = DisplayBackground.IMAGE, wallpaperIndex = null)
            is BackgroundRow.BuiltIn -> current.screen.copy(background = DisplayBackground.IMAGE, imageUri = null, wallpaperIndex = row.index)
            BackgroundRow.ChooseImage -> return null
        }
        return if (next == current.screen) null else current.copy(screen = next)
    }
    PreviewWhileFocused(repository, focus) { current, index -> previewFor(current, rowOf(index)) }

    val activate: (Int) -> Unit = { index ->
        val row = rowOf(index)
        when (row) {
            BackgroundRow.ChooseImage -> onChooseImage()
            BackgroundRow.Image -> if (!hasImage) onChooseImage() else {
                haptics.confirm()
                val current = repository.appearance.value
                repository.setAppearance(previewFor(current, row) ?: current)
                repository.setPreview(null)
                onDone()
            }
            else -> {
                haptics.confirm()
                val current = repository.appearance.value
                repository.setAppearance(previewFor(current, row) ?: current)
                repository.setPreview(null)
                onDone()
            }
        }
    }
    ListInputEffect(focus, onActivate = activate)
    FocusList(
        items = rows,
        state = focus,
        key = { row -> if (row is BackgroundRow.BuiltIn) "builtin-${row.index}" else row.toString() },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        preview = { row -> if (row is BackgroundRow.Solid) MenuPreview.Swatch(Color(screen.solidArgb)) else MenuPreview.None },
        modifier = Modifier.fillMaxSize(),
    ) { row, _, focused ->
        when (row) {
            BackgroundRow.None -> MenuRow("无", focused, selected = screen.background == DisplayBackground.NONE, showChevron = false)
            BackgroundRow.Solid -> MenuRow(
                "纯色",
                focused,
                leadingContent = { Swatch(Color(screen.solidArgb)) },
                selected = screen.background == DisplayBackground.SOLID,
                showChevron = false,
            )
            BackgroundRow.Image -> MenuRow(
                if (hasImage) "图片" else "选择图片",
                focused,
                value = if (hasImage && imageStatus == BackgroundImageStatus.UNAVAILABLE) "不可用" else null,
                selected = hasImage && screen.background == DisplayBackground.IMAGE && screen.wallpaperIndex == null,
                showChevron = !hasImage,
            )
            is BackgroundRow.BuiltIn -> MenuRow(
                "内置壁纸 ${row.index}",
                focused,
                selected = screen.background == DisplayBackground.IMAGE && screen.wallpaperIndex == row.index,
                showChevron = false,
            )
            BackgroundRow.ChooseImage -> MenuRow("更换图片", focused)
        }
    }
}

/**
 * Tries the focused choice on the device while a picker is open ([choose] returns the appearance to
 * preview, or null for "as it is"); the preview ends when the picker closes.
 */
@Composable
internal fun PreviewWhileFocused(
    repository: DeviceSettingsRepository,
    focus: FocusListState,
    choose: (current: DeviceAppearance, index: Int) -> DeviceAppearance?,
) {
    if (LocalMiniature.current) return
    LaunchedEffect(focus) {
        snapshotFlow { focus.focusedIndex }.collect { index -> repository.setPreview(choose(repository.appearance.value, index)) }
    }
    DisposableEffect(Unit) { onDispose { repository.setPreview(null) } }
}

/** A level (0–1) adjusted with the Wheel and previewed on the device as you turn; Center keeps it. */
@Composable
fun LevelScreen(repository: DeviceSettingsRepository, level: AppearanceLevel) {
    val colors = PodiumTheme.colors
    val type = PodiumTheme.type
    val insets = LocalScreenInsets.current
    val haptics = rememberPodiumHaptics()
    val appearance = remember { repository.appearance.value }
    var value by remember { mutableFloatStateOf(level.read(appearance)) }
    if (!LocalMiniature.current) DisposableEffect(Unit) { onDispose { repository.setPreview(null) } }
    val blocked = level.unavailable(appearance)
    if (blocked != null) {
        Box(Modifier.fillMaxSize().padding(top = insets.top, bottom = insets.bottom), contentAlignment = Alignment.Center) {
            MessageState(PodiumSymbol.Settings, blocked.first, blocked.second)
        }
        return
    }
    InputTargetEffect(WheelContext.VOLUME) { input ->
        when (input) {
            is PodiumInput.Rotate -> {
                val next = (value + input.detents * level.step).coerceIn(0f, 1f)
                if (next == value) haptics.boundary()
                value = next
                repository.setPreview(level.write(appearance, value))
                true
            }
            is PodiumInput.Press -> if (input.button == WheelButton.CENTER) {
                repository.setAppearance(level.write(appearance, value))
                repository.setPreview(null)
                haptics.confirm()
                true
            } else false
            else -> false
        }
    }
    Column(
        Modifier.fillMaxSize().padding(top = insets.top, bottom = insets.bottom).padding(horizontal = Spacing.xxl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PodiumText(percent(value), type.largeTitle, colors.labelPrimary)
        Spacer(Modifier.height(Spacing.l))
        ProgressBar({ value }, running = false, emphasized = true)
        Spacer(Modifier.height(Spacing.l))
        PodiumText(
            "转动转盘调整，按下中央键确认。",
            type.footnote,
            colors.labelSecondary,
            maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

internal fun percent(value: Float) = "${(value * 100).roundToInt()}%"

/**
 * Wheel speed screen: a 50%–200% multiplier in 5% steps, edited with the Wheel; Center keeps it.
 */
@Composable
fun WheelSensitivityScreen(repository: DeviceSettingsRepository) {
    val colors = PodiumTheme.colors
    val type = PodiumTheme.type
    val insets = LocalScreenInsets.current
    val haptics = rememberPodiumHaptics()
    val current = repository.wheelSensitivity.collectAsStateWithLifecycle().value
    var value by remember { mutableIntStateOf(current) }
    // `current` is read once on entry; rotation edits the local copy and persists on each step.

    InputTargetEffect(WheelContext.VOLUME) { input ->
        when (input) {
            is PodiumInput.Rotate -> {
                val next = (value + input.detents * WheelSensitivity.STEP_PERCENT)
                    .coerceIn(WheelSensitivity.MIN_PERCENT, WheelSensitivity.MAX_PERCENT)
                if (next == value) haptics.boundary()
                value = next
                repository.setWheelSensitivity(next)
                true
            }
            is PodiumInput.Press -> if (input.button == WheelButton.CENTER) {
                haptics.confirm()
                true
            } else false
            else -> false
        }
    }
    Column(
        Modifier.fillMaxSize().padding(top = insets.top, bottom = insets.bottom).padding(horizontal = Spacing.xxl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PodiumText("$value%", type.largeTitle, colors.labelPrimary)
        Spacer(Modifier.height(Spacing.l))
        ProgressBar({
            (value - WheelSensitivity.MIN_PERCENT).toFloat() /
                (WheelSensitivity.MAX_PERCENT - WheelSensitivity.MIN_PERCENT)
        }, running = false, emphasized = true)
        Spacer(Modifier.height(Spacing.l))
        PodiumText(
            "转动点击轮，或拖动滑杆",
            type.footnote,
            colors.labelSecondary,
            maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** A choice in the lyrics background menu (D-100). */
private fun lyricsBackgroundChoice(choice: app.podium.core.designsystem.theme.LyricsBackground): String = when (choice) {
    app.podium.core.designsystem.theme.LyricsBackground.AUTOMATIC -> "自动：随歌词行切换"
    app.podium.core.designsystem.theme.LyricsBackground.BLACK -> "始终黑色"
    app.podium.core.designsystem.theme.LyricsBackground.WHITE -> "始终白色"
}
