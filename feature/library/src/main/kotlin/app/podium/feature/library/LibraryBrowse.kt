package app.podium.feature.library

import androidx.compose.runtime.derivedStateOf
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.podium.core.designsystem.artwork.ArtworkImage
import app.podium.core.designsystem.component.DetailHeader
import app.podium.core.designsystem.component.FocusList
import app.podium.core.designsystem.component.KeyboardAwayOnLeave
import app.podium.core.designsystem.component.ListInputEffect
import app.podium.core.designsystem.component.LoadingScreen
import app.podium.core.designsystem.component.LocalMiniatureFocusKey
import app.podium.core.designsystem.component.LocalOverlayHost
import app.podium.core.designsystem.component.LocalRowPadding
import app.podium.core.designsystem.component.LocalScreenInsets
import app.podium.core.designsystem.component.MenuAction
import app.podium.core.designsystem.component.MenuPreview
import app.podium.core.designsystem.component.MenuRow
import app.podium.core.designsystem.component.MenuSpec
import app.podium.core.designsystem.component.MessageState
import app.podium.core.designsystem.component.PaperTextField
import app.podium.core.designsystem.component.SectionHeader
import app.podium.core.designsystem.component.TrackRow
import app.podium.core.designsystem.component.formatDuration
import app.podium.core.designsystem.component.illuminated
import app.podium.core.designsystem.symbol.PodiumSymbol
import app.podium.core.designsystem.theme.PodiumTheme
import app.podium.core.designsystem.theme.Spacing
import app.podium.core.designsystem.type.PodiumText
import app.podium.core.interaction.rememberFocusListState
import app.podium.core.model.AlbumId
import app.podium.core.model.ArtistId
import app.podium.core.model.Track
import app.podium.player.api.FavoritesRepository
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Play [tracks] from [index], as a context labelled [label] ("Continuing from …"). */
typealias PlayTracks = (tracks: List<Track>, index: Int, label: String) -> Unit

@Composable
internal fun rememberTracks(repository: LibraryRepository): Pair<List<Track>, Boolean> {
    val state by repository.songs.collectAsStateWithLifecycle()
    return (state as? LibraryState.Ready)?.tracks.orEmpty() to (state is LibraryState.Loading)
}

/** A value from the library, once it has loaded (null while loading). */
internal class Loaded<T>(val value: T)

@Composable
internal fun <T> rememberLoaded(vararg keys: Any?, initial: Loaded<T>? = null, flow: () -> Flow<T>): Loaded<T>? {
    val loaded = remember(*keys) { flow().map { Loaded(it) } }
    return loaded.collectAsStateWithLifecycle(initialValue = initial).value
}

/**
 * Cover Flow's last order, so opening it again (or coming back from an album) shows the covers at
 * once while the library is read and ordered afresh off the main thread.
 */
private object CoverFlowMemo {
    @Volatile
    private var last: Pair<java.lang.ref.WeakReference<LibraryRepository>, List<LibraryAlbum>>? = null

    fun get(repository: LibraryRepository): List<LibraryAlbum>? = last?.takeIf { it.first.get() === repository }?.second

    fun put(repository: LibraryRepository, albums: List<LibraryAlbum>) {
        last = java.lang.ref.WeakReference(repository) to albums
    }
}

@Composable
internal fun EmptyState(symbol: PodiumSymbol, title: String, message: String) {
    val insets = LocalScreenInsets.current
    Box(Modifier.fillMaxSize().padding(top = insets.top, bottom = insets.bottom), contentAlignment = Alignment.Center) {
        MessageState(symbol, title, message)
    }
}

/**
 * Why a library list is empty, with the next step: music access is missing, or there's no music
 * in the folders Podium reads.
 */
internal fun noMusicMessage(accessMissing: Boolean): String =
    if (accessMissing) "请先在主页授予音乐访问权限，本机音乐就会显示在这里。"
    else "本机未找到音乐。请添加歌曲，或在设置中选择其他文件夹。"

