package app.podium

import android.content.Context
import android.provider.MediaStore
import app.podium.core.lyrics.LyricsAttribution
import app.podium.core.lyrics.LyricsProvider
import app.podium.core.lyrics.LyricsRequest
import app.podium.core.lyrics.LrcParser
import app.podium.core.lyrics.ProviderAnswer
import java.io.File
import java.text.Normalizer

/**
 * Reads a local sibling `.lrc` file next to the matched MediaStore audio row. Nothing leaves the
 * device: matching uses the song's own metadata, and lyrics are read from the audio file's folder.
 */
class LocalLrcProvider(private val context: Context) : LyricsProvider {

    override val id = "local"
    override val attribution = LyricsAttribution("本地", "")

    override suspend fun lookup(request: LyricsRequest): ProviderAnswer {
        if (request.title.isBlank() || request.artist.isBlank()) return ProviderAnswer.NotFound
        val audio = findAudioFile(request) ?: return ProviderAnswer.NotFound
        val lrc = siblingLrc(audio) ?: return ProviderAnswer.NotFound
        val text = runCatching { lrc.readText(Charsets.UTF_8) }.getOrNull() ?: return ProviderAnswer.NotFound
        LrcParser.synced(text)?.let { return ProviderAnswer.Found(it) }
        LrcParser.plain(text)?.let { return ProviderAnswer.Found(it) }
        return ProviderAnswer.NotFound
    }

    private fun findAudioFile(request: LyricsRequest): File? {
        val resolver = context.contentResolver
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATA,
        )
        val wantedTitle = request.title.normalized()
        val wantedArtist = request.artist.normalized()
        val wantedAlbum = request.album?.normalized().orEmpty()
        var best: Pair<File, Int>? = null
        try {
            resolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val title = c.string(MediaStore.Audio.Media.TITLE).orEmpty().normalized()
                    val artist = c.string(MediaStore.Audio.Media.ARTIST).orEmpty().normalized()
                    val album = c.string(MediaStore.Audio.Media.ALBUM).orEmpty().normalized()
                    val duration = c.long(MediaStore.Audio.Media.DURATION)
                    if (title != wantedTitle || artist != wantedArtist) continue
                    if (wantedAlbum.isNotEmpty() && album.isNotEmpty() && album != wantedAlbum) continue
                    if (request.durationMs != null && duration > 0 && kotlin.math.abs(duration - request.durationMs!!) > 5_000L) continue
                    val file = audioFile(c) ?: continue
                    var score = 1
                    if (album == wantedAlbum && wantedAlbum.isNotEmpty()) score += 2
                    if (best == null || score > best!!.second) best = file to score
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("LocalLrcProvider", "Local lyrics lookup failed", e)
            return null
        }
        return best?.first
    }

    private fun audioFile(c: android.database.Cursor): File? {
        val relativePath = c.string(MediaStore.Audio.Media.RELATIVE_PATH)
        val name = c.string(MediaStore.Audio.Media.DISPLAY_NAME)
        if (!relativePath.isNullOrBlank() && !name.isNullOrBlank()) {
            return File(android.os.Environment.getExternalStorageDirectory(), "$relativePath/$name").takeIf { it.isFile }
        }
        val data = c.string(MediaStore.Audio.Media.DATA)
        return data?.let(::File)?.takeIf { it.isFile }
    }

    private fun siblingLrc(audio: File): File? {
        val dir = audio.parentFile ?: return null
        val stem = audio.nameWithoutExtension
        return listOf("$stem.lrc", "$stem.LRC")
            .map { File(dir, it) }
            .firstOrNull { it.isFile }
    }

    private fun android.database.Cursor.string(column: String): String? =
        runCatching { getString(getColumnIndexOrThrow(column)) }.getOrNull()

    private fun android.database.Cursor.long(column: String): Long =
        runCatching { getLong(getColumnIndexOrThrow(column)) }.getOrDefault(0L)

    private fun String.normalized(): String = Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "")
        .lowercase()
        .replace(Regex("\\s+"), "")
}
