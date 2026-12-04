package app.podium

import android.app.Application
import app.podium.core.common.BuiltInWallpaperFeature
import app.podium.player.service.PlaybackDependencies

class PodiumApplication : Application(), PlaybackDependencies.Provider {

    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        BuiltInWallpaperFeature.enabled = BuildConfig.HAS_BUILTIN_WALLPAPER
        graph = AppGraph(this)
    }

    override val playbackDependencies: PlaybackDependencies
        get() = graph.playbackDependencies
}
