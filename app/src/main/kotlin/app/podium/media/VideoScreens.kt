package app.podium.media

import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.comparisons.compareBy
import kotlin.comparisons.compareByDescending
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.podium.core.designsystem.component.FocusList
import app.podium.core.designsystem.component.ListInputEffect
import app.podium.core.designsystem.component.LoadingScreen
import app.podium.core.designsystem.component.LocalScreenInsets
import app.podium.core.designsystem.component.MenuPreview
import app.podium.core.designsystem.component.MenuRow
import app.podium.core.designsystem.component.MessageState
import app.podium.core.designsystem.component.formatDuration
import app.podium.core.designsystem.symbol.PodiumSymbol
import app.podium.core.designsystem.theme.PodiumTheme
import app.podium.core.designsystem.theme.Spacing
import app.podium.core.designsystem.type.PodiumText
import app.podium.core.interaction.InputTargetEffect
import app.podium.core.interaction.PodiumInput
import app.podium.core.interaction.WheelButton
import app.podium.core.interaction.WheelContext
import app.podium.core.interaction.rememberFocusListState
import app.podium.core.interaction.rememberPodiumHaptics

private sealed interface VideoRow {
    data object Request : VideoRow
    data object Sort : VideoRow
    data class Entry(val item: MediaItem, val index: Int) : VideoRow
}

private enum class VideoSort(val label: String) {
    DATE("日期"),
    NAME("名称"),
    SIZE("大小"),
    RESOLUTION("分辨率"),
}

private fun List<MediaItem>.sortedBy(sort: VideoSort): List<MediaItem> = when (sort) {
    VideoSort.DATE -> sortedWith(compareByDescending(MediaItem::dateModified))
    VideoSort.NAME -> sortedWith(compareBy { it.name.lowercase(Locale.ROOT) })
    VideoSort.SIZE -> sortedWith(compareByDescending<MediaItem> { it.sizeBytes }.thenByDescending(MediaItem::dateModified))
    VideoSort.RESOLUTION -> sortedWith(compareByDescending<MediaItem> { it.width * it.height }.thenByDescending(MediaItem::dateModified))
}

/** Process-local handoff for the player, so a sorted gallery opens the same video after navigation. */
internal object VideoGalleryState {
    var lastItems: List<MediaItem> = emptyList()
}

/** The device's videos: a focused list of first frames; Center opens the player on the focused one. */
@Composable
fun VideoGalleryScreen(
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    onOpen: (index: Int) -> Unit,
) {
    val context = LocalContext.current
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var sort by rememberSaveable { mutableStateOf(VideoSort.DATE) }
    var loading by remember { mutableStateOf(permissionGranted) }
    LaunchedEffect(permissionGranted) {
        if (!permissionGranted) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        items = LocalMedia.videos(context)
        loading = false
    }
    val sorted = remember(items, sort) { items.sortedBy(sort) }
    VideoGalleryState.lastItems = sorted
    val rows = remember(sorted) {
        buildList<VideoRow> {
            add(VideoRow.Sort)
            sorted.forEachIndexed { i, item -> add(VideoRow.Entry(item, i)) }
        }
    }
    val focus = rememberFocusListState("videos")
    val activate: (Int) -> Unit = { i ->
        when (val row = rows.getOrNull(i)) {
            is VideoRow.Entry -> onOpen(row.index)
            VideoRow.Sort -> sort = VideoSort.entries[(sort.ordinal + 1) % VideoSort.entries.size]
            VideoRow.Request, null -> Unit
        }
    }
    ListInputEffect(focus, onActivate = activate)
    val insets = LocalScreenInsets.current

    when {
        !permissionGranted -> FocusList(
            items = listOf(VideoRow.Request),
            state = focus,
            key = { "request" },
            contentPadding = insets.listPadding(),
            onActivate = { onRequestPermission() },
            preview = { MenuPreview.None },
            modifier = Modifier.fillMaxSize(),
        ) { _, _, focused ->
            MenuRow("允许访问视频", focused, leading = PodiumSymbol.Play)
        }
        loading -> LoadingScreen("正在读取视频")
        items.isEmpty() -> Box(Modifier.fillMaxSize().padding(top = insets.top, bottom = insets.bottom), contentAlignment = Alignment.Center) {
            MessageState(PodiumSymbol.Play, "暂无视频", "本机没有可播放的视频。")
        }
        else -> FocusList(
            items = rows,
            state = focus,
            key = { row -> if (row is VideoRow.Entry) row.item.uri else if (row is VideoRow.Sort) "sort" else "request" },
            contentPadding = insets.listPadding(),
            onActivate = activate,
            preview = { MenuPreview.None },
            modifier = Modifier.fillMaxSize(),
        ) { row, _, focused ->
            when (row) {
                VideoRow.Request -> Unit
                VideoRow.Sort -> MenuRow(
                    "排序：${sort.label}",
                    focused,
                    leading = PodiumSymbol.DragHandle,
                )
                is VideoRow.Entry -> MediaRow(
                    item = row.item,
                    focused = focused,
                    subtitle = "${formatDate(row.item.dateModified)} · ${row.item.width} × ${row.item.height} · ${formatSize(row.item.sizeBytes)}",
                    trailing = formatDuration(row.item.durationMs),
                    video = true,
                )
            }
        }
    }
}

