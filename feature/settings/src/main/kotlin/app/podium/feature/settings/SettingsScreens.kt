package app.podium.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.podium.core.designsystem.component.FocusList
import app.podium.player.api.AudioEffects
import app.podium.player.api.SleepTimer
import app.podium.player.api.SleepTimerState
import app.podium.player.api.SleepTimerText
import app.podium.core.designsystem.component.KeyLayout
import app.podium.core.designsystem.component.KeyboardAction
import app.podium.core.designsystem.component.ListInputEffect
import app.podium.core.designsystem.component.LocalMiniature
import app.podium.core.designsystem.component.LocalScreenInsets
import app.podium.core.designsystem.component.MenuPreview
import app.podium.core.designsystem.component.MenuRow
import app.podium.core.designsystem.component.PodiumTextField
import app.podium.core.designsystem.component.SectionHeader
import app.podium.core.designsystem.shell.DeviceAppearance
import app.podium.core.designsystem.shell.FinishPreset
import app.podium.core.designsystem.shell.formatHex
import app.podium.core.designsystem.shell.palette
import app.podium.core.designsystem.shell.parseHex
import app.podium.core.designsystem.theme.PaperColors
import app.podium.core.designsystem.theme.CarbonColors
import app.podium.core.designsystem.theme.DisplayBackground
import app.podium.core.designsystem.theme.DisplayTheme
import app.podium.core.designsystem.theme.PodiumLightColors
import app.podium.core.designsystem.theme.PodiumTheme
import app.podium.core.designsystem.theme.SaltLightColors
import app.podium.core.designsystem.theme.Spacing
import app.podium.core.designsystem.tonal.ContinuousShape
import app.podium.core.designsystem.type.PodiumText
import app.podium.core.interaction.FocusListState
import app.podium.core.interaction.HapticProfile
import app.podium.core.interaction.InputTargetEffect
import app.podium.core.interaction.PodiumInput
import app.podium.core.interaction.WheelButton
import app.podium.core.interaction.WheelContext
import app.podium.core.interaction.WheelSensitivity
import app.podium.core.interaction.rememberFocusListState

import app.podium.core.interaction.rememberPodiumHaptics

private enum class SettingsRow { Appearance, WheelSensitivity, PodiumSpace, FullScreen, TitleBarBattery, NowPlayingLayout, HideNowPlayingTray, Keyboard, MusicFolders, MediaStorage, Autoplay, AvoidRepeats, Crossfade, Equalizer, SleepTimer, LyricsCredit, Haptics, Clicks, About }

private sealed interface SettingRow {
    data class Section(val title: String) : SettingRow
    data class Item(val row: SettingsRow) : SettingRow
}

/**
 * Settings (D-26, D-32, D-35): the device's look, which folders hold its music, which online sources it
 * uses, and how it answers touch.
 */
