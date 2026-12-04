package app.podium.media

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import java.util.Locale
import kotlinx.coroutines.delay
import kotlin.comparisons.compareBy
import kotlin.comparisons.compareByDescending
import app.podium.core.designsystem.component.ListInputEffect
import app.podium.core.designsystem.component.LocalRowPadding
import app.podium.core.designsystem.component.LocalScreenInsets
import app.podium.core.designsystem.component.LoadingScreen
import app.podium.core.designsystem.component.MenuRow
import app.podium.core.designsystem.component.MessageState
import app.podium.core.designsystem.type.PodiumText
import app.podium.core.designsystem.symbol.PodiumSymbol
import app.podium.core.designsystem.symbol.Symbol
import app.podium.core.designsystem.theme.PodiumTheme
import app.podium.core.designsystem.theme.Spacing
import app.podium.core.interaction.InputTargetEffect
import app.podium.core.interaction.PodiumInput
import app.podium.core.interaction.WheelButton
import app.podium.core.interaction.WheelContext
import app.podium.core.interaction.rememberFocusListState
import app.podium.core.interaction.rememberPodiumHaptics

private enum class ImageSort(val label: String) {
    DATE("日期"),
    NAME("名称"),
    SIZE("大小"),
    RESOLUTION("分辨率"),
}

private fun List<MediaItem>.sortedBy(sort: ImageSort): List<MediaItem> = when (sort) {
    ImageSort.DATE -> sortedWith(compareByDescending(MediaItem::dateModified))
    ImageSort.NAME -> sortedWith(compareBy { it.name.lowercase(Locale.ROOT) })
    ImageSort.SIZE -> sortedWith(compareByDescending<MediaItem> { it.sizeBytes }.thenByDescending(MediaItem::dateModified))
    ImageSort.RESOLUTION -> sortedWith(compareByDescending<MediaItem> { it.width * it.height }.thenByDescending(MediaItem::dateModified))
}

/** Process-local handoff for the viewer, so a sorted gallery opens the same picture after navigation. */
internal object ImageGalleryState {
    var lastItems: List<MediaItem> = emptyList()
}

/** The device's pictures: a thumbnail grid; the wheel moves focus, Center opens the focused picture. */
@Composable
fun ImageGalleryScreen(
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    onOpen: (index: Int) -> Unit,
) {
    val context = LocalContext.current
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var sort by rememberSaveable { mutableStateOf(ImageSort.DATE) }
    var loading by remember { mutableStateOf(permissionGranted) }
    LaunchedEffect(permissionGranted) {
        if (!permissionGranted) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        items = LocalMedia.images(context)
        loading = false
    }
    val sorted = remember(items, sort) { items.sortedBy(sort) }
    ImageGalleryState.lastItems = sorted
    val albumCount = remember(sorted) {
        sorted.mapNotNull { it.bucket.takeIf(String::isNotBlank) }.distinct().size
    }

    val focus = rememberFocusListState("images-grid")
    val gridState = rememberLazyStaggeredGridState()
    SideEffect {
        focus.itemCount = sorted.size
        focus.isFocusable = { true }
    }
    LaunchedEffect(sorted.size, focus.focusedIndex) {
        val target = focus.focusedIndex.coerceIn(0, sorted.lastIndex.coerceAtLeast(0))
        focus.focus(target)
        if (sorted.isNotEmpty()) gridState.animateScrollToItem(target)
    }
    ListInputEffect(
        focus,
        onActivate = onOpen,
        onLongPress = {
            sort = ImageSort.entries[(sort.ordinal + 1) % ImageSort.entries.size]
        },
    )

    val insets = LocalScreenInsets.current
    val colors = PodiumTheme.colors

    when {
        !permissionGranted -> Box(
            Modifier.fillMaxSize().padding(top = insets.top, bottom = insets.bottom),
            contentAlignment = Alignment.Center,
        ) {
            MenuRow(
                "允许访问图片",
                focused = false,
                leading = PodiumSymbol.Image,
                modifier = Modifier.clickable(onClick = onRequestPermission),
            )
        }
        loading -> LoadingScreen("正在读取图片")
        items.isEmpty() -> Box(Modifier.fillMaxSize().padding(top = insets.top, bottom = insets.bottom), contentAlignment = Alignment.Center) {
            MessageState(PodiumSymbol.Image, "暂无图片", "本机没有可浏览的图片。")
        }
        else -> Column(
            Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .padding(top = insets.top, bottom = insets.bottom),
            verticalArrangement = Arrangement.Top,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = LocalRowPadding.current, vertical = Spacing.xs),
                horizontalArrangement = Arrangement.End,
            ) {
                PodiumText(
                    "${sorted.size} 张照片 · $albumCount 个相册",
                    PodiumTheme.type.caption,
                    colors.labelSecondary,
                )
            }
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(2),
                state = gridState,
                modifier = Modifier.fillMaxSize().weight(1f).background(colors.canvas),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                contentPadding = PaddingValues(horizontal = LocalRowPadding.current, vertical = Spacing.s),
            ) {
                itemsIndexed(sorted, key = { _, item -> item.uri }) { index, item ->
                    val focused = index == focus.focusedIndex
                    GalleryTile(
                        item = item,
                        focused = focused,
                        onClick = {
                            focus.focus(index)
                            onOpen(index)
                        },
                    )
                }
            }
        }
    }
}