@Composable
internal fun noMusic(repository: LibraryRepository): String {
    val actions by repository.pendingActions.collectAsStateWithLifecycle()
    return noMusicMessage(actions.isNotEmpty())
}

/**
 * Long-press menu for a song, shared by every song list: Play next, Add to Up Next, Add to playlist
 * (D-106), then any [more] of the list's own.
 */
@Composable
internal fun songMenu(
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    more: (Track) -> List<MenuAction> = { emptyList() },
): (Track) -> Unit {
    val overlay = LocalOverlayHost.current
    val picker = LocalPlaylistPicker.current
    return { track ->
        overlay.show(
            MenuSpec(
                track.title,
                buildList {
                    add(MenuAction("下一首播放") { onPlayNext(track) })
                    add(MenuAction("加入队列") { onAddToQueue(track) })
                    if (picker != null) add(MenuAction("加入播放列表") { picker.show(overlay, listOf(track.id)) })
                    addAll(more(track))
                },
            ),
        )
    }
}

private sealed interface AlbumListRow {
    data object Filter : AlbumListRow
    data object Sort : AlbumListRow
    data class Header(val letter: String) : AlbumListRow
    data class Entry(val album: LibraryAlbum, val index: Int) : AlbumListRow
}

/** Albums: a filter row and a sort row on top, then the matching albums. */
@Composable
fun AlbumsScreen(repository: LibraryRepository, onOpen: (AlbumId) -> Unit) {
    val loaded = rememberLoaded(repository) { repository.albums() }
    val rawAlbums = loaded?.value.orEmpty()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(NameSort.NAME) }
    val albums = remember(rawAlbums, query, sort) { rawAlbums.filter { matchesAlbum(it, query) }.sortAlbums(sort) }
    val grouped = remember(albums) {
        albums.mapIndexed { index, album -> index to album }
            .groupBy { it.second.title.alphabetSection() }
            .toSortedMap()
    }
    val rows = remember(grouped) {
        buildList<AlbumListRow> {
            add(AlbumListRow.Filter)
            add(AlbumListRow.Sort)
            grouped.forEach { (letter, items) ->
                add(AlbumListRow.Header(letter))
                items.forEach { (index, album) -> add(AlbumListRow.Entry(album, index)) }
            }
        }
    }
    val focus = rememberFocusListState("albums")
    val fieldFocus = remember { FocusRequester() }
    val activate: (Int) -> Unit = { i ->
        when (val row = rows.getOrNull(i)) {
            AlbumListRow.Filter -> fieldFocus.requestFocus()
            AlbumListRow.Sort -> sort = NameSort.entries[(sort.ordinal + 1) % NameSort.entries.size]
            is AlbumListRow.Header -> Unit
            is AlbumListRow.Entry -> onOpen(row.album.id)
            null -> Unit
        }
    }
    ListInputEffect(focus, onActivate = activate)
    KeyboardAwayOnLeave()
    when {
        loaded == null -> LoadingScreen()
        rawAlbums.isEmpty() -> EmptyState(PodiumSymbol.Album, "暂无专辑", noMusic(repository))
        albums.isEmpty() -> EmptyState(PodiumSymbol.Search, "未找到匹配专辑", "换个关键词试试，或返回查看全部专辑。")
        else -> FocusList(
            items = rows,
            state = focus,
            key = { row ->
                when (row) {
                    AlbumListRow.Filter -> "filter"
                    AlbumListRow.Sort -> "sort"
                    is AlbumListRow.Header -> "header:${row.letter}"
                    is AlbumListRow.Entry -> row.album.id.value
                }
            },
            contentPadding = LocalScreenInsets.current.listPadding(),
            onActivate = activate,
            focusable = { it !is AlbumListRow.Header },
            preview = { row ->
                if (row is AlbumListRow.Entry) MenuPreview.Artwork(listOfNotNull(row.album.artworkUri)) else MenuPreview.None
            },
            modifier = Modifier.fillMaxSize(),
        ) { row, _, focused ->
            when (row) {
                AlbumListRow.Filter -> PaperTextField(
                    value = query,
                    onChange = { query = it },
                    focus = fieldFocus,
                    onDone = { focus.focus(1) },
                    placeholder = "搜索专辑",
                    description = "搜索专辑",
                )
                AlbumListRow.Sort -> MenuRow("排序", focused, value = sort.label, showChevron = false, leading = PodiumSymbol.Search)
                is AlbumListRow.Header -> SectionHeader(row.letter)
                is AlbumListRow.Entry -> TrackRow(row.album.title, row.album.artist, focused, row.album.artworkUri, trailing = row.album.year?.toString())
            }
        }
    }
}

