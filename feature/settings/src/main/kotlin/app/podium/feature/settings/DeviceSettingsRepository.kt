package app.podium.feature.settings

import app.podium.core.designsystem.shell.DeviceAppearance
import app.podium.core.interaction.HapticProfile
import app.podium.player.api.AudioEffects
import app.podium.player.api.EqualizerSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The device's own settings: its finish and touch feedback. */
interface DeviceSettingsRepository {
    val appearance: StateFlow<DeviceAppearance>

    /** A finish being tried on in Settings; the shell shows it instead of [appearance] while set. */
    val preview: StateFlow<DeviceAppearance?>


    /** How the Wheel and the display answer touch (D-105), within the phone's own touch-feedback setting. */
    val hapticProfile: StateFlow<HapticProfile>

    /** The Wheel's audible click. */
    val clicks: StateFlow<Boolean>

    /** Wheel speed multiplier (50–200%, 5% steps); higher moves more focus steps per turn. */
    val wheelSensitivity: StateFlow<Int>

    /** Autoplay (D-34): keep online music going, from the source's recommendations, avoiding repeats. */
    val autoplay: StateFlow<Boolean>

    val avoidRepeats: StateFlow<Boolean>



    /**
     * Typing (D-45): the Podium keyboard, which the Wheel turns into (true), or the phone's own
     * keyboard (false).
     */
    val podiumKeyboard: StateFlow<Boolean>

    fun setPodiumKeyboard(enabled: Boolean)

    /** Settings ▸ Equaliser and Crossfade (D-76, D-77): how Podium's own player shapes the sound. */
    val effects: StateFlow<AudioEffects>

    fun setEqualizer(settings: EqualizerSettings)

    /** Seconds of overlap between songs; 0 is off. */
    fun setCrossfade(seconds: Int)

    /** Settings ▸ Equaliser ▸ Effect (D-89). */
    fun setSoundEffect(effect: app.podium.player.api.SoundEffect) {}

    /**
     * Full screen (D-85): Android's status and navigation bars hidden (a swipe from the edge shows
     * them for a moment), and the device's own title bar shows the time and, when [titleBarBattery],
     * the battery.
     */
    val immersive: StateFlow<Boolean> get() = Off

    fun setImmersive(enabled: Boolean) {}

    /** In full screen, whether the title bar shows the battery (the time always shows). */
    val titleBarBattery: StateFlow<Boolean> get() = On

    fun setTitleBarBattery(shown: Boolean) {}

    /**
     * Now Playing's action tray slides away when nothing has been touched for a while (D-108), leaving
     * the cover and the orb. The Wheel's next move only brings it back; nothing else happens until it
     * is up. Off by default: the tray is where Now Playing's actions live.
     */
    val hideNowPlayingTray: StateFlow<Boolean> get() = Off

    fun setHideNowPlayingTray(enabled: Boolean) {}

    /**
     * Now Playing's nostalgic layout (D-109): the cover beside its facts, the song centred under it,
     * the seek bar, and the vinyl's dot visualiser where the transport keys would be — no playback
     * keys at all, so the Wheel does the playing, as it did on the original. Off by default.
     */
    val nostalgicNowPlaying: StateFlow<Boolean> get() = Off

    fun setNostalgicNowPlaying(enabled: Boolean) {}

    fun setAppearance(appearance: DeviceAppearance)
    fun setPreview(appearance: DeviceAppearance?)

    fun setHapticProfile(profile: HapticProfile)
    fun setClicks(enabled: Boolean)
    fun setWheelSensitivity(percent: Int)
    fun setAutoplay(enabled: Boolean)

    fun setAvoidRepeats(enabled: Boolean)
}

private val Off: StateFlow<Boolean> = MutableStateFlow(false)
private val On: StateFlow<Boolean> = MutableStateFlow(true)
