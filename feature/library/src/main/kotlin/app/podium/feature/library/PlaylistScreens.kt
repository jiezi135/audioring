package app.podium.feature.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.podium.core.designsystem.component.DetailHeader
import app.podium.core.designsystem.component.FocusList
import app.podium.core.designsystem.component.KeyboardAwayOnLeave
import app.podium.core.designsystem.component.ListInputEffect
import app.podium.core.designsystem.component.LoadingScreen
import app.podium.core.designsystem.component.LocalMiniature
import app.podium.core.designsystem.component.LocalOverlayHost
import app.podium.core.designsystem.component.LocalScreenInsets
import app.podium.core.designsystem.component.MenuAction
import app.podium.core.designsystem.component.MenuPreview
import app.podium.core.designsystem.component.MenuRow
import app.podium.core.designsystem.component.MenuSpec
import app.podium.core.designsystem.component.PaperTextField
import app.podium.core.designsystem.component.SectionHeader
import app.podium.core.designsystem.component.TrackRow
import app.podium.core.designsystem.component.formatDuration
import app.podium.core.designsystem.symbol.PodiumSymbol
import app.podium.core.interaction.InputTargetEffect
import app.podium.core.interaction.PodiumInput
import app.podium.core.interaction.WheelButton
import app.podium.core.interaction.WheelContext
import app.podium.core.interaction.rememberFocusListState
import app.podium.core.interaction.rememberPodiumHaptics
import app.podium.core.model.Track
import app.podium.player.api.FavoritesRepository
import kotlinx.coroutines.launch

private sealed interface PlaylistsRow {
    val key: String

    data object New : PlaylistsRow { override val key = PlaylistKeys.NEW }
    data object Filter : PlaylistsRow { override val key = "filter" }

    /** Where the playlists will be, while there are none (not focusable). */
    data object Hint : PlaylistsRow { override val key = "hint" }

    data class One(val playlist: LibraryPlaylist) : PlaylistsRow { override val key = playlist.id }
}

/** Music ▸ Playlists (D-106): New playlist, a filter row, then the matching playlists, latest changed first. */
@Composable
fun PlaylistsScreen(repository: PlaylistRepository, onOpen: (LibraryPlaylist) -> Unit, onNew: () -> Unit) {
    val playlists by repository.playlists.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(playlists, query) { playlists.orEmpty().filter { matchesPlaylist(it, query) } }
    val rows = remember(filtered, playlists) {
        buildList {
            add(PlaylistsRow.New)
            add(PlaylistsRow.Filter)
            filtered.forEach { add(PlaylistsRow.One(it)) }
            if (playlists != null && filtered.isEmpty()) add(PlaylistsRow.Hint)
        }
    }
    val focus = rememberFocusListState("playlists")
    val fieldFocus = remember { FocusRequester() }
    val activate: (Int) -> Unit = { i ->
        when (val row = rows.getOrNull(i)) {
            PlaylistsRow.New -> {
                PendingPlaylistSongs.songs = emptyList()
                onNew()
            }
            PlaylistsRow.Filter -> fieldFocus.requestFocus()
            is PlaylistsRow.One -> onOpen(row.playlist)
            PlaylistsRow.Hint, null -> Unit
        }
    }
    ListInputEffect(focus, onActivate = activate)
    KeyboardAwayOnLeave()
    if (playlists == null) {
        LoadingScreen()
        return
    }
    FocusList(
        items = rows,
        state = focus,
        key = { it.key },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        focusable = { it !is PlaylistsRow.Hint },
        preview = { row -> (row as? PlaylistsRow.One)?.playlist?.covers?.takeIf { it.isNotEmpty() }?.let { MenuPreview.Artwork(it) } ?: MenuPreview.None },
        modifier = Modifier.fillMaxSize(),
    ) { row, _, focused ->
        when (row) {
            PlaylistsRow.New -> MenuRow("新建播放列表", focused, leading = PodiumSymbol.Queue)
            PlaylistsRow.Filter -> PaperTextField(
                value = query,
                onChange = { query = it },
                focus = fieldFocus,
                onDone = { focus.focus(rows.indexOfFirst { it is PlaylistsRow.One }) },
                placeholder = "搜索播放列表",
                description = "搜索播放列表",
            )
            is PlaylistsRow.One -> TrackRow(
                row.playlist.name,
                if (row.playlist.trackCount == 0) "暂无歌曲" else songCount(row.playlist.trackCount),
                focused,
                row.playlist.covers.firstOrNull(),
            )
            PlaylistsRow.Hint -> SectionHeader("可在此创建；也可长按任意歌曲，选择“加入播放列表”。")
        }
    }
}

