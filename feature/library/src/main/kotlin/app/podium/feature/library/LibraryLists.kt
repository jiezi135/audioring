package app.podium.feature.library

import app.podium.core.designsystem.component.MenuAction
import app.podium.core.designsystem.component.MenuSpec
import app.podium.core.designsystem.component.OverlayHost
import app.podium.core.designsystem.component.formatDuration
import app.podium.core.model.QualityLabel
import app.podium.core.model.Track
import java.text.Normalizer
import java.util.Locale
import kotlin.comparisons.compareBy
import kotlin.comparisons.compareByDescending

/** Song list orders (Music ▸ Songs, Favorites, album and playlist songs). */
enum class SongSort(val label: String) {
    TITLE("标题"),
    ARTIST("歌手"),
    ALBUM("专辑"),
    YEAR("年份"),
    DURATION("时长"),
}

/** Name-based list orders (albums, artists, playlists). */
enum class NameSort(val label: String) {
    NAME("名称"),
    DETAIL("副信息"),
    COUNT("数量"),
    YEAR("年份"),
}

/** Fold accents, case and spaces away, so a search matches loosely across keyboards. */
internal fun String.normalizedSearch(): String = Normalizer.normalize(this, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}"), "")
    .lowercase()
    .replace(Regex("\\s+"), "")

internal fun matchesTrack(track: Track, query: String): Boolean {
    if (query.isBlank()) return true
    val hay = listOf(track.title, track.artistDisplay, track.album?.title.orEmpty()).joinToString(" ").normalizedSearch()
    return query.normalizedSearch() in hay
}

private sealed interface NaturalToken {
    data class Text(val value: String) : NaturalToken
    data class Number(val value: Long) : NaturalToken
}

private val chineseDigitValues = mapOf(
    '零' to 0L, '一' to 1L, '二' to 2L, '两' to 2L, '三' to 3L,
    '四' to 4L, '五' to 5L, '六' to 6L, '七' to 7L, '八' to 8L, '九' to 9L,
)

private fun parseChineseNumber(text: String, start: Int): Pair<Int, Long>? {
    var i = start
    var total = 0L
    var current = 0L
    while (i < text.length) {
        val digit = chineseDigitValues[text[i]]
        if (digit != null) {
            current = current * 10 + digit
            i++
            continue
        }
        when (text[i]) {
            '十' -> {
                current = if (current == 0L) 1L else current
                total += current * 10
                current = 0
                i++
            }
            '百' -> {
                total += current * 100
                current = 0
                i++
            }
            '千' -> {
                total += current * 1000
                current = 0
                i++
            }
            else -> break
        }
    }
    return if (i == start) null else i to total + current
}

private fun naturalTokens(title: String): List<NaturalToken> {
    val source = title.normalizedSearch()
    val tokens = mutableListOf<NaturalToken>()
    var text = StringBuilder()
    fun flushText() {
        if (text.isNotEmpty()) {
            tokens += NaturalToken.Text(text.toString())
            text = StringBuilder()
        }
    }

    var i = 0
    while (i < source.length) {
        val c = source[i]
        when {
            c.isDigit() -> {
                flushText()
                var end = i + 1
                while (end < source.length && source[end].isDigit()) end++
                tokens += NaturalToken.Number(source.substring(i, end).toLong())
                i = end
            }
            chineseDigitValues.containsKey(c) -> {
                flushText()
                val parsed = parseChineseNumber(source, i)
                if (parsed != null) {
                    tokens += NaturalToken.Number(parsed.second)
                    i = parsed.first
                } else {
                    text.append(c)
                    i++
                }
            }
            else -> {
                text.append(c)
                i++
            }
        }
    }
    flushText()
    return tokens
}

private val naturalTitleOrder: Comparator<String> = Comparator { a, b ->
    val first = naturalTokens(a)
    val second = naturalTokens(b)
    for (index in 0 until minOf(first.size, second.size)) {
        val left = first[index]
        val right = second[index]
        val comparison = when {
            left is NaturalToken.Number && right is NaturalToken.Number -> left.value.compareTo(right.value)
            left is NaturalToken.Text && right is NaturalToken.Text -> left.value.compareTo(right.value)
            left is NaturalToken.Number -> -1
            else -> 1
        }
        if (comparison != 0) return@Comparator comparison
    }
    first.size.compareTo(second.size)
}

private fun <T> naturalOrder(selector: (T) -> String): Comparator<T> = Comparator { a, b ->
    naturalTitleOrder.compare(selector(a), selector(b))
}

internal fun List<Track>.filterTracks(query: String): List<Track> = filter { matchesTrack(it, query) }