@Composable
fun SettingsScreen(
    repository: DeviceSettingsRepository,
    folders: MusicFolderSettings,
    onAppearance: () -> Unit,
    onMusicFolders: () -> Unit,
    /** Podium's space (D-54) without the two-finger pinch: personalize, stickers, help. */
    onPodiumSpace: () -> Unit = {},
    /** Settings ▸ Equaliser (D-76). */
    onEqualizer: () -> Unit = {},
    /** The sleep timer (D-75): its row shows when the music stops; choosing opens its choices. */
    sleepTimer: SleepTimer? = null,
    onSleepTimer: () -> Unit = {},
    /** Summary of local media counts and file sizes; the row clears decoded image/artwork caches. */
    mediaSummary: String = "",
    onClearCache: () -> Unit = {},
    /** Settings ▸ About: source repository, license, authors and development tool credit. */
    onAbout: () -> Unit = {},
    /** Settings ▸ Wheel speed: opens the standalone sensitivity slider screen. */
    onWheelSensitivity: () -> Unit = {},
) {
    val appearance by repository.appearance.collectAsStateWithLifecycle()
    val hapticProfile by repository.hapticProfile.collectAsStateWithLifecycle()
    val clicksOn by repository.clicks.collectAsStateWithLifecycle()
    val wheelSensitivity by repository.wheelSensitivity.collectAsStateWithLifecycle()
    val autoplayOn by repository.autoplay.collectAsStateWithLifecycle()
    val avoidRepeatsOn by repository.avoidRepeats.collectAsStateWithLifecycle()
    val podiumKeyboard by repository.podiumKeyboard.collectAsStateWithLifecycle()
    val hideNowPlayingTray by repository.hideNowPlayingTray.collectAsStateWithLifecycle()
    val nostalgicNowPlaying by repository.nostalgicNowPlaying.collectAsStateWithLifecycle()
    val immersive by repository.immersive.collectAsStateWithLifecycle()
    val titleBarBattery by repository.titleBarBattery.collectAsStateWithLifecycle()
    val folderList by folders.folders.collectAsStateWithLifecycle()
    val selection by folders.selection.collectAsStateWithLifecycle()
    val effects by repository.effects.collectAsStateWithLifecycle()
    val overlay = app.podium.core.designsystem.component.LocalOverlayHost.current
    val sleepState by (sleepTimer?.state ?: remember { kotlinx.coroutines.flow.MutableStateFlow<SleepTimerState>(SleepTimerState.Off) }).collectAsStateWithLifecycle()
    val sleepSummary by androidx.compose.runtime.produceState(SleepTimerText.summary(sleepState, sleepTimer?.remainingMs()), sleepState) {
        while (true) {
            value = SleepTimerText.summary(sleepState, sleepTimer?.remainingMs())
            if (sleepState !is SleepTimerState.Counting) break
            kotlinx.coroutines.delay(1_000)
        }
    }
    val haptics = rememberPodiumHaptics()
    // A newly chosen haptic profile plays itself, so it can be felt straight away (D-105).
    var profileFelt by remember { mutableStateOf(hapticProfile) }
    LaunchedEffect(hapticProfile) {
        if (hapticProfile != profileFelt) {
            profileFelt = hapticProfile
            haptics.confirm()
        }
    }
    val rows = buildList<SettingRow> {
        add(SettingRow.Section("外观与显示"))
        listOf(SettingsRow.Appearance, SettingsRow.WheelSensitivity, SettingsRow.PodiumSpace, SettingsRow.Keyboard, SettingsRow.FullScreen, SettingsRow.TitleBarBattery)
            .forEach { add(SettingRow.Item(it)) }
        add(SettingRow.Section("正在播放与播放"))
        listOf(SettingsRow.NowPlayingLayout, SettingsRow.HideNowPlayingTray, SettingsRow.Autoplay, SettingsRow.AvoidRepeats, SettingsRow.Crossfade, SettingsRow.Equalizer)
            .forEach { add(SettingRow.Item(it)) }
        if (sleepTimer != null) add(SettingRow.Item(SettingsRow.SleepTimer))
        add(SettingRow.Section("媒体库"))
        add(SettingRow.Item(SettingsRow.MusicFolders))
        add(SettingRow.Item(SettingsRow.MediaStorage))
        add(SettingRow.Section("反馈与触感"))
        listOf(SettingsRow.LyricsCredit, SettingsRow.Haptics, SettingsRow.Clicks)
            .forEach { add(SettingRow.Item(it)) }
        add(SettingRow.Section("关于"))
        add(SettingRow.Item(SettingsRow.About))
    }
    val focus = rememberFocusListState("settings")
    val activate: (Int) -> Unit = { index ->
        val row = rows[index]
        if (row is SettingRow.Item) {
        when (row.row) {
            SettingsRow.Appearance -> onAppearance()
            SettingsRow.WheelSensitivity -> onWheelSensitivity()
            SettingsRow.PodiumSpace -> onPodiumSpace()
            SettingsRow.FullScreen -> {
                haptics.toggle(on = !immersive)
                repository.setImmersive(!immersive)
            }
            SettingsRow.TitleBarBattery -> if (!immersive) haptics.reject() else {
                haptics.toggle(on = !titleBarBattery)
                repository.setTitleBarBattery(!titleBarBattery)
            }
            SettingsRow.NowPlayingLayout -> {
                haptics.toggle(on = !nostalgicNowPlaying)
                repository.setNostalgicNowPlaying(!nostalgicNowPlaying)
            }
            SettingsRow.HideNowPlayingTray -> {
                haptics.toggle(on = !hideNowPlayingTray)
                repository.setHideNowPlayingTray(!hideNowPlayingTray)
            }
            SettingsRow.Keyboard -> {
                haptics.toggle(on = !podiumKeyboard)
                repository.setPodiumKeyboard(!podiumKeyboard)
            }
            SettingsRow.MusicFolders -> onMusicFolders()
            SettingsRow.MediaStorage -> onClearCache()
            SettingsRow.Autoplay -> {
                haptics.toggle(on = !autoplayOn)
                repository.setAutoplay(!autoplayOn)
            }
            SettingsRow.AvoidRepeats -> if (!autoplayOn) haptics.reject() else {
                haptics.toggle(on = !avoidRepeatsOn)
                repository.setAvoidRepeats(!avoidRepeatsOn)
            }
            SettingsRow.Crossfade -> overlay.show(
                app.podium.core.designsystem.component.MenuSpec(
                    if (effects.crossfadeSeconds == 0) "淡入淡出已关闭" else "淡入淡出：${crossfadeLabel(effects.crossfadeSeconds)}",
                    AudioEffects.CROSSFADE_CHOICES.map { seconds ->
                        app.podium.core.designsystem.component.MenuAction(if (seconds == 0) "关闭" else crossfadeLabel(seconds)) { repository.setCrossfade(seconds) }
                    },
                ),
            )
            SettingsRow.Equalizer -> onEqualizer()
            SettingsRow.SleepTimer -> onSleepTimer()
            SettingsRow.LyricsCredit -> haptics.reject()
            // A profile (D-105); choosing one plays it, so it can be felt before going on. A phone without
            // full control of its motor plays its own haptics, as Podium always did: just on or off.
            SettingsRow.Haptics -> if (haptics.fullControl) {
                overlay.show(
                    app.podium.core.designsystem.component.MenuSpec(
                        "震动反馈：${hapticProfile.label}",
                        HapticProfile.entries.map { profile ->
                            app.podium.core.designsystem.component.MenuAction(profile.label) { repository.setHapticProfile(profile) }
                        },
                    ),
                )
            } else {
                repository.setHapticProfile(if (hapticProfile == HapticProfile.OFF) HapticProfile.BALANCED else HapticProfile.OFF)
            }
            SettingsRow.Clicks -> {
                haptics.toggle(on = !clicksOn)
                repository.setClicks(!clicksOn)
            }
            SettingsRow.About -> onAbout()
        }
        }
    }
    ListInputEffect(focus, onActivate = activate)
    FocusList(
        items = rows,
        state = focus,
        key = { row -> when (row) { is SettingRow.Section -> row.title; is SettingRow.Item -> row.row.name } },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        focusable = { it is SettingRow.Item },
        preview = { row ->
            if (row is SettingRow.Item && row.row == SettingsRow.Appearance) {
                appearance.baseArgb?.let { MenuPreview.Swatch(Color(it)) } ?: MenuPreview.Instrument
            } else MenuPreview.None
        },
        modifier = Modifier.fillMaxSize(),
    ) { row, _, focused ->
        when (row) {
            is SettingRow.Section -> SectionHeader(row.title)
            is SettingRow.Item -> when (row.row) {
            SettingsRow.Appearance -> MenuRow("外观", focused, value = appearance.display.label)
            SettingsRow.WheelSensitivity -> MenuRow("转盘灵敏度", focused, value = "${wheelSensitivity}%")
            SettingsRow.PodiumSpace -> MenuRow("Podium 机身", focused, value = "贴纸、帮助与关机")
            // Typing: the Wheel becomes Podium's keyboard, or the phone's keyboard appears (D-45).
            // Full screen (D-85): the phone's bars hidden; the title bar shows the time and the battery.
            SettingsRow.FullScreen -> MenuRow("全屏", focused, value = if (immersive) "开启" else "关闭", showChevron = false)
            SettingsRow.TitleBarBattery -> MenuRow(
                "标题栏显示电量",
                focused,
                value = if (!immersive) "仅全屏时" else if (titleBarBattery) "已显示" else "已隐藏",
                enabled = immersive,
                showChevron = false,
            )
            // Nostalgic (D-109): the original's own Now Playing, with no playback keys on the display.
            SettingsRow.NowPlayingLayout -> MenuRow(
                "正在播放",
                focused,
                value = if (nostalgicNowPlaying) "经典样式" else "新样式",
                showChevron = false,
            )
            // The tray slides away on Now Playing when nothing has been touched (D-108); the Wheel's
            // next move only brings it back.
            SettingsRow.HideNowPlayingTray -> MenuRow(
                "正在播放的底栏",
                focused,
                value = if (hideNowPlayingTray) "空闲时隐藏" else "始终显示",
                showChevron = false,
            )
            SettingsRow.Keyboard -> MenuRow("键盘", focused, value = if (podiumKeyboard) "Podium" else "手机", showChevron = false)
            SettingsRow.MusicFolders -> MenuRow(
                "音乐文件夹",
                focused,
                value = when {
                    folderList == null -> null
                    selection == app.podium.sources.api.FolderSelection.Everything -> "全部"
                    else -> "${songsIncluded(folderList.orEmpty(), selection)} 首歌曲"
                },
            )
            SettingsRow.MediaStorage -> MenuRow("媒体存储与缓存", focused, value = mediaSummary.ifBlank { "读取中…" }, showChevron = false)
            SettingsRow.Autoplay -> MenuRow("自动播放", focused, value = if (autoplayOn) "开启" else "关闭", showChevron = false)
            SettingsRow.AvoidRepeats -> MenuRow("避免重复", focused, value = if (avoidRepeatsOn) "开启" else "关闭", enabled = autoplayOn, showChevron = false)
            // Podium's own player (D-75 – D-77).
            SettingsRow.Crossfade -> MenuRow("淡入淡出", focused, value = if (effects.crossfadeSeconds == 0) "关闭" else "${effects.crossfadeSeconds} s", showChevron = false)
            SettingsRow.Equalizer -> MenuRow("均衡器", focused, value = equalizerSummary(effects))
            SettingsRow.SleepTimer -> MenuRow("睡眠定时", focused, value = sleepSummary, showChevron = false)
            // The lyrics service's credit (LYRICS_ARCHITECTURE.md §9): its community wrote the words.
            SettingsRow.LyricsCredit -> MenuRow("歌词来自本地离线词库", focused, enabled = false, showChevron = false)
            SettingsRow.Haptics -> MenuRow(
                "震动反馈",
                focused,
                value = if (haptics.fullControl) hapticProfile.label else if (hapticProfile == HapticProfile.OFF) "关闭" else "开启",
                showChevron = false,
            )
            SettingsRow.Clicks -> MenuRow("按键音效", focused, value = if (clicksOn) "开启" else "关闭", showChevron = false)
            SettingsRow.About -> MenuRow("关于", focused, value = "开源协议、作者与开发工具")
            }
        }
    }
}

