package app.podium.media

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.collection.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pictures and videos on this device. */
enum class MediaKind(val permission33: String) {
    IMAGE(Manifest.permission.READ_MEDIA_IMAGES),
    VIDEO(Manifest.permission.READ_MEDIA_VIDEO),
}

/** One browsable item from the device media library. */
data class MediaItem(
    val id: Long,
    val uri: String,
    val name: String,
    val dateModified: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val mimeType: String,
    val durationMs: Long?,
    val bucket: String = "",
)

/** Reads the device's images straight from MediaStore; nothing is copied or uploaded. */
object LocalMedia {

    fun permission(kind: MediaKind): String =
        if (Build.VERSION.SDK_INT >= 33) kind.permission33 else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasPermission(context: Context, kind: MediaKind): Boolean =
        ContextCompat.checkSelfPermission(context, permission(kind)) == PackageManager.PERMISSION_GRANTED

    suspend fun images(context: Context): List<MediaItem> =
        query(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, includeDuration = false)

    suspend fun videos(context: Context): List<MediaItem> =
        query(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, includeDuration = true)

    private suspend fun query(
        context: Context,
        base: Uri,
        includeDuration: Boolean,
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            }
            if (includeDuration) add(MediaStore.Video.Media.DURATION)
        }.toTypedArray()
        val out = ArrayList<MediaItem>()
        try {
            context.contentResolver.query(
                base,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.long(MediaStore.MediaColumns._ID)
                    val uri = ContentUris.withAppendedId(base, id)
                    val bucket = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        c.string(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME).orEmpty()
                    } else {
                        ""
                    }
                    out += MediaItem(
                        id = id,
                        uri = uri.toString(),
                        name = c.string(MediaStore.MediaColumns.DISPLAY_NAME).orEmpty(),
                        dateModified = c.long(MediaStore.MediaColumns.DATE_MODIFIED),
                        width = c.int(MediaStore.MediaColumns.WIDTH),
                        height = c.int(MediaStore.MediaColumns.HEIGHT),
                        sizeBytes = c.long(MediaStore.MediaColumns.SIZE),
                        mimeType = c.string(MediaStore.MediaColumns.MIME_TYPE).orEmpty(),
                        durationMs = if (includeDuration) c.long(MediaStore.Video.Media.DURATION) else null,
                        bucket = bucket,
                    )
                }
            }
        } catch (e: Exception) {
            // Permission denial, a revoked URI, or a broken cursor must not crash the gallery:
            // the screens show the empty/access-prompt state instead of an exception.
            android.util.Log.w("LocalMedia", "MediaStore query failed for $base", e)
            return@withContext emptyList()
        }
        out
    }

    private fun android.database.Cursor.string(column: String): String? =
        runCatching { getString(getColumnIndexOrThrow(column)) }.getOrNull()

    private fun android.database.Cursor.long(column: String): Long =
        runCatching { getLong(getColumnIndexOrThrow(column)) }.getOrDefault(0L)

    private fun android.database.Cursor.int(column: String): Int =
        runCatching { getInt(getColumnIndexOrThrow(column)) }.getOrDefault(0)
}

/** Small decoded thumbnails, kept in a memory cache; full-resolution pictures are decoded on demand. */
object Thumbnails {
    data class Thumbnail(val bitmap: ImageBitmap, val width: Int, val height: Int)

    private val cache = LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8).toInt())

    /** Drop decoded thumbnails and video frames; files on disk are removed separately. */
    fun clearCache() = cache.evictAll()

    /** Synchronous cache lookup so a recycled tile can seed its state before IO decoding resumes. */
    fun cached(uri: String, edgePx: Int): ImageBitmap? = cache.get("$uri@$edgePx")

    suspend fun load(context: Context, uri: String, edgePx: Int): ImageBitmap? =
        loadThumbnail(context, uri, edgePx)?.bitmap

    suspend fun loadThumbnail(context: Context, uri: String, edgePx: Int): Thumbnail? = withContext(Dispatchers.IO) {
        runCatching {
            val key = "$uri@$edgePx"
            cache.get(key)?.let { cached ->
                return@withContext Thumbnail(cached, cached.width, cached.height)
            }
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= edgePx) sample *= 2
            val rawBitmap = resolver.openInputStream(Uri.parse(uri))?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@withContext null
            val bitmap = uprightBitmap(context, rawBitmap, Uri.parse(uri))
            val thumbnail = bitmap.asImageBitmap().also { cache.put(key, it) }
            Thumbnail(thumbnail, thumbnail.width, thumbnail.height)
        }.getOrNull()
    }

    private fun uprightBitmap(context: Context, bitmap: Bitmap, uri: Uri): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        if (orientation == ExifInterface.ORIENTATION_NORMAL) return bitmap
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated != bitmap) bitmap.recycle()
        return rotated
    }

    suspend fun videoFrame(context: Context, uri: String, edgePx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = "video:$uri@$edgePx"
        cache.get(key)?.let { return@withContext it }
        val retriever = MediaMetadataRetriever()
        val bitmap = runCatching {
            retriever.setDataSource(context, Uri.parse(uri))
            retriever.frameAtTime
        }.getOrNull()
        retriever.release()
        bitmap?.asImageBitmap()?.also { cache.put(key, it) }
    }
}

internal fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = listOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) { value /= 1024.0; unit++ }
    return String.format(Locale.ROOT, "%.1f %s", value, units[unit])
}

internal fun formatDate(ms: Long): String {
    if (ms <= 0) return ""
    return SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(ms))
}