private sealed interface PlaylistRow {
    val key: String

    data object Header : PlaylistRow { override val key = "header" }
    data object Play : PlaylistRow { override val key = "play" }
    data object Shuffle : PlaylistRow { override val key = "shuffle" }
    data object Filter : PlaylistRow { override val key = "filter" }
    data object AddSongs : PlaylistRow { override val key = PlaylistKeys.ADD_SONGS }
    data object Rename : PlaylistRow { override val key = PlaylistKeys.RENAME }
    data object Delete : PlaylistRow { override val key = "delete" }

    data class Song(val entry: LibraryPlaylistEntry, val index: Int) : PlaylistRow { override val key = "entry:${entry.entryId}" }
}

/** The rows the playlist screens' next columns go back to (a miniature rests on them). */
object PlaylistKeys {
    const val NEW = "new"
    const val ADD_SONGS = "add-songs"
    const val RENAME = "rename"
}

/**
 * One playlist (D-106): Play, Shuffle, Add songs, Rename and Delete, then its songs. Center plays from
 * a song; holding Center offers Move (the Wheel carries the song, Center sets it down, Menu puts it
 * back), Remove from playlist, Play next, Add to Up Next and Add to playlist.
 */
@Composable
fun PlaylistScreen(
    repository: PlaylistRepository,
    playlistId: String,
    name: String,
    favorites: FavoritesRepository,
    onPlay: PlayTracks,
    onShuffle: (tracks: List<Track>, label: String) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddSongs: () -> Unit,
    onRename: (currentName: String) -> Unit,
    onDeleted: () -> Unit,
) {
    val favoriteIds by favorites.favorites.collectAsStateWithLifecycle()
    val loaded = rememberLoaded(repository, playlistId) { repository.playlist(playlistId) }
    val detail = loaded?.value
    val title = detail?.playlist?.name ?: name
    val stored = detail?.entries.orEmpty()
    // What the list shows: the stored order, or a move just made until the stored order catches up.
    var placed by remember(stored) { mutableStateOf(stored) }
    val latest by rememberUpdatedState(placed)
    val overlay = LocalOverlayHost.current
    val picker = LocalPlaylistPicker.current
    val haptics = rememberPodiumHaptics()
    var query by rememberSaveable { mutableStateOf("") }

    // Wheel move mode, as in Up Next: the song lifts, turning carries it, Center sets it down.
    var moving by remember { mutableStateOf<Long?>(null) }
    var moveTo by remember { mutableIntStateOf(0) }
    val entries = moving?.let { placed.moved(it, moveTo) } ?: placed
    val tracks = entries.map { it.track }
    val visibleEntries = remember(entries, query) { entries.filter { matchesTrack(it.track, query) } }
    val visibleTracks = visibleEntries.map { it.track }
    val covers = remember(stored) { stored.mapNotNull { it.track.artwork?.uri }.distinct().take(COVERS) }
    val fieldFocus = remember { FocusRequester() }

    val rows = buildList {
        add(PlaylistRow.Header)
        if (entries.isNotEmpty()) {
            add(PlaylistRow.Play)
            add(PlaylistRow.Shuffle)
        }
        add(PlaylistRow.Filter)
        add(PlaylistRow.AddSongs)
        add(PlaylistRow.Rename)
        add(PlaylistRow.Delete)
        visibleEntries.forEachIndexed { i, e -> add(PlaylistRow.Song(e, i)) }
    }
    val place: (Long, Int) -> Unit = { entryId, to ->
        val from = latest.indexOfFirst { it.entryId == entryId }
        val target = to.coerceIn(0, latest.lastIndex)
        if (from >= 0 && target != from) {
            placed = latest.moved(entryId, target)
            repository.move(playlistId, entryId, target)
        }
    }

    val focus = rememberFocusListState("playlist:$playlistId")
    val activate: (Int) -> Unit = { i ->
        when (val row = rows.getOrNull(i)) {
            PlaylistRow.Play -> onPlay(tracks, 0, title)
            PlaylistRow.Shuffle -> onShuffle(tracks, title)
            PlaylistRow.Filter -> fieldFocus.requestFocus()
            PlaylistRow.AddSongs -> onAddSongs()
            PlaylistRow.Rename -> onRename(title)
            PlaylistRow.Delete -> overlay.show(
                MenuSpec(
                    "Delete “$title”?",
                    listOf(
                        MenuAction("删除播放列表") {
                            repository.delete(playlistId)
                            onDeleted()
                        },
                        MenuAction("保留") {},
                    ),
                ),
            )
            is PlaylistRow.Song -> onPlay(visibleTracks, row.index, title)
            PlaylistRow.Header, null -> Unit
        }
    }
    val longPress: (Int) -> Unit = { i ->
        (rows.getOrNull(i) as? PlaylistRow.Song)?.let { row ->
            val track = row.entry.track
            overlay.show(
                MenuSpec(
                    track.title,
                    buildList {
                        add(
                            MenuAction("移动", enabled = entries.size > 1) {
                                // Picked up (D-105).
                                haptics.dragStart()
                                moving = row.entry.entryId
                                moveTo = row.index
                            },
                        )
                        add(
                            MenuAction("移出播放列表") {
                                placed = latest.filterNot { it.entryId == row.entry.entryId }
                                repository.remove(playlistId, row.entry.entryId)
                            },
                        )
                        add(MenuAction("下一首播放") { onPlayNext(track) })
                        add(MenuAction("加入队列") { onAddToQueue(track) })
                        if (picker != null) add(MenuAction("加入播放列表") { picker.show(overlay, listOf(track.id)) })
                        add(trackInfoMenu(overlay, track))
                    },
                ),
            )
        }
    }
    ListInputEffect(focus, onActivate = activate, onLongPress = longPress)
    KeyboardAwayOnLeave()

    moving?.let { entryId ->
        // Registered after the list, so it's on top while a song is being moved.
        InputTargetEffect(WheelContext.QUEUE) { input ->
            when (input) {
                is PodiumInput.Rotate -> {
                    val next = (moveTo + input.detents).coerceIn(0, latest.lastIndex)
                    // Past each song a slot's tick; at the ends, the stop.
                    if (next == moveTo) haptics.boundary() else haptics.dragStep()
                    moveTo = next
                    true
                }
                is PodiumInput.Press -> when (input.button) {
                    WheelButton.CENTER -> {
                        place(entryId, moveTo)
                        haptics.drop()
                        moving = null
                        true
                    }
                    WheelButton.MENU -> {
                        // Put back where it was.
                        haptics.reject()
                        moving = null
                        true
                    }
                    else -> false
                }
                else -> true
            }
        }
        // Keep the lifted song under the lens as it travels.
        val row = rows.indexOfFirst { it is PlaylistRow.Song && it.entry.entryId == entryId }
        LaunchedEffect(row) { if (row >= 0) focus.focus(row) }
    }

    if (loaded == null) {
        LoadingScreen()
        return
    }
    if (detail == null) {
        EmptyState(PodiumSymbol.Queue, "该播放列表已不存在", "它可能已被删除，请返回播放列表。")
        return
    }
    FocusList(
        items = rows,
        state = focus,
        key = { it.key },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        onLongPress = longPress,
        focusable = { it !is PlaylistRow.Header },
        preview = { row ->
            when (row) {
                is PlaylistRow.Song -> MenuPreview.Artwork(listOfNotNull(row.entry.track.artwork?.uri))
                else -> if (covers.isEmpty()) MenuPreview.None else MenuPreview.Artwork(covers)
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { row, _, focused ->
        when (row) {
            PlaylistRow.Header -> DetailHeader(
                covers.firstOrNull(),
                title,
                if (entries.isEmpty()) "暂无歌曲" else songCount(entries.size),
                listOfNotNull(playlistLength(tracks)),
            )
            PlaylistRow.Play -> MenuRow("播放", focused, leading = PodiumSymbol.Play, showChevron = false)
            PlaylistRow.Shuffle -> MenuRow("随机播放", focused, leading = PodiumSymbol.Shuffle, showChevron = false)
            PlaylistRow.Filter -> PaperTextField(
                value = query,
                onChange = { query = it },
                focus = fieldFocus,
                onDone = { focus.focus(rows.indexOfFirst { it is PlaylistRow.AddSongs }) },
                placeholder = "搜索播放列表歌曲",
                description = "搜索播放列表歌曲",
            )
            PlaylistRow.AddSongs -> MenuRow("添加歌曲", focused, leading = PodiumSymbol.Queue)
            PlaylistRow.Rename -> MenuRow("重命名", focused, leading = PodiumSymbol.TextFields)
            PlaylistRow.Delete -> MenuRow("删除播放列表", focused, leading = PodiumSymbol.Error, showChevron = false)
            is PlaylistRow.Song -> TrackRow(
                title = row.entry.track.title,
                subtitle = row.entry.track.artistDisplay,
                focused = focused,
                artworkUri = row.entry.track.artwork?.uri,
                trailing = formatDuration(row.entry.track.durationMs),
                note = if (row.entry.entryId == moving) "转动以移动，按下以放置" else null,
                isFavorite = row.entry.track.id in favoriteIds,
                onFavorite = { favorites.toggle(row.entry.track.id) },
            )
        }
    }
}

/** The entries with [entryId] moved so it ends up at [to]. */
internal fun List<LibraryPlaylistEntry>.moved(entryId: Long, to: Int): List<LibraryPlaylistEntry> {
    val from = indexOfFirst { it.entryId == entryId }
    if (from < 0 || to !in indices || to == from) return this
    val list = toMutableList()
    list.add(to, list.removeAt(from))
    return list
}

private sealed interface AddSongRow {
    data object Filter : AddSongRow
    data class Entry(val track: Track, val index: Int) : AddSongRow
}

/**
 * A playlist ▸ Add songs (D-106): a filter row, then every song. Center adds the focused song, and on a song
 * that's in the playlist takes its latest addition back out.
 */
@Composable
fun AddSongsScreen(library: LibraryRepository, repository: PlaylistRepository, playlistId: String) {
    val (rawTracks, loading) = rememberTracks(library)
    val detail = rememberLoaded(repository, playlistId) { repository.playlist(playlistId) }?.value
    // Each song in the playlist, with its entries (the latest last).
    val inPlaylist = remember(detail) { detail?.entries.orEmpty().groupBy({ it.track.id }, { it.entryId }) }
    var query by rememberSaveable { mutableStateOf("") }
    val tracks = remember(rawTracks, query) { rawTracks.filterTracks(query) }
    val rows = remember(tracks) {
        buildList<AddSongRow> {
            add(AddSongRow.Filter)
            tracks.forEachIndexed { i, track -> add(AddSongRow.Entry(track, i)) }
        }
    }
    val haptics = rememberPodiumHaptics()
    val focus = rememberFocusListState("add-songs:$playlistId")
    val fieldFocus = remember { FocusRequester() }
    val toggle: (Int) -> Unit = { i ->
        (rows.getOrNull(i) as? AddSongRow.Entry)?.let { row ->
            val entries = inPlaylist[row.track.id]
            if (entries.isNullOrEmpty()) {
                repository.add(playlistId, listOf(row.track.id))
                haptics.toggle(on = true)
            } else {
                repository.remove(playlistId, entries.max())
                haptics.toggle(on = false)
            }
        }
    }
    ListInputEffect(focus, onActivate = toggle)
    KeyboardAwayOnLeave()
    when {
        loading -> LoadingScreen("正在读取音乐")
        rawTracks.isEmpty() -> EmptyState(PodiumSymbol.Note, "暂无歌曲", noMusic(library))
        tracks.isEmpty() -> EmptyState(PodiumSymbol.Search, "未找到匹配歌曲", "换个关键词试试，或返回查看全部歌曲。")
        else -> FocusList(
            items = rows,
            state = focus,
            key = { row -> if (row is AddSongRow.Entry) row.track.id.value else "filter" },
            contentPadding = LocalScreenInsets.current.listPadding(),
            onActivate = { i ->
                when (val row = rows.getOrNull(i)) {
                    AddSongRow.Filter -> fieldFocus.requestFocus()
                    is AddSongRow.Entry -> toggle(i)
                    null -> Unit
                }
            },
            preview = { row ->
                if (row is AddSongRow.Entry) MenuPreview.Artwork(listOfNotNull(row.track.artwork?.uri)) else MenuPreview.None
            },
            modifier = Modifier.fillMaxSize(),
        ) { row, _, focused ->
            when (row) {
                AddSongRow.Filter -> PaperTextField(
                    value = query,
                    onChange = { query = it },
                    focus = fieldFocus,
                    onDone = { focus.focus(rows.indexOfFirst { it is AddSongRow.Entry }) },
                    placeholder = "搜索歌曲",
                    description = "搜索歌曲",
                )
                is AddSongRow.Entry -> TrackRow(
                    title = row.track.title,
                    subtitle = row.track.artistDisplay,
                    focused = focused,
                    artworkUri = row.track.artwork?.uri,
                    trailing = formatDuration(row.track.durationMs),
                    note = if (row.track.id in inPlaylist) "已添加" else null,
                )
            }
        }
    }
}

/**
 * Naming a new playlist, with any songs waiting for it, or renaming one (D-106). Center on the last
 * row saves, as does the keyboard's Done.
 */
@Composable
fun NamePlaylistScreen(
    repository: PlaylistRepository,
    playlistId: String?,
    currentName: String,
    onRenamed: () -> Unit,
    /** A new playlist [id] named [name]; [withSongs] when songs were waiting for it. */
    onCreated: (id: String, name: String, withSongs: Boolean) -> Unit,
) {
    var name by rememberSaveable(playlistId) { mutableStateOf(currentName) }
    var saving by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val haptics = rememberPodiumHaptics()
    val save: () -> Unit = {
        val chosen = name.trim()
        when {
            chosen.isEmpty() -> haptics.reject()
            saving -> Unit
            playlistId != null -> {
                repository.rename(playlistId, chosen)
                haptics.confirm()
                onRenamed()
            }
            else -> {
                saving = true
                scope.launch {
                    val songs = PendingPlaylistSongs.songs
                    PendingPlaylistSongs.songs = emptyList()
                    val id = repository.create(chosen, songs)
                    haptics.confirm()
                    onCreated(id, chosen, songs.isNotEmpty())
                }
            }
        }
    }
    val rows = listOf("field", "done")
    val focus = rememberFocusListState("name-playlist")
    if (!LocalMiniature.current) {
        LaunchedEffect(Unit) {
            fieldFocus.requestFocus()
            focus.focus(1)
        }
        KeyboardAwayOnLeave()
    }
    val activate: (Int) -> Unit = { i -> if (i == 0) fieldFocus.requestFocus() else save() }
    ListInputEffect(focus, onActivate = activate)
    FocusList(
        items = rows,
        state = focus,
        key = { it },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        focusable = { it == "done" },
        modifier = Modifier.fillMaxSize(),
    ) { row, _, focused ->
        if (row == "field") {
            PaperTextField(name, { name = it }, fieldFocus, save, placeholder = "播放列表名称", description = "播放列表名称")
        } else {
            MenuRow(if (playlistId == null) "创建播放列表" else "保存名称", focused, enabled = name.isNotBlank(), showChevron = false)
        }
    }
}

private const val COVERS = 8