internal fun List<Track>.sortTracks(sort: SongSort): List<Track> = when (sort) {
    SongSort.TITLE -> sortedWith(naturalOrder { it.title })
    SongSort.ARTIST -> sortedWith(compareBy({ it.artistDisplay.normalizedSearch() }, { it.title.normalizedSearch() }))
    SongSort.ALBUM -> sortedWith(compareBy({ it.album?.title.orEmpty().normalizedSearch() }, { it.title.normalizedSearch() }))
    SongSort.YEAR -> sortedWith(compareBy({ it.releaseDate?.year ?: Int.MAX_VALUE }, { it.title.normalizedSearch() }))
    SongSort.DURATION -> sortedWith(compareBy({ it.durationMs ?: Long.MAX_VALUE }, { it.title.normalizedSearch() }))
}

internal fun matchesAlbum(album: LibraryAlbum, query: String): Boolean {
    if (query.isBlank()) return true
    val hay = "${album.title} ${album.artist}".normalizedSearch()
    return query.normalizedSearch() in hay
}

internal fun List<LibraryAlbum>.sortAlbums(sort: NameSort): List<LibraryAlbum> = when (sort) {
    NameSort.NAME -> sortedWith(naturalOrder { it.title })
    NameSort.DETAIL -> sortedWith(compareBy({ it.artist.normalizedSearch() }, { it.title.normalizedSearch() }))
    NameSort.COUNT -> sortedWith(compareByDescending<LibraryAlbum> { it.trackCount }.thenBy { it.title.normalizedSearch() })
    NameSort.YEAR -> sortedWith(compareBy({ it.year ?: Int.MAX_VALUE }, { it.title.normalizedSearch() }))
}

internal fun matchesArtist(artist: LibraryArtist, query: String): Boolean {
    if (query.isBlank()) return true
    return query.normalizedSearch() in artist.name.normalizedSearch()
}

internal fun List<LibraryArtist>.sortArtists(sort: NameSort): List<LibraryArtist> = when (sort) {
    NameSort.NAME -> sortedWith(naturalOrder { it.name })
    NameSort.DETAIL -> sortedWith(compareBy({ it.trackCount }, { it.name.normalizedSearch() }))
    NameSort.COUNT -> sortedWith(compareByDescending<LibraryArtist> { it.trackCount }.thenBy { it.name.normalizedSearch() })
    NameSort.YEAR -> sortedWith(compareBy { it.name.normalizedSearch() })
}

internal fun matchesPlaylist(playlist: LibraryPlaylist, query: String): Boolean {
    if (query.isBlank()) return true
    return query.normalizedSearch() in playlist.name.normalizedSearch()
}

/** First letter for iPod-style alphabetical sections; non-Latin names fall into the "#" group. */
internal fun String.alphabetSection(): String {
    val key = normalizedSearch()
    val first = key.firstOrNull() ?: return "#"
    return if (first in 'a'..'z') first.uppercaseChar().toString() else "#"
}

/**
 * The "song information" menu action: an overlay listing the metadata that exists (artist, album,
 * duration, year, track number); missing fields are never invented.
 */
internal fun trackInfoMenu(overlay: OverlayHost, track: Track): MenuAction {
    return MenuAction("歌曲信息") {
        overlay.show(
            MenuSpec(
                track.title,
                buildList {
                    track.artistDisplay.takeIf { it.isNotBlank() }?.let { add(MenuAction("歌手", enabled = false, note = it) {}) }
                    track.album?.title?.let { add(MenuAction("专辑", enabled = false, note = it) {}) }
                    track.durationMs?.let { add(MenuAction("时长", enabled = false, note = formatDuration(it)) {}) }
                    track.releaseDate?.year?.let { add(MenuAction("年份", enabled = false, note = it.toString()) {}) }
                    track.discNumber?.takeIf { it > 0 }?.let { add(MenuAction("碟号", enabled = false, note = it.toString()) {}) }
                    track.trackNumber?.let { add(MenuAction("曲目号", enabled = false, note = it.toString()) {}) }
                    track.advertisedQualities.firstOrNull()?.let(QualityLabel::format)?.let {
                        add(MenuAction("格式/音质", enabled = false, note = it) {})
                    }
                    track.sizeBytes?.takeIf { it > 0 }?.let { add(MenuAction("文件大小", enabled = false, note = formatBytes(it)) {}) }
                    track.folder?.takeIf { it.isNotBlank() }?.let { add(MenuAction("所在文件夹", enabled = false, note = it) {}) }
                },
            ),
        )
    }
}

private fun formatBytes(bytes: Long): String {
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    return String.format(Locale.ROOT, if (unit == 0) "%.0f %s" else "%.1f %s", value, units[unit])
}