private sealed interface AlbumRow {
    data object Header : AlbumRow
    data object Filter : AlbumRow
    data class Song(val track: Track, val index: Int) : AlbumRow
}

/** One album: its cover and details, a filter row, then its songs in disc and track order. */
@Composable
fun AlbumScreen(
    repository: LibraryRepository,
    albumId: AlbumId,
    favorites: FavoritesRepository,
    onPlay: PlayTracks,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
) {
    val favoriteIds by favorites.favorites.collectAsStateWithLifecycle()
    val loaded = rememberLoaded(repository, albumId) { repository.album(albumId) }
    val detail = loaded?.value
    val album = detail?.album
    val rawSongs = detail?.tracks.orEmpty()
    var query by rememberSaveable { mutableStateOf("") }
    val songs = remember(rawSongs, query) { rawSongs.filterTracks(query) }
    val rows = remember(songs) {
        buildList<AlbumRow> {
            add(AlbumRow.Header)
            add(AlbumRow.Filter)
            songs.forEachIndexed { i, t -> add(AlbumRow.Song(t, i)) }
        }
    }
    val focus = rememberFocusListState("album:${albumId.value}")
    val fieldFocus = remember { FocusRequester() }
    val overlay = LocalOverlayHost.current
    val picker = LocalPlaylistPicker.current
    val menu = songMenu(
        onPlayNext,
        onAddToQueue,
    ) { track ->
        buildList {
            if (picker != null && rawSongs.size > 1) add(MenuAction("将专辑加入播放列表") { picker.show(overlay, rawSongs.map { it.id }) })
            add(trackInfoMenu(overlay, track))
        }
    }
    val activate: (Int) -> Unit = { i ->
        when (val row = rows.getOrNull(i)) {
            AlbumRow.Filter -> fieldFocus.requestFocus()
            is AlbumRow.Song -> album?.let { onPlay(songs, row.index, it.title) }
            AlbumRow.Header, null -> Unit
        }
    }
    ListInputEffect(focus, onActivate = activate, onLongPress = { i -> (rows.getOrNull(i) as? AlbumRow.Song)?.let { menu(it.track) } })
    KeyboardAwayOnLeave()
    when {
        loaded == null -> LoadingScreen()
        album == null -> EmptyState(PodiumSymbol.Album, "该专辑已不存在", "其中的歌曲可能已被移除，请返回专辑列表。")
        songs.isEmpty() -> EmptyState(PodiumSymbol.Search, "未找到匹配歌曲", "换个关键词试试，或返回查看全部歌曲。")
        else -> FocusList(
            items = rows,
            state = focus,
            key = { row ->
                when (row) {
                    AlbumRow.Header -> "header"
                    AlbumRow.Filter -> "filter"
                    is AlbumRow.Song -> row.track.id.value
                }
            },
            contentPadding = LocalScreenInsets.current.listPadding(),
            onActivate = activate,
            onLongPress = { i -> (rows[i] as? AlbumRow.Song)?.let { menu(it.track) } },
            focusable = { it !is AlbumRow.Header },
            preview = { MenuPreview.Artwork(listOfNotNull(album.artworkUri)) },
            modifier = Modifier.fillMaxSize(),
        ) { row, _, focused ->
            when (row) {
                AlbumRow.Header -> DetailHeader(album.artworkUri, album.title, album.artist, listOfNotNull(songCount(album.trackCount), album.year?.toString()))
                AlbumRow.Filter -> PaperTextField(
                    value = query,
                    onChange = { query = it },
                    focus = fieldFocus,
                    onDone = { focus.focus(2) },
                    placeholder = "搜索专辑歌曲",
                    description = "搜索专辑歌曲",
                )
                is AlbumRow.Song -> TrackRow(
                    title = row.track.title,
                    subtitle = row.track.artistDisplay,
                    focused = focused,
                    artworkUri = null,
                    trailing = formatDuration(row.track.durationMs),
                    number = row.track.trackNumber ?: (row.index + 1),
                    isFavorite = row.track.id in favoriteIds,
                    onFavorite = { favorites.toggle(row.track.id) },
                )
            }
        }
    }
}