/** Full-screen embedded player: Android framework VideoView, rotation seeks and side buttons switch videos. */
@Composable
fun VideoPlayerScreen(initialIndex: Int) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    LaunchedEffect(Unit) { items = VideoGalleryState.lastItems.ifEmpty { LocalMedia.videos(context) } }
    var index by rememberSaveable { mutableIntStateOf(initialIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0))) }
    LaunchedEffect(items.size) { index = index.coerceIn(0, items.lastIndex.coerceAtLeast(0)) }
    val item = items.getOrNull(index)
    val videoView = remember { VideoView(context) }
    var playing by rememberSaveable { mutableStateOf(true) }
    var currentMs by rememberSaveable { mutableLongStateOf(0L) }
    var durationMs by rememberSaveable { mutableLongStateOf(item?.durationMs ?: 0L) }
    var failed by remember { mutableStateOf(false) }
    val haptics = rememberPodiumHaptics()

    val togglePlayback = {
        if (videoView.isPlaying) {
            videoView.pause()
            playing = false
        } else {
            videoView.start()
            playing = true
        }
        haptics.playPause(videoView.isPlaying)
    }

    val seekBy = { deltaMs: Long ->
        if (durationMs > 0L) {
            val target = (videoView.currentPosition + deltaMs.toInt()).coerceIn(0, durationMs.toInt())
            videoView.seekTo(target)
            currentMs = target.toLong()
            haptics.navigate(deltaMs > 0L)
        }
    }

    InputTargetEffect(WheelContext.LIST_FOCUS) { input ->
        when (input) {
            is PodiumInput.Rotate -> {
                // Rotation seeks five seconds per detent; previous/next buttons switch videos.
                seekBy(input.detents * 5_000L)
                true
            }
            is PodiumInput.Press -> when (input.button) {
                WheelButton.NEXT -> {
                    if (index < items.lastIndex) {
                        index += 1
                        haptics.navigate(true)
                    } else haptics.boundary()
                    true
                }
                WheelButton.PREVIOUS -> {
                    if (index > 0) {
                        index -= 1
                        haptics.navigate(false)
                    } else haptics.boundary()
                    true
                }
                WheelButton.PLAY_PAUSE, WheelButton.CENTER -> {
                    togglePlayback()
                    true
                }
                else -> false
            }
            else -> false
        }
    }

    LaunchedEffect(index, item?.uri) {
        if (item == null) {
            failed = false
            return@LaunchedEffect
        }
        failed = false
        videoView.setOnCompletionListener { playing = false }
        videoView.setOnErrorListener { _: MediaPlayer?, _: Int, _: Int -> failed = true; false }
        runCatching {
            videoView.setVideoURI(Uri.parse(item.uri))
            videoView.start()
        }.onFailure { failed = true }
        playing = true
    }

    LaunchedEffect(index, item?.uri) {
        currentMs = 0L
        durationMs = item?.durationMs ?: 0L
        while (true) {
            runCatching {
                val readyDuration = videoView.duration
                if (readyDuration > 0) durationMs = readyDuration.toLong()
                currentMs = videoView.currentPosition.toLong()
            }
            delay(300)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> videoView.pause()
                Lifecycle.Event.ON_RESUME -> if (playing) videoView.start()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            videoView.stopPlayback()
        }
    }

    val retry: (() -> Unit)? = item?.let { media ->
        {
            failed = false
            videoView.setVideoURI(Uri.parse(media.uri))
            videoView.start()
            playing = true
        }
    }
    Box(Modifier.fillMaxSize().background(PodiumTheme.colors.canvas)) {
        AndroidView(
            factory = { videoView },
            modifier = Modifier.fillMaxSize(),
        )
        if (failed) {
            val canGoNext = index < items.lastIndex
            Column(
                Modifier
                    .align(Alignment.Center)
                    .clickable(enabled = retry != null) { retry?.invoke() },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PodiumText("视频无法播放", PodiumTheme.type.row, PodiumTheme.colors.labelPrimary)
                PodiumText("格式不受支持或文件已损坏，点击重试", PodiumTheme.type.rowSecondary, PodiumTheme.colors.labelSecondary)
                if (canGoNext) {
                    PodiumText(
                        "下一个",
                        PodiumTheme.type.rowSecondary,
                        color = PodiumTheme.colors.labelPrimary,
                        modifier = Modifier
                            .padding(top = Spacing.s)
                            .clickable {
                                haptics.navigate(true)
                                index += 1
                            },
                    )
                }
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(Spacing.gutter),
        ) {
            PodiumText(
                item?.name?.ifBlank { "未命名" } ?: "未选择视频",
                PodiumTheme.type.row,
                color = PodiumTheme.colors.labelPrimary,
                maxLines = 1,
            )
            val meta = item
            if (meta != null) {
                PodiumText(
                    "${formatDate(meta.dateModified)} · ${meta.width} × ${meta.height} · ${formatSize(meta.sizeBytes)}" +
                        (formatDuration(meta.durationMs)?.let { " · $it" } ?: ""),
                    PodiumTheme.type.rowSecondary,
                    color = PodiumTheme.colors.labelSecondary,
                    maxLines = 1,
                )
            }
            val progress = if (durationMs > 0L) {
                (currentMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
            Row(Modifier.fillMaxWidth()) {
                PodiumText(
                    formatDuration(currentMs) ?: "0:00",
                    PodiumTheme.type.rowSecondary,
                    color = PodiumTheme.colors.labelSecondary,
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                PodiumText(
                    formatDuration(durationMs) ?: "",
                    PodiumTheme.type.rowSecondary,
                    color = PodiumTheme.colors.labelSecondary,
                    maxLines = 1,
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(PodiumTheme.colors.canvasRaised)
                    .pointerInput(index, durationMs) {
                        detectTapGestures { offset ->
                            if (durationMs > 0L) {
                                val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                                val target = (fraction * durationMs).toInt().coerceIn(0, durationMs.toInt())
                                videoView.seekTo(target)
                                currentMs = target.toLong()
                            }
                        }
                    },
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress)
                        .background(PodiumTheme.colors.labelPrimary),
                )
            }
            PodiumText(
                if (playing) "正在播放 · 滚轮快进/快退" else "已暂停 · 播放键继续",
                PodiumTheme.type.rowSecondary,
                color = PodiumTheme.colors.labelSecondary,
                maxLines = 1,
            )
        }
    }
}