/** One thumbnail row shared by the picture and video libraries. */
@Composable
internal fun MediaRow(
    item: MediaItem,
    focused: Boolean,
    subtitle: String,
    trailing: String? = null,
    video: Boolean = false,
) {
    val colors = PodiumTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Spacing.trackRow)
            .padding(horizontal = LocalRowPadding.current, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ThumbnailImage(item.uri, Modifier.size(44.dp), video)
        Spacer(Modifier.width(Spacing.m))
        Column(Modifier.weight(1f)) {
            PodiumText(item.name.ifBlank { "未命名" }, PodiumTheme.type.row, color = colors.labelPrimary, maxLines = 1)
            PodiumText(subtitle, PodiumTheme.type.rowSecondary, color = colors.labelSecondary, maxLines = 1)
        }
        if (!trailing.isNullOrBlank()) {
            Spacer(Modifier.width(Spacing.s))
            PodiumText(trailing, PodiumTheme.type.footnote, color = colors.labelSecondary)
        }
    }
}

@Composable
private fun GalleryTile(item: MediaItem, focused: Boolean, onClick: () -> Unit) {
    val colors = PodiumTheme.colors
    val context = LocalContext.current
    val motion = PodiumTheme.motion
    val shape = RoundedCornerShape(10.dp)
    val scale by animateFloatAsState(
        if (focused) 1.07f else 0.97f,
        motion.focus(),
        label = "galleryTileScale",
    )
    val alpha by animateFloatAsState(
        if (focused) 1f else 0.70f,
        motion.fadeStandard(),
        label = "galleryTileAlpha",
    )
    val lift by animateDpAsState(
        if (focused) (-4).dp else 0.dp,
        motion.focus(),
        label = "galleryTileLift",
    )
    val elevation by animateDpAsState(
        if (focused) 14.dp else 0.dp,
        motion.focus(),
        label = "galleryTileElevation",
    )
    val placeholder = if (colors.isDark) Color(0xFF24272D) else Color(0xFFD9DCE0)
    val background by animateColorAsState(
        if (focused) Color.Black else placeholder,
        motion.fadeStandard(),
        label = "galleryTileBackground",
    )
    val cachedBitmap = remember(item.uri) { Thumbnails.cached(item.uri, 192) }
    val cachedThumbnail = cachedBitmap?.let { Thumbnails.Thumbnail(it, it.width, it.height) }
    val thumbnail by produceState<Thumbnails.Thumbnail?>(cachedThumbnail, item.uri) {
        value = Thumbnails.loadThumbnail(context, item.uri, 192)
    }
    val mediaRatio = if (item.width > 0 && item.height > 0) item.width.toFloat() / item.height else 1f
    val ratio = thumbnail?.let { it.width.toFloat() / it.height } ?: mediaRatio
    val density = LocalDensity.current
    Box(
        Modifier
            .aspectRatio(ratio)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
                translationY = with(density) { lift.toPx() }
            }
            .then(if (focused) Modifier.shadow(elevation, shape, ambientColor = Color.Black, spotColor = Color.Black) else Modifier)
            .clip(shape)
            .background(background)
            .then(if (focused) Modifier.border(2.dp, Color.White, shape) else Modifier)
            .clickable(onClick = onClick),
    ) {
        ThumbnailImage(item.uri, Modifier.fillMaxSize(), false, background, thumbnail?.bitmap)
    }
}