private fun albumCount(n: Int) = if (n == 1) "1 张专辑" else "$n 张专辑"

private sealed interface ArtistListRow {
    data object Filter : ArtistListRow
    data object Sort : ArtistListRow
    data class Header(val letter: String) : ArtistListRow
    data class Entry(val artist: LibraryArtist, val index: Int) : ArtistListRow
}

/** Artists: a filter row and a sort row on top, then the matching artists. */
@Composable
fun ArtistsScreen(repository: LibraryRepository, onOpen: (ArtistId) -> Unit) {
    val loaded = rememberLoaded(repository) { repository.artists() }
    val rawArtists = loaded?.value.orEmpty()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(NameSort.NAME) }
    val artists = remember(rawArtists, query, sort) { rawArtists.filter { matchesArtist(it, query) }.sortArtists(sort) }
    val grouped = remember(artists) {
        artists.mapIndexed { index, artist -> index to artist }
            .groupBy { it.second.name.alphabetSection() }
            .toSortedMap()
    }
    val rows = remember(grouped) {
        buildList<ArtistListRow> {
            add(ArtistListRow.Filter)
            add(ArtistListRow.Sort)
            grouped.forEach { (letter, items) ->
                add(ArtistListRow.Header(letter))
                items.forEach { (index, artist) -> add(ArtistListRow.Entry(artist, index)) }
            }
        }
    }
    val focus = rememberFocusListState("artists")
    val fieldFocus = remember { FocusRequester() }
    val activate: (Int) -> Unit = { i ->
        when (val row = rows.getOrNull(i)) {
            ArtistListRow.Filter -> fieldFocus.requestFocus()
            ArtistListRow.Sort -> sort = NameSort.entries[(sort.ordinal + 1) % NameSort.entries.size]
            is ArtistListRow.Header -> Unit
            is ArtistListRow.Entry -> onOpen(row.artist.id)
            null -> Unit
        }
    }
    ListInputEffect(focus, onActivate = activate)
    KeyboardAwayOnLeave()
    when {
        loaded == null -> LoadingScreen()
        rawArtists.isEmpty() -> EmptyState(PodiumSymbol.Person, "暂无歌手", noMusic(repository))
        artists.isEmpty() -> EmptyState(PodiumSymbol.Search, "未找到匹配歌手", "换个关键词试试，或返回查看全部歌手。")
        else -> FocusList(
            items = rows,
            state = focus,
            key = { row ->
                when (row) {
                    ArtistListRow.Filter -> "filter"
                    ArtistListRow.Sort -> "sort"
                    is ArtistListRow.Header -> "header:${row.letter}"
                    is ArtistListRow.Entry -> row.artist.id.value
                }
            },
            contentPadding = LocalScreenInsets.current.listPadding(),
            onActivate = activate,
            focusable = { it !is ArtistListRow.Header },
            preview = { row ->
                if (row is ArtistListRow.Entry) {
                    row.artist.artworkUri?.let { MenuPreview.Artwork(listOf(it), round = true) } ?: MenuPreview.Artwork(row.artist.covers)
                } else MenuPreview.None
            },
            modifier = Modifier.fillMaxSize(),
        ) { row, _, focused ->
            when (row) {
                ArtistListRow.Filter -> PaperTextField(
                    value = query,
                    onChange = { query = it },
                    focus = fieldFocus,
                    onDone = { focus.focus(1) },
                    placeholder = "搜索歌手",
                    description = "搜索歌手",
                )
                ArtistListRow.Sort -> MenuRow("排序", focused, value = sort.label, showChevron = false, leading = PodiumSymbol.Search)
                is ArtistListRow.Header -> SectionHeader(row.letter)
                is ArtistListRow.Entry -> TrackRow(
                    row.artist.name,
                    albumCount(row.artist.albumCount),
                    focused,
                    row.artist.artworkUri,
                    trailing = row.artist.trackCount.toString(),
                    roundArtwork = true,
                )
            }
        }
    }
}

