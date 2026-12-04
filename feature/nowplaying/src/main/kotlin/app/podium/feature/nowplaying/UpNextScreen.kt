package app.podium.feature.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.podium.core.designsystem.component.FocusList
import app.podium.core.designsystem.component.ListInputEffect
import app.podium.core.designsystem.component.LocalOverlayHost
import app.podium.core.designsystem.component.LocalScreenInsets
import app.podium.core.designsystem.component.MenuAction
import app.podium.core.designsystem.component.MenuPreview
import app.podium.core.designsystem.component.MenuRow
import app.podium.core.designsystem.component.MenuSpec
import app.podium.core.designsystem.component.SectionHeader
import app.podium.core.designsystem.component.TrackRow
import app.podium.core.designsystem.component.formatDuration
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
import app.podium.core.model.QueueUid
import app.podium.player.api.PlaybackController
import app.podium.player.api.PlaybackOwner
import app.podium.player.api.QueueEntry
import app.podium.player.api.QueueOrigin
import app.podium.player.api.QueueView
import app.podium.player.api.RepeatMode
import kotlin.math.roundToInt

private sealed interface UpNextRow {
    val key: String

    data object Shuffle : UpNextRow { override val key = "shuffle" }
    data object Repeat : UpNextRow { override val key = "repeat" }
    data object Empty : UpNextRow { override val key = "empty" }

    /** An action row (remote playback): back to the local queue, or open the app that plays. */
    data class Action(val label: String, override val key: String, val run: () -> Unit) : UpNextRow

    /** A plain line of explanation (not focusable). */
    data class Note(val text: String, override val key: String) : UpNextRow

    /** Section headers are their own rows, never focusable, so the lens only ever covers songs. */
    data class Header(val text: String, override val key: String) : UpNextRow

    data class Entry(val entry: QueueEntry) : UpNextRow {
        override val key = entry.uid.value
    }
}

private fun headerFor(origin: QueueOrigin, context: String?): String = when (origin) {
    QueueOrigin.PLAY_NEXT -> "即将播放"
    QueueOrigin.USER_QUEUED -> "我的队列"
    QueueOrigin.CONTEXT -> context?.let { "继续播放：$it" } ?: "继续播放"
    QueueOrigin.RADIO -> context?.let { "来自：$it" } ?: "电台"
    QueueOrigin.AUTOPLAY -> "自动播放"
}

/**
 * Up Next (queue-and-autoplay.md §1): Shuffle and Repeat as iPod-style setting rows, the song
 * that's playing, then the queue as runs in true play order. Center on a song skips to it; its
 * menu can play it next, move it with the Wheel, or remove it. Everything goes through the real
 * queue — nothing here is local state pretending to be the queue.
 */