/** "2 seconds", "12 seconds". */
internal fun crossfadeLabel(seconds: Int): String = if (seconds == 1) "1 秒" else "$seconds 秒"

/**
 * Finish picker. Turning the wheel tries each finish on the device itself; the center keeps it,
 * Menu puts the old one back (and goes back). "自定义颜色" opens the colour editor.
 */
@Composable
fun FinishScreen(repository: DeviceSettingsRepository, onCustomColor: () -> Unit, onDone: () -> Unit) {
    val appearance by repository.appearance.collectAsStateWithLifecycle()
    val presets = FinishPreset.entries
    val focus = remember { FocusListState(initialIndex = presets.indexOf(repository.appearance.value.preset)) }
    val miniature = LocalMiniature.current
    if (!miniature) LaunchedEffect(focus) {
        snapshotFlow { focus.focusedIndex }.collect { index ->
            val preset = presets.getOrNull(index) ?: return@collect
            val current = repository.appearance.value
            repository.setPreview(if (preset == current.preset) null else current.copy(preset = preset))
        }
    }
    if (!LocalMiniature.current) DisposableEffect(Unit) { onDispose { repository.setPreview(null) } }
    val activate: (Int) -> Unit = { index ->
        val preset = presets[index]
        if (preset == FinishPreset.CUSTOM) {
            onCustomColor()
        } else {
            repository.setAppearance(repository.appearance.value.copy(preset = preset))
            repository.setPreview(null)
            onDone()
        }
    }
    ListInputEffect(focus, onActivate = activate)
    val dark = PodiumTheme.colors.isDark
    FocusList(
        items = presets,
        state = focus,
        key = { it },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        preview = { preset -> DeviceAppearance(preset, customArgb = appearance.customArgb).baseArgb?.let { MenuPreview.Swatch(Color(it)) } ?: MenuPreview.Instrument },
        modifier = Modifier.fillMaxSize(),
    ) { preset, _, focused ->
        val swatch = when (preset) {
            FinishPreset.GLASS -> null
            FinishPreset.CUSTOM -> Color(appearance.customArgb)
            else -> DeviceAppearance(preset).palette(dark).bodyTop
        }
        MenuRow(
            preset.label,
            focused,
            leadingContent = { Swatch(swatch) },
            selected = preset == appearance.preset,
            showChevron = preset == FinishPreset.CUSTOM,
        )
    }
}