private sealed interface ArtistRow {
    data object Header : ArtistRow
    data object AllSongs : ArtistRow
    data class AlbumEntry(val album: LibraryAlbum) : ArtistRow
}

/** One artist: all their songs, then their albums. */
@Composable
fun ArtistScreen(repository: LibraryRepository, artistId: ArtistId, onOpenAlbum: (AlbumId) -> Unit, onPlay: PlayTracks) {
    val loaded = rememberLoaded(repository, artistId) { repository.artist(artistId) }
    val detail = loaded?.value
    val artist = detail?.artist
    val rows = remember(detail) { listOf(ArtistRow.Header, ArtistRow.AllSongs) + detail?.albums.orEmpty().map { ArtistRow.AlbumEntry(it) } }
    val focus = rememberFocusListState("artist:${artistId.value}")
    val activate: (Int) -> Unit = { i ->
        when (val row = rows.getOrNull(i)) {
            ArtistRow.AllSongs -> detail?.let { onPlay(it.tracks, 0, it.artist.name) }
            is ArtistRow.AlbumEntry -> onOpenAlbum(row.album.id)
            ArtistRow.Header, null -> Unit
        }
    }
    ListInputEffect(focus, onActivate = activate)
    when {
        loaded == null -> LoadingScreen()
        artist == null -> EmptyState(PodiumSymbol.Person, "该歌手已不存在", "其歌曲可能已被移除，请返回歌手列表。")
        else -> FocusList(
            items = rows,
            state = focus,
            key = {
                when (it) {
                    ArtistRow.Header -> "header"
                    ArtistRow.AllSongs -> "all"
                    is ArtistRow.AlbumEntry -> it.album.id.value
                }
            },
            contentPadding = LocalScreenInsets.current.listPadding(),
            onActivate = activate,
            focusable = { it !is ArtistRow.Header },
            preview = { row ->
                when (row) {
                    is ArtistRow.AlbumEntry -> MenuPreview.Artwork(listOfNotNull(row.album.artworkUri))
                    else -> MenuPreview.Artwork(artist.covers)
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { row, _, focused ->
            when (row) {
                ArtistRow.Header -> DetailHeader(
                    artist.artworkUri,
                    artist.name,
                    albumCount(artist.albumCount),
                    listOf(songCount(artist.trackCount)),
                    round = true,
                )
                ArtistRow.AllSongs -> MenuRow("全部歌曲", focused, leading = PodiumSymbol.PlaylistPlay, showChevron = false)
                is ArtistRow.AlbumEntry -> TrackRow(row.album.title, songCount(row.album.trackCount), focused, row.album.artworkUri, trailing = row.album.year?.toString())
            }
        }
    }
}

private sealed interface FavoriteRow {
    data object Filter : FavoriteRow
    data class Header(val letter: String) : FavoriteRow
    data class Entry(val track: Track, val index: Int) : FavoriteRow
}

/** The songs the listener has marked as favorites, with a filter row on top. */
@Composable
fun FavoritesScreen(
    repository: LibraryRepository,
    favorites: FavoritesRepository,
    onPlay: PlayTracks,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
) {
    val (tracks, loading) = rememberTracks(repository)
    val favoriteIds by favorites.favorites.collectAsStateWithLifecycle()
    val rawSongs = remember(tracks, favoriteIds) { tracks.filter { it.id in favoriteIds } }
    val overlay = LocalOverlayHost.current
    var query by rememberSaveable { mutableStateOf("") }
    val songs = remember(rawSongs, query) { rawSongs.filterTracks(query) }
    val grouped = remember(songs) {
        songs.mapIndexed { index, track -> index to track }
            .groupBy { it.second.title.alphabetSection() }
            .toSortedMap()
    }
    val rows = remember(grouped) {
        buildList<FavoriteRow> {
            add(FavoriteRow.Filter)
            grouped.forEach { (letter, items) ->
                add(FavoriteRow.Header(letter))
                items.forEach { (index, track) -> add(FavoriteRow.Entry(track, index)) }
            }
        }
    }
    val focus = rememberFocusListState("favorites")
    val fieldFocus = remember { FocusRequester() }
    val menu = songMenu(onPlayNext, onAddToQueue) { track -> listOf(trackInfoMenu(overlay, track)) }
    val activate: (Int) -> Unit = { i ->
        when (val row = rows.getOrNull(i)) {
            FavoriteRow.Filter -> fieldFocus.requestFocus()
            is FavoriteRow.Header -> Unit
            is FavoriteRow.Entry -> onPlay(songs, row.index, "收藏")
            null -> Unit
        }
    }
    val showMenu: (Int) -> Unit = { index -> (rows.getOrNull(index) as? FavoriteRow.Entry)?.let { menu(it.track) } }
    ListInputEffect(focus, onActivate = activate, onLongPress = showMenu)
    KeyboardAwayOnLeave()
    when {
        loading -> LoadingScreen()
        rawSongs.isEmpty() -> EmptyState(PodiumSymbol.Favorite, "暂无收藏", "在正在播放页面选择爱心或“更多”即可收藏歌曲。")
        songs.isEmpty() -> EmptyState(PodiumSymbol.Search, "未找到匹配收藏", "换个关键词试试，或返回查看全部收藏。")
        else -> FocusList(
            items = rows,
            state = focus,
            key = { row ->
                when (row) {
                    FavoriteRow.Filter -> "filter"
                    is FavoriteRow.Header -> "header:${row.letter}"
                    is FavoriteRow.Entry -> row.track.id.value
                }
            },
            contentPadding = LocalScreenInsets.current.listPadding(),
            onActivate = activate,
            onLongPress = showMenu,
            focusable = { it !is FavoriteRow.Header },
            preview = { row ->
                if (row is FavoriteRow.Entry) MenuPreview.Artwork(listOfNotNull(row.track.artwork?.uri)) else MenuPreview.None
            },
            modifier = Modifier.fillMaxSize(),
        ) { row, _, focused ->
            when (row) {
                FavoriteRow.Filter -> PaperTextField(
                    value = query,
                    onChange = { query = it },
                    focus = fieldFocus,
                    onDone = { focus.focus(1) },
                    placeholder = "搜索收藏",
                    description = "搜索收藏",
                )
                is FavoriteRow.Header -> SectionHeader(row.letter)
                is FavoriteRow.Entry -> TrackRow(
                    title = row.track.title,
                    subtitle = row.track.artistDisplay,
                    focused = focused,
                    artworkUri = row.track.artwork?.uri,
                    trailing = formatDuration(row.track.durationMs),
                    isFavorite = true,
                    onFavorite = { favorites.toggle(row.track.id) },
                )
            }
        }
    }
}

/**
 * Cover Flow (D-29): album covers as the whole screen. The centre cover faces you; its neighbours
 * stand angled to either side like a record rack, smaller and dimmer with distance. The centre cover
 * casts a faint mirrored reflection on the dark stage. The Wheel moves through it; Center opens the
 * album; drag or tap works too.
 */
@Composable
fun CoverFlowScreen(repository: LibraryRepository, onOpen: (AlbumId) -> Unit) {
    // By artist, then album (D-84), like an iPod's Cover Flow; the Albums list stays by title. Ordered
    // off the main thread, so opening and closing never wait on it; the last order shows meanwhile.
    val loaded = rememberLoaded(repository, initial = CoverFlowMemo.get(repository)?.let(::Loaded)) {
        repository.albums()
            .map { coverFlowOrder(it).also { ordered -> CoverFlowMemo.put(repository, ordered) } }
            .flowOn(Dispatchers.Default)
    }
    val loading = loaded == null
    val albums = loaded?.value.orEmpty()
    val type = PodiumTheme.type
    val motion = PodiumTheme.motion
    val focus = rememberFocusListState("coverflow")
    SideEffect { focus.itemCount = albums.size }
    ListInputEffect(focus, onActivate = { albums.getOrNull(it)?.let { a -> onOpen(a.id) } })
    if (loading) return
    if (albums.isEmpty()) {
        EmptyState(PodiumSymbol.Album, "暂无专辑", noMusic(repository))
        return
    }

    val position = remember { Animatable(focus.focusedIndex.toFloat()) }
    val scope = rememberCoroutineScope()
    // As a miniature (the column before an album), rest on the album that was opened.
    LocalMiniatureFocusKey.current?.let { key ->
        LaunchedEffect(albums, key) {
            val i = albums.indexOfFirst { it.id.value == key }
            if (i >= 0) {
                focus.focus(i)
                position.snapTo(i.toFloat())
            }
        }
    }
    LaunchedEffect(focus.focusedIndex) {
        val target = focus.focusedIndex.toFloat()
        if (motion.reduced) position.snapTo(target) else position.animateTo(target, spring(dampingRatio = 0.92f, stiffness = 380f))
    }
    val current = albums.getOrNull(focus.focusedIndex)
    var flipped by rememberSaveable { mutableStateOf(false) }
    val flip = remember { Animatable(0f) }
    LaunchedEffect(focus.focusedIndex) { flipped = false }
    LaunchedEffect(flipped) {
        flip.animateTo(if (flipped) 1f else 0f, spring(dampingRatio = 0.85f, stiffness = 520f))
    }
    val detail by repository.album(current?.id ?: AlbumId("")).collectAsStateWithLifecycle(initialValue = null)

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val cover = minOf(maxWidth * 0.60f, maxHeight * 0.60f)
        val stageY = (maxHeight - cover) * 0.30f
        val spacingPx = cover.value * 0.72f
        // Which covers exist changes only when the middle one does; where each one is, how far it's
        // turned and how dim, are read while drawing — the stage never recomposes per frame (D-65).
        val middle by remember { derivedStateOf { position.value.roundToInt() } }
        val pxPerDp = LocalDensity.current.density
        Box(
            Modifier
                .fillMaxWidth()
                .height(cover)
                .offset(y = stageY)
                .draggable(
                    state = rememberDraggableState { dx ->
                        val next = (position.value - dx / (spacingPx * pxPerDp)).coerceIn(0f, albums.lastIndex.toFloat())
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { position.snapTo(next) }
                    },
                    orientation = Orientation.Horizontal,
                    onDragStopped = { pixelsPerSecond ->
                        // A flick carries on to the cover it was heading for, keeping its speed; a
                        // finger that stopped before lifting settles on the nearest.
                        val speed = -pixelsPerSecond / (spacingPx * pxPerDp)
                        val target = (position.value + speed * FLING_SECONDS).roundToInt().coerceIn(0, albums.lastIndex)
                        scope.launch { position.animateTo(target.toFloat(), spring(dampingRatio = 0.92f, stiffness = 380f), initialVelocity = speed) }
                        focus.focus(target)
                    },
                ),
        ) {
            val window = (middle - 4)..(middle + 4)
            for (i in window) {
                val album = albums.getOrNull(i) ?: continue
                val distance = i - position.value
                Box(
                    Modifier
                        .zIndex(-abs(i - middle).toFloat())
                        .align(Alignment.Center)
                        .size(cover)
                        .shadow(
                            elevation = if (abs(distance) < 0.5f) 16.dp else 4.dp,
                            shape = RoundedCornerShape(8.dp),
                            clip = false,
                        )
                        .graphicsLayer {
                            val d = distance
                            val near = d.coerceIn(-1f, 1f)
                            // Within one step the cover travels to its slot; beyond, neighbours stack closer.
                            val x = if (abs(d) <= 1f) d * spacingPx else sign(d) * (spacingPx + (abs(d) - 1f) * cover.value * 0.24f)
                            val depthLag = if (d != 0f) sign(d) * abs(d).coerceAtMost(4f) * cover.value * 0.02f else 0f
                            translationX = (x - depthLag) * density
                            translationY = if (abs(d) < 0.5f) -cover.value * 0.05f else 0f
                            rotationY = -near * 62f + 180f * flip.value
                            cameraDistance = 10f * density
                            val s = 1f - 0.18f * abs(near)
                            scaleX = s
                            scaleY = s
                            alpha = (1f - (abs(d) - 3f).coerceAtLeast(0f)).coerceIn(0f, 1f)
                        }
                        .pointerInput(i, flipped) {
                            detectTapGestures {
                                if (i == focus.focusedIndex) {
                                    if (flipped) onOpen(album.id) else flipped = true
                                } else focus.focus(i)
                            }
                        }
                        .semantics { contentDescription = "${album.title} by ${album.artist}" },
                ) {
                    val central = abs(distance) < 0.5f
                    if (central) {
                        Box(
                            Modifier
                                .matchParentSize()
                                .offset(x = 6.dp, y = 3.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF17191E)),
                        )
                        CoverBackFace(
                            album = album,
                            tracks = detail?.tracks.orEmpty(),
                            flip = flip.value,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (central) 1f - flip.value else 1f }) {
                        ArtworkImage(album.artworkUri, cover, fallbackText = album.title, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
        if (current != null && !flipped) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = stageY + cover)
                    .height(cover / 3)
                    .clip(RoundedCornerShape(8.dp))
                    .graphicsLayer {
                        scaleY = -1f
                        alpha = 0.28f
                    },
            ) {
                ArtworkImage(
                    current.artworkUri,
                    cover,
                    fallbackText = current.title,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    Modifier.matchParentSize().background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))),
                    ),
                )
            }
        }
        AnimatedContent(
            targetState = current,
            transitionSpec = { fadeIn(tween(if (motion.reduced) 0 else 200)) togetherWith fadeOut(tween(if (motion.reduced) 0 else 120)) },
            modifier = Modifier.align(Alignment.TopCenter).offset(y = stageY + cover + cover / 3 + Spacing.m).padding(horizontal = Spacing.xl),
            label = "coverFlowTitle",
        ) { album ->
            if (album != null) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    PodiumText(album.title, illuminated(type.rowFocused, true), Color.White, textAlign = TextAlign.Center)
                    PodiumText("${focus.focusedIndex + 1}/${albums.size}", type.rowSecondary, Color.White.copy(alpha = 0.65f), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun CoverBackFace(album: LibraryAlbum, tracks: List<Track>, flip: Float, modifier: Modifier) {
    val type = PodiumTheme.type
    Column(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF111318))
            .graphicsLayer {
                rotationY = 180f
                scaleX = -1f
                alpha = flip
            }
            .padding(Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        PodiumText(
            album.title,
            type.rowFocused,
            Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        tracks.take(6).forEachIndexed { index, track ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PodiumText(
                    "${track.trackNumber ?: index + 1}. ${track.title}",
                    type.rowSecondary,
                    Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.weight(1f),
                )
                PodiumText(formatDuration(track.durationMs).orEmpty(), type.rowSecondary, Color.White.copy(alpha = 0.65f))
            }
        }
        if (tracks.size > 6) {
            PodiumText(
                "+${tracks.size - 6} 首",
                type.rowSecondary,
                Color.White.copy(alpha = 0.65f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** How far ahead a Cover Flow flick looks along its speed. */
private const val FLING_SECONDS = 0.15f
