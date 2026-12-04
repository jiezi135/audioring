package app.podium.core.common

/**
 * Runtime switch for the bundled wallpaper picker. The app flavor sets this from its BuildConfig;
 * the default stays enabled so library/preview code keeps the usual behavior.
 */
object BuiltInWallpaperFeature {
    var enabled: Boolean = true
}
