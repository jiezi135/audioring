package app.podium

import android.content.Context
import app.podium.sources.api.MusicSource

/** Debug builds: no extra sources in this local-only build. */
internal fun buildVariantSources(context: Context): List<MusicSource> = emptyList()
