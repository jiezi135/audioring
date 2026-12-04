package app.podium.media

import android.content.Context

/** Tiny persisted marker for pictures the listener returns to. It stores URIs only; files stay untouched. */
internal class ImageFavoriteStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("image_favorites", Context.MODE_PRIVATE)

    fun favorites(): Set<String> = prefs.getStringSet(KEY_FAVORITES, emptySet()).orEmpty().toSet()

    fun isFavorite(uri: String): Boolean = uri in favorites()

    /** Returns the new favorite state. */
    fun toggle(uri: String): Boolean {
        val current = favorites().toMutableSet()
        val nowFavorite = if (uri in current) {
            current -= uri
            false
        } else {
            current += uri
            true
        }
        prefs.edit().putStringSet(KEY_FAVORITES, current).apply()
        return nowFavorite
    }

    private companion object {
        const val KEY_FAVORITES = "uris"
    }
}
