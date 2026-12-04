package app.podium

import android.content.Intent
import app.podium.core.model.SourceId
import app.podium.core.model.TrackId
import app.podium.player.api.PlayIntent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Debug builds only: drive the player from adb without touching the listener's library.
 */
/**
 * Window-level debug commands: `keep-screen-on` holds the display on while Podium is in front (for
 * unattended device testing, without touching the phone's own settings); `allow-screen-off` undoes it.
 */
internal fun applyDebugWindowCommand(intent: Intent?, activity: android.app.Activity) {
    val flag = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
    when (intent?.getStringExtra("podium.debug")) {
        "keep-screen-on" -> activity.window.addFlags(flag)
        "allow-screen-off" -> activity.window.clearFlags(flag)
    }
}

/** No online diagnostics in this local-only build. */
internal fun installDebugDiagnostics() = Unit

internal fun handleDebugIntent(intent: Intent?, graph: AppGraph) {
    when (intent?.getStringExtra("podium.debug")) {
        // Provenance of what's playing (D-36: kept for diagnostics, never shown on Now Playing).
        "now-playing-source" -> graph.playbackController.snapshot.value.item.let { item ->
            android.util.Log.i(
                "PodiumDebug",
                if (item == null) "Nothing playing"
                else "Now playing ${item.trackId}: served by ${item.servedByDisplayName} (${item.servedBy}) via ${item.resolutionPath}",
            )
        }
        // "Not the same song" for two copies (the infrastructure a future confirmation UI will use):
        // --es podium.a <trackId> --es podium.b <trackId>
        "not-same" -> {
            val a = intent.getStringExtra("podium.a")
            val b = intent.getStringExtra("podium.b")
            if (a != null && b != null && '|' in a && '|' in b) graph.equivalence.reject(TrackId(a), TrackId(b))
        }
        // Make a sticker from a picture in the app's own files (device tests, no photo picker):
        // --es podium.file sticker-test.png
        "sticker-make" -> intent.getStringExtra("podium.file")?.let { name ->
            graph.debugStickerSource.value = android.net.Uri.fromFile(java.io.File(graph.context.filesDir, name))
        }
        // The hands-on guide, as on a first launch.
        "guide" -> {
            graph.guide.forget()
            graph.debugGuide.value = true
        }
        "guide-done" -> graph.guide.markSeen()
        // Arrange stickers straight away (device tests).
        "stickers-arrange" -> graph.debugArrange.value = true
        // Podium's space without the pinch (adb can't pinch): --es podium.debug space-enter / space-leave
        "space-enter" -> graph.debugSpace.value = true
        "space-leave" -> graph.debugSpace.value = false
        // Invented synced lyrics demo for device tests of the lyric screen.
        "lyrics-demo" -> {
            val kind = intent.getStringExtra("podium.kind")
            val credit = app.podium.core.lyrics.LyricsAttribution("Podium test lyrics", "https://example.invalid")
            graph.debugLyrics.value = { request ->
                if (!request.key.startsWith("test|")) null else when (kind) {
                    "instrumental" -> app.podium.core.lyrics.LyricsResult.Found(app.podium.core.lyrics.Lyrics.Instrumental, credit)
                    "notfound" -> app.podium.core.lyrics.LyricsResult.NotFound
                    else -> {
                        val length = request.durationMs ?: 30_000L
                        val lines = DEMO_LINES.mapIndexed { i, text ->
                            val share = if (kind == "intro") 0.40 + i * 0.1 else if (i < 3) 0.06 + i * 0.12 else 0.75 + (i - 3) * 0.08
                            app.podium.core.lyrics.LyricsLine((length * share).toLong(), text)
                        }
                        app.podium.core.lyrics.LyricsResult.Found(app.podium.core.lyrics.Lyrics.Synced(lines), credit)
                    }
                }
            }
        }
        "lyrics-demo-off" -> graph.debugLyrics.value = null
        // Open a screen without the Wheel: --es podium.place lyrics | now-playing | home
        "open" -> graph.debugOpen.value = intent.getStringExtra("podium.place")
        // The finish and display theme, as Settings sets them (device tests of each look's cost):
        // --es podium.finish GLASS | CARBON | ... --es podium.display GLASS | CARBON | CUSTOM
        "appearance" -> {
            val current = graph.deviceSettings.appearance.value
            val finish = app.podium.core.designsystem.shell.FinishPreset.entries.firstOrNull { it.name == intent.getStringExtra("podium.finish") } ?: current.preset
            val display = app.podium.core.designsystem.theme.DisplayTheme.entries.firstOrNull { it.name == intent.getStringExtra("podium.display") } ?: current.display
            graph.deviceSettings.setAppearance(current.copy(preset = finish, display = display))
        }
        // The lyrics theme, as Settings sets it: --es podium.theme CLASSIC | CONTINUOUS_LINE
        "lyrics-theme" -> app.podium.core.designsystem.theme.LyricsTheme.entries.firstOrNull { it.name == intent.getStringExtra("podium.theme") }?.let { theme ->
            val current = graph.deviceSettings.appearance.value
            graph.deviceSettings.setAppearance(current.copy(screen = current.screen.copy(lyricsTheme = theme)))
        }
        // Classic lyrics' paper, as Settings sets it (D-100): --es podium.background AUTOMATIC | BLACK | WHITE
        "lyrics-background" -> app.podium.core.designsystem.theme.LyricsBackground.entries.firstOrNull { it.name == intent.getStringExtra("podium.background") }?.let { choice ->
            val current = graph.deviceSettings.appearance.value
            graph.deviceSettings.setAppearance(current.copy(screen = current.screen.copy(lyricsBackground = choice)))
        }
        "pause" -> graph.playbackController.pause()
        "play" -> if (graph.playbackController.snapshot.value.intent != PlayIntent.PLAY) graph.playbackController.play()
        "next" -> graph.playbackController.next()
        "previous" -> graph.playbackController.previous()
        // Full screen, as Settings sets it (D-85): --ez podium.on true | false.
        "full-screen" -> graph.deviceSettings.setImmersive(intent.getBooleanExtra("podium.on", true))
        // Music folders, as Settings sets them (D-32): --es podium.include Music/ reads only that
        // folder; no extra reads everything again.
        "music-folders" -> graph.musicFolders.select(
            app.podium.sources.api.FolderSelection(included = setOfNotNull(intent.getStringExtra("podium.include"))),
        )
    }
}

/** Invented words for the test tones (no song's lyrics are ever bundled). */
private val DEMO_LINES = listOf(
    "Quiet lights along the water",
    "every window keeps a song",
    "carry me across the evening",
    "Slow and steady goes the night",
    "hold the line and let it run",
    "till the morning finds us home",
)