@Composable
private fun ThumbnailImage(
    uri: String,
    modifier: Modifier,
    video: Boolean = false,
    background: Color = PodiumTheme.colors.canvasRaised,
    bitmap: ImageBitmap? = null,
) {
    val context = LocalContext.current
    val cachedBitmap = bitmap ?: Thumbnails.cached(uri, 192)
    val loadedBitmap by produceState<ImageBitmap?>(cachedBitmap, uri, video, bitmap) {
        if (bitmap != null) {
            value = bitmap
            return@produceState
        }
        value = if (video) Thumbnails.videoFrame(context, uri, 192) else Thumbnails.load(context, uri, 192)
    }
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        loadedBitmap?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Full-screen picture viewer: swipe to move between pictures, pinch to zoom, rotate and pan. */
@Composable
fun PhotoViewerScreen(initialIndex: Int) {
    val context = LocalContext.current
    var items by remember { mutableStateOf(ImageGalleryState.lastItems) }
    LaunchedEffect(Unit) { if (items.isEmpty()) items = LocalMedia.images(context) }
    var index by rememberSaveable { mutableIntStateOf(initialIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0))) }
    LaunchedEffect(items.size) { index = index.coerceIn(0, items.lastIndex.coerceAtLeast(0)) }
    val item = items.getOrNull(index)
    val bitmap by produceState<ImageBitmap?>(null, item?.uri) { value = item?.let { Thumbnails.load(context, it.uri, 1024) } }

    val favoriteStore = remember { ImageFavoriteStore(context) }
    var favorite by remember { mutableStateOf(false) }
    LaunchedEffect(item?.uri) { favorite = item?.uri?.let(favoriteStore::isFavorite) == true }
    var slideshow by rememberSaveable { mutableStateOf(false) }
    var intervalMs by rememberSaveable { mutableIntStateOf(5_000) }
    val intervalChoices = remember { listOf(3_000, 5_000, 8_000, 10_000) }
    LaunchedEffect(slideshow, index, items.size, intervalMs) {
        if (slideshow && items.size > 1) {
            delay(intervalMs.toLong())
            index = (index + 1) % items.size
        }
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var rotation by remember { mutableFloatStateOf(0f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(index) {
        scale = 1f
        rotation = 0f
        offset = Offset.Zero
    }

    val haptics = rememberPodiumHaptics()
    InputTargetEffect(WheelContext.LIST_FOCUS) { input ->
        when (input) {
            is PodiumInput.Rotate -> {
                val last = items.lastIndex
                if (last > 0) {
                    val target = (index + input.detents).coerceIn(0, last)
                    if (target != index) index = target else haptics.boundary()
                }
                true
            }
            is PodiumInput.LongPress -> if (input.button == WheelButton.CENTER) {
                favorite = item?.uri?.let(favoriteStore::toggle) ?: false
                true
            } else false
            else -> false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(PodiumTheme.colors.canvas)) {
        val density = LocalDensity.current
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(index) {
                    detectTransformGestures { _, pan, zoom, rot ->
                        scale = (scale * zoom).coerceIn(1f, 4f)
                        rotation += rot
                        val maxX = with(density) { maxWidth.toPx() } * (scale - 1) / 2
                        val maxY = with(density) { maxHeight.toPx() } * (scale - 1) / 2
                        val next = offset + pan
                        offset = Offset(next.x.coerceIn(-maxX, maxX), next.y.coerceIn(-maxY, maxY))
                    }
                }
                .pointerInput(index) {
                    detectTapGestures(onDoubleTap = {
                        scale = if (scale > 1f) 1f else 2.5f
                        offset = Offset.Zero
                    })
                }
                .pointerInput(items.size) {
                    var drag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { drag = 0f },
                        onHorizontalDrag = { _, delta -> drag += delta },
                        onDragEnd = {
                            if (items.size > 1) {
                                val next = when {
                                    drag > 60f -> index - 1
                                    drag < -60f -> index + 1
                                    else -> index
                                }
                                index = next.coerceIn(0, items.lastIndex)
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            bitmap?.let {
                Image(
                    it,
                    contentDescription = item?.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            rotationZ = rotation
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            }
        }
        item?.let { viewerItem ->
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(Spacing.gutter),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f)) {
                    PodiumText(viewerItem.name.ifBlank { "未命名" }, PodiumTheme.type.row, color = PodiumTheme.colors.labelPrimary, maxLines = 1)
                    val details = buildList {
                        add(formatDate(viewerItem.dateModified))
                        add("${viewerItem.width} × ${viewerItem.height}")
                        add(formatSize(viewerItem.sizeBytes))
                        viewerItem.mimeType.takeUnless { mime -> mime.isBlank() }?.let(::add)
                        if (favorite) add("已收藏")
                        if (slideshow) add("幻灯片 ${intervalMs / 1_000} 秒")
                    }
                    PodiumText(
                        details.joinToString(" · "),
                        PodiumTheme.type.rowSecondary,
                        color = PodiumTheme.colors.labelSecondary,
                        maxLines = 1,
                    )
                }
                Box(
                    Modifier
                        .clickable { slideshow = !slideshow }
                        .padding(end = Spacing.m),
                    contentAlignment = Alignment.Center,
                ) {
                    PodiumText(
                        if (slideshow) "暂停幻灯片" else "幻灯片",
                        PodiumTheme.type.caption,
                        color = if (slideshow) PodiumTheme.colors.labelPrimary else PodiumTheme.colors.labelSecondary,
                    )
                }
                Box(
                    Modifier
                        .clickable {
                            intervalMs = intervalChoices[(intervalChoices.indexOf(intervalMs) + 1) % intervalChoices.size]
                        }
                        .padding(end = Spacing.m),
                    contentAlignment = Alignment.Center,
                ) {
                    PodiumText(
                        "${intervalMs / 1_000}秒",
                        PodiumTheme.type.caption,
                        color = PodiumTheme.colors.labelSecondary,
                    )
                }
                Box(
                    Modifier
                        .clickable { favorite = viewerItem.uri.let(favoriteStore::toggle) }
                        .padding(start = Spacing.m),
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(
                        PodiumSymbol.Favorite,
                        color = if (favorite) PodiumTheme.colors.labelPrimary else PodiumTheme.colors.labelSecondary,
                        size = 24.dp,
                        filled = favorite,
                    )
                }
            }
        }
    }
}