@Composable
fun UpNextScreen(
    controller: PlaybackController,
    onSaveQueue: ((List<QueueEntry>) -> Unit)? = null,
) {
    val queue by controller.queue.collectAsStateWithLifecycle()
    val snapshot by controller.snapshot.collectAsStateWithLifecycle()
    val overlay = LocalOverlayHost.current
    val haptics = rememberPodiumHaptics()

    // Wheel move mode: the song lifts, turning places it among the upcoming songs, Center drops it.
    var moving by remember { mutableStateOf<QueueUid?>(null) }
    var moveTo by remember { mutableIntStateOf(-1) }
    // Touch drag: the list stays still and an insertion line shows where the song will land.
    var dragging by remember { mutableStateOf<QueueUid?>(null) }
    var dragFrom by remember { mutableIntStateOf(-1) }
    var dragSteps by remember { mutableIntStateOf(0) }
    val latestQueue by rememberUpdatedState(queue)
    val dragTarget = (dragFrom + dragSteps).coerceIn(queue.currentIndex + 1, queue.entries.lastIndex.coerceAtLeast(queue.currentIndex + 1))
    val shown = moving?.let { uid -> queue.previewMove(uid, moveTo) } ?: queue

    // Another app plays (YOUTUBE_MUSIC_ARCHITECTURE §8.4): its queue is its own. Podium mirrors what
    // it reports, read-only, and says so when it reports nothing; it never invents a queue.
    val remoteOwner = snapshot.owner as? PlaybackOwner.Remote
    val readOnly = queue.readOnly || remoteOwner != null

    /** Confirm a destructive queue change through the menu; the second choice cancels without touching the queue. */
    fun confirm(title: String, detail: String, onConfirm: () -> Unit) {
        overlay.show(
            MenuSpec(
                title,
                listOf(
                    MenuAction("确认", onSelect = onConfirm),
                    MenuAction("取消", onSelect = { overlay.dismiss() }),
                ),
            ),
        )
    }

    /** Offer an undo for removed entries; restoring appends them back to the queue end (original slot isn't preserved). */
    fun offerUndo(removed: List<QueueEntry>) {
        if (removed.isEmpty()) return
        overlay.show(
            MenuSpec(
                "已移除 ${removed.size} 首",
                listOf(
                    MenuAction("撤销恢复") { controller.addToQueue(removed.map { it.trackId }) },
                    MenuAction("关闭", onSelect = { overlay.dismiss() }),
                ),
            ),
        )
    }

    val rows = buildList {
        if (remoteOwner != null) {
            if (snapshot.canResumeLocal) add(UpNextRow.Action("返回本地音乐", "back-local") { controller.resumeLocal() })
            add(UpNextRow.Action("Open ${remoteOwner.displayName}", "open-remote") { controller.openRemoteApp() })
            if (queue.hidden) {
                add(UpNextRow.Note("${remoteOwner.displayName} keeps what's next to itself.", "remote-hidden"))
                return@buildList
            }
        } else {
            add(UpNextRow.Shuffle)
            add(UpNextRow.Repeat)
            add(UpNextRow.Note("共 ${shown.entries.size} 首", "count"))
            if (queue.currentIndex > 0) {
                add(UpNextRow.Action("回到当前", "back-current") {
                    queue.entries.getOrNull(queue.currentIndex)?.let { controller.skipTo(it.uid) }
                })
                add(UpNextRow.Action("移除已播放", "clear-played") {
                    val removed = queue.entries.slice(0 until queue.currentIndex)
                    confirm("移除已播放歌曲？", "将从队列中移除 ${removed.size} 首已播放歌曲。") {
                        controller.remove(removed.map { it.uid }.toSet())
                        offerUndo(removed)
                    }
                })
            }
            if (queue.upNext.isNotEmpty()) {
                add(UpNextRow.Action("清空即将播放", "clear-upnext") {
                    val removed = queue.upNext
                    confirm("清空即将播放？", "将移除 ${removed.size} 首待播放歌曲。") {
                        controller.clearUpcoming()
                        offerUndo(removed)
                    }
                })
            }
            if (onSaveQueue != null && queue.entries.isNotEmpty()) {
                add(UpNextRow.Action("保存队列到播放列表", "save-queue") { onSaveQueue(queue.entries) })
            }
        }
        shown.entries.getOrNull(shown.currentIndex)?.let {
            add(UpNextRow.Header("正在播放", "h-now"))
            add(UpNextRow.Entry(it))
        }
        val sections = shown.sections
        if (sections.isEmpty()) add(UpNextRow.Empty)
        sections.forEachIndexed { s, (origin, entries) ->
            add(UpNextRow.Header(headerFor(origin, shown.contextLabel), "h-$s-${entries.first().uid.value}"))
            entries.forEach { add(UpNextRow.Entry(it)) }
        }
    }

    val focus = rememberFocusListState("upnext")
    val activate: (Int) -> Unit = { index ->
        when (val row = rows[index]) {
            UpNextRow.Shuffle -> controller.setShuffle(!snapshot.shuffleEnabled)
            UpNextRow.Repeat -> controller.setRepeat(
                when (snapshot.repeatMode) {
                    RepeatMode.OFF -> RepeatMode.ALL
                    RepeatMode.ALL -> RepeatMode.ONE
                    RepeatMode.ONE -> RepeatMode.OFF
                },
            )
            is UpNextRow.Entry -> if (!row.entry.isCurrent) controller.skipTo(row.entry.uid)
            is UpNextRow.Action -> row.run()
            else -> Unit
        }
    }
    val menu: (Int) -> Unit = { index ->
        (rows[index] as? UpNextRow.Entry)?.entry?.takeIf { !it.isCurrent && !readOnly }?.let { entry ->
            overlay.show(
                MenuSpec(
                    entry.title,
                    listOf(
                        MenuAction("下一首播放") { controller.move(entry.uid, queue.currentIndex + 1) },
                        MenuAction("移动", enabled = queue.upNext.size > 1) {
                            // Picked up (D-105).
                            haptics.dragStart()
                            moving = entry.uid
                            moveTo = queue.entries.indexOfFirst { it.uid == entry.uid }
                        },
                        MenuAction("移出队列") {
                            confirm("移出队列？", "将「${entry.title}」从队列中移除。") {
                                controller.remove(setOf(entry.uid))
                                offerUndo(listOf(entry))
                            }
                        },
                    ),
                ),
            )
        }
    }
    ListInputEffect(focus, onActivate = activate, onLongPress = menu)

    moving?.let { uid ->
        // Registered after the list, so it's on top while a song is being moved.
        InputTargetEffect(WheelContext.QUEUE) { input ->
            when (input) {
                is PodiumInput.Rotate -> {
                    val next = (moveTo + input.detents).coerceIn(queue.currentIndex + 1, queue.entries.lastIndex)
                    // Past each song a slot's tick; at the ends, the stop.
                    if (next == moveTo) haptics.boundary() else haptics.dragStep()
                    moveTo = next
                    true
                }
                is PodiumInput.Press -> when (input.button) {
                    WheelButton.CENTER -> {
                        controller.move(uid, moveTo)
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
        val row = rows.indexOfFirst { it is UpNextRow.Entry && it.entry.uid == uid }
        LaunchedEffect(row) { if (row >= 0) focus.focus(row) }
    }

    FocusList(
        items = rows,
        state = focus,
        key = { it.key },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        onLongPress = menu,
        focusable = { it !is UpNextRow.Header && it !is UpNextRow.Empty && it !is UpNextRow.Note },
        preview = { row -> (row as? UpNextRow.Entry)?.entry?.artworkUri?.let { MenuPreview.Artwork(listOf(it)) } ?: MenuPreview.None },
        modifier = Modifier.fillMaxSize(),
    ) { row, _, focused ->
        when (row) {
            UpNextRow.Shuffle -> MenuRow("随机播放", focused, value = if (snapshot.shuffleEnabled) "开启" else "关闭", showChevron = false)
            UpNextRow.Repeat -> MenuRow(
                "循环",
                focused,
                value = when (snapshot.repeatMode) {
                    RepeatMode.OFF -> "关闭"
                    RepeatMode.ALL -> "全部"
                    RepeatMode.ONE -> "单曲"
                },
                showChevron = false,
            )
            UpNextRow.Empty -> MenuRow("队列为空", focused = false, showChevron = false, enabled = false)
            is UpNextRow.Action -> MenuRow(row.label, focused, showChevron = false)
            is UpNextRow.Note -> SectionHeader(row.text)
            is UpNextRow.Header -> SectionHeader(row.text)
            is UpNextRow.Entry -> {
                val uid = row.entry.uid
                val index = queue.entries.indexOfFirst { it.uid == uid }
                val lineAbove = dragging != null && dragSteps < 0 && index == dragTarget
                val lineBelow = dragging != null && dragSteps > 0 && index == dragTarget
                Column {
                    if (lineAbove) InsertionLine()
                    TrackRow(
                        title = row.entry.title,
                        subtitle = row.entry.artistDisplay,
                        focused = focused,
                        artworkUri = row.entry.artworkUri,
                        trailing = formatDuration(row.entry.durationMs),
                        note = when (uid) {
                            moving -> "转动以移动，按下以放置"
                            dragging -> "拖动以移动"
                            else -> null
                        },
                        active = row.entry.isCurrent,
                        trailingContent = if (row.entry.isCurrent || readOnly) {
                            null
                        } else {
                            {
                                DragHandle(
                                    title = row.entry.title,
                                    onStart = {
                                        haptics.dragStart()
                                        dragging = uid
                                        dragFrom = latestQueue.entries.indexOfFirst { it.uid == uid }
                                        dragSteps = 0
                                    },
                                    onSteps = {
                                        if (it != dragSteps) haptics.dragStep()
                                        dragSteps = it
                                    },
                                    onEnd = {
                                        if (dragSteps != 0) {
                                            controller.move(uid, dragTarget)
                                            haptics.drop()
                                        }
                                        dragging = null
                                    },
                                    onCancel = {
                                        haptics.reject()
                                        dragging = null
                                    },
                                    onMove = { delta ->
                                        val from = latestQueue.entries.indexOfFirst { it.uid == uid }
                                        controller.move(uid, from + delta)
                                    },
                                )
                            }
                        },
                    )
                    if (lineBelow) InsertionLine()
                }
            }
        }
    }
}

/** The queue as it would look with [uid] moved to [to] (upcoming songs only). */
private fun QueueView.previewMove(uid: QueueUid, to: Int): QueueView {
    val from = entries.indexOfFirst { it.uid == uid }
    if (from <= currentIndex || to <= currentIndex || to !in entries.indices) return this
    val list = entries.toMutableList()
    val moved = list.removeAt(from)
    list.add(to, moved)
    // Same rule as QueueManager.move: the song joins the section it lands in.
    val before = list.getOrNull(to - 1)?.takeIf { to - 1 > currentIndex }
    val after = list.getOrNull(to + 1)
    list[to] = moved.copy(origin = before?.origin ?: after?.origin ?: moved.origin)
    return copy(entries = list)
}

/** Where a dragged song will land. */
@Composable
private fun InsertionLine() {
    val colors = PodiumTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.gutter)
            .height(2.dp)
            .background(colors.labelPrimary.copy(alpha = 0.8f), RoundedCornerShape(1.dp)),
    )
}

/**
 * The reorder handle: drag vertically to move the song (counted in rows); TalkBack gets "上移"
 * and "下移" actions instead. A drag under way calls the latest callbacks: the gesture keeps
 * running the handler it started with, which would otherwise drop the song where the row first
 * thought it would go.
 */
@Composable
private fun DragHandle(
    title: String,
    onStart: () -> Unit,
    onSteps: (Int) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
    onMove: (Int) -> Unit,
) {
    val colors = PodiumTheme.colors
    val rowPx = with(LocalDensity.current) { Spacing.trackRow.toPx() }
    val start by rememberUpdatedState(onStart)
    val steps by rememberUpdatedState(onSteps)
    val end by rememberUpdatedState(onEnd)
    val cancel by rememberUpdatedState(onCancel)
    Box(
        Modifier
            .size(44.dp)
            .pointerInput(title) {
                var travelled = 0f
                detectDragGestures(
                    onDragStart = {
                        travelled = 0f
                        start()
                    },
                    onDragEnd = { end() },
                    onDragCancel = { cancel() },
                ) { change, amount ->
                    change.consume()
                    travelled += amount.y
                    steps((travelled / rowPx).roundToInt())
                }
            }
            .semantics {
                contentDescription = "Reorder $title"
                customActions = listOf(
                    CustomAccessibilityAction("上移") { onMove(-1); true },
                    CustomAccessibilityAction("下移") { onMove(1); true },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Symbol(PodiumSymbol.DragHandle, colors.labelTertiary, size = 20.dp, weight = 500)
    }
}