/**
 * Theme picker (D-29, D-41): Glass, the matte instrument looks Carbon and Bone, or Custom (the same
 * instrument on your own background). Turning the wheel tries each one on the whole device; Center
 * keeps it, Menu puts the old one back.
 */
@Composable
fun ThemeScreen(repository: DeviceSettingsRepository) {
    val appearance by repository.appearance.collectAsStateWithLifecycle()
    val themes = DisplayTheme.entries
    val focus = remember { FocusListState(initialIndex = themes.indexOf(repository.appearance.value.display)) }
    val miniature = LocalMiniature.current
    if (!miniature) LaunchedEffect(focus) {
        snapshotFlow { focus.focusedIndex }.collect { index ->
            val theme = themes.getOrNull(index) ?: return@collect
            val current = repository.appearance.value
            repository.setPreview(if (theme == current.display) null else current.copy(display = theme))
        }
    }
    if (!LocalMiniature.current) DisposableEffect(Unit) { onDispose { repository.setPreview(null) } }
    val activate: (Int) -> Unit = { index ->
        repository.setAppearance(repository.appearance.value.copy(display = themes[index]))
        repository.setPreview(null)
    }
    ListInputEffect(focus, onActivate = activate)
    FocusList(
        items = themes,
        state = focus,
        key = { it },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        preview = { theme ->
            when (theme) {
                DisplayTheme.GLASS -> MenuPreview.Instrument
                DisplayTheme.SALT -> MenuPreview.Swatch(SaltLightColors.canvas)
                DisplayTheme.CARBON -> MenuPreview.Swatch(CarbonColors.canvas)
                DisplayTheme.PODIUM -> MenuPreview.Swatch(PodiumLightColors.canvas)
                DisplayTheme.CUSTOM -> MenuPreview.Swatch(Color(appearance.screen.solidArgb))
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { theme, _, focused ->
        MenuRow(
            theme.label,
            focused,
            leadingContent = {
                Swatch(
                    when (theme) {
                        DisplayTheme.GLASS -> null
                        DisplayTheme.SALT -> SaltLightColors.canvas
                        DisplayTheme.CARBON -> CarbonColors.canvas
                        DisplayTheme.PODIUM -> PodiumLightColors.canvas
                        DisplayTheme.CUSTOM -> Color(appearance.screen.solidArgb)
                    },
                )
            },
            selected = theme == appearance.display,
            showChevron = false,
        )
    }
}

/** What the colour editor colours: the body's Custom finish, or the display's background. */
enum class ColorTarget { Finish, DisplayBackground }

/**
 * Custom colour editor: type a hex code, or turn the wheel to walk the hue. The device previews
 * the colour as it changes; the center (or the button) applies it — as the Custom finish, or as
 * the display's background colour (which turns a Glass display's background to Solid if it had
 * none, so the choice shows).
 */
@Composable
fun CustomColorScreen(
    repository: DeviceSettingsRepository,
    target: ColorTarget = ColorTarget.Finish,
    onDone: () -> Unit = {},
) {
    val colors = PodiumTheme.colors
    val type = PodiumTheme.type
    val insets = LocalScreenInsets.current
    val haptics = rememberPodiumHaptics()
    val focusManager = LocalFocusManager.current
    val initialAppearance = repository.appearance.value
    val initial = if (target == ColorTarget.Finish) initialAppearance.customArgb else initialAppearance.screen.solidArgb
    var text by remember { mutableStateOf(formatHex(initial).drop(1)) }
    var invalid by remember { mutableStateOf(false) }
    var argb by remember { mutableIntStateOf(initial) }
    var hsv by remember { mutableStateOf(Hsv.of(initial)) }
    var channel by remember { mutableStateOf(ColorChannel.HUE) }
    fun choose(next: Hsv) {
        hsv = next
        argb = next.argb
        text = formatHex(argb).drop(1)
        invalid = false
    }
    fun applied(color: Int): DeviceAppearance {
        val current = repository.appearance.value
        return when (target) {
            ColorTarget.Finish -> current.copy(preset = FinishPreset.CUSTOM, customArgb = color)
            ColorTarget.DisplayBackground -> current.copy(
                screen = current.screen.copy(
                    solidArgb = color,
                    background = if (current.screen.background == DisplayBackground.NONE) DisplayBackground.SOLID else current.screen.background,
                ),
            )
        }
    }

    val miniature = LocalMiniature.current
    if (!miniature) {
        LaunchedEffect(argb) { repository.setPreview(applied(argb)) }
        if (!LocalMiniature.current) DisposableEffect(Unit) { onDispose { repository.setPreview(null) } }
    }

    val apply = {
        repository.setAppearance(applied(argb))
        repository.setPreview(null)
        haptics.confirm()
        focusManager.clearFocus()
        onDone()
    }
    InputTargetEffect(WheelContext.VOLUME) { input ->
        when (input) {
            is PodiumInput.Rotate -> {
                choose(hsv.turned(channel, input.detents))
                true
            }
            is PodiumInput.Press -> when (input.button) {
                WheelButton.CENTER -> {
                    apply()
                    true
                }
                // Skip forward and back choose the bar the Wheel turns.
                WheelButton.NEXT, WheelButton.PREVIOUS -> {
                    val all = ColorChannel.entries
                    val step = if (input.button == WheelButton.NEXT) 1 else all.size - 1
                    channel = all[(channel.ordinal + step) % all.size]
                    haptics.step()
                    true
                }
                else -> false
            }
            else -> false
        }
    }

    Column(
        Modifier.fillMaxSize().padding(top = insets.top + Spacing.s, bottom = insets.bottom).padding(horizontal = Spacing.xl),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(Color(argb), ContinuousShape(16.dp))
                .border(1.dp, colors.separator, ContinuousShape(16.dp))
                .semantics { contentDescription = "颜色预览 ${formatHex(argb)}" },
        )
        Spacer(Modifier.height(Spacing.l))
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .background(colors.canvasRaised, ContinuousShape(14.dp))
                .border(1.dp, if (invalid) colors.critical else colors.separator, ContinuousShape(14.dp))
                .padding(horizontal = Spacing.l),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PodiumText("#", type.title, colors.labelSecondary)
            Spacer(Modifier.width(Spacing.xs))
            PodiumTextField(
                value = text,
                onValueChange = { raw ->
                    val cleaned = raw.uppercase().filter { it.isDigit() || it in 'A'..'F' }.take(6)
                    text = cleaned
                    val parsed = parseHex(cleaned)
                    invalid = cleaned.length == 6 && parsed == null
                    if (parsed != null) {
                        argb = parsed
                        hsv = Hsv.of(parsed)
                    }
                },
                textStyle = type.title.copy(color = colors.labelPrimary),
                description = "十六进制颜色码",
                action = KeyboardAction.DONE,
                onAction = { focusManager.clearFocus() },
                layout = KeyLayout.HEX,
                maxLength = 6,
                accept = { it.isDigit() || it.uppercaseChar() in 'A'..'F' },
                phoneOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                ),
                cursorColor = colors.highlightText,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(Spacing.m))
        // The whole palette, and how much colour and light: the Wheel turns the marked bar.
        for (c in ColorChannel.entries) {
            ColorBar(c, hsv, chosen = c == channel, onChoose = { channel = c }, onSet = { fraction -> choose(hsv.with(c, fraction)) })
            Spacer(Modifier.height(Spacing.s))
        }
        PodiumText(
            if (text.length in 1..5) "使用六位十六进制颜色码，例如 2F6F5E。" else "Turn the Wheel to change ${channel.label.lowercase()}. Skip forward or back for the next bar.",
            type.footnote,
            colors.labelSecondary,
            maxLines = 2,
        )
        Spacer(Modifier.height(Spacing.m))
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(colors.highlight, ContinuousShape(14.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    if (parseHex(text) != null) apply() else haptics.reject()
                },
            contentAlignment = Alignment.Center,
        ) {
            PodiumText("使用此颜色", type.rowFocused, colors.onHighlight)
        }
    }
}

@Composable
internal fun Swatch(color: Color?) {
    val colors = PodiumTheme.colors
    val shape = CircleShape
    Box(
        Modifier
            .size(22.dp)
            .then(
                if (color != null) {
                    Modifier.background(color, shape)
                } else {
                    // Glass: a clear disc with a rim.
                    Modifier.background(colors.labelPrimary.copy(alpha = 0.08f), shape)
                },
            )
            .border(1.dp, colors.labelPrimary.copy(alpha = 0.25f), shape),
    )
}

/** The Equaliser row's value: the preset, the effect, both, or off. */
internal fun equalizerSummary(effects: AudioEffects): String {
    val eq = effects.equalizer.takeIf { it.enabled }?.preset?.label
    val fx = effects.sound.takeIf { it != app.podium.player.api.SoundEffect.NONE }?.label
    return when {
        eq != null && fx != null -> "$eq, $fx"
        else -> eq ?: fx ?: "关闭"
    }
}
