package app.podium.guide

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the tour was finished or skipped (D-57); kept on the phone. */
class GuideStore(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("podium_guide", Context.MODE_PRIVATE))

    private val _seen = MutableStateFlow(prefs.getBoolean(KEY_SEEN, false))
    val seen: StateFlow<Boolean> = _seen.asStateFlow()

    fun markSeen() {
        _seen.value = true
        prefs.edit().putBoolean(KEY_SEEN, true).apply()
    }

    /** Debug builds: as on a first launch. */
    fun forget() {
        _seen.value = false
        prefs.edit().remove(KEY_SEEN).apply()
    }

    private companion object {
        const val KEY_SEEN = "seen"
    }
}

/**
 * The tour's checkpoints (D-57): a welcome, then each thing shown on the model — the camera closes
 * in on it, a finger shows how, and the listener can try it on the model. [demo] says what the
 * animation shows, for accessibility services.
 */
enum class GuideStep(val title: String, val line: String, val demo: String) {
    WELCOME(
        "欢迎使用 Podium",
        "一款可以像真机一样握持操作的音乐播放器。下面用六个简单步骤介绍用法。",
        "Podium 的模型示意。",
    ),
    TURN(
        "转动转盘",
        "沿转盘滑动手指即可在菜单中移动，可在模型上试一试。",
        "手指沿转盘滑动，高亮行在菜单中向下移动。",
    ),
    CENTER(
        "按下中央",
        "中央按键选中当前高亮项，按一下试试。",
        "手指按下中央按键，下一级菜单滑入。",
    ),
    MENU(
        "按 Menu 返回",
        "Menu 返回上一级；长按可直接回到主页。",
        "手指按下转盘顶部的 Menu，菜单向后滑出。",
    ),
    PLAY(
        "播放与暂停",
        "转盘底部按键播放或暂停；方向键切歌，长按可快进快退。",
        "手指按下转盘底部播放键，音乐开始播放。",
    ),
    PINCH(
        "进入外部空间",
        "在 Podium 上双指捏合，即可看到作为物体置于空间中的设备。",
        "双指捏合，Podium 退回到星空空间中。",
    ),
    STICKERS(
        "自由定制",
        "在外部空间可把照片做成贴纸，贴在任意位置，点按贴纸即可试用；帮助与关机也在这里。",
        "Beside the Podium, a page of stickers; one is tapped and flies onto the Podium.",
    ),
    ;

    val isCheckpoint: Boolean get() = this != WELCOME

    /** "Step 2 of 6" for the checkpoints; nothing for the welcome. */
    val counter: String? get() = if (isCheckpoint) "第 $ordinal / $CHECKPOINTS 步" else null

    companion object {
        val CHECKPOINTS = entries.size - 1
    }
}

/**
 * The tour (D-57): which checkpoint is showing and which the listener has done on the model. A
 * done checkpoint moves on by itself (the UI waits a moment first); Next, Back and Skip are always
 * there. Finishing or skipping is remembered; Help replays it.
 */
@Stable
class GuideState(private val store: GuideStore) {
    var step: GuideStep? by mutableStateOf(null)
        private set

    var passed: Set<GuideStep> by mutableStateOf(emptySet())
        private set

    /** First launch: the welcome, unless the tour was finished or skipped before. */
    fun offer() {
        if (!store.seen.value && step == null) step = GuideStep.WELCOME
    }

    /** From the welcome, or Help's "重新播放操作指南". */
    fun begin() {
        passed = emptySet()
        step = GuideStep.TURN
    }

    fun next() {
        val s = step ?: return
        val following = GuideStep.entries.getOrNull(s.ordinal + 1)
        if (following == null) finish() else step = following
    }

    fun back() {
        val s = step ?: return
        if (s.ordinal > 1) step = GuideStep.entries[s.ordinal - 1]
    }

    /** The listener did [s] on the model. */
    fun pass(s: GuideStep) {
        if (step == s && s.isCheckpoint) passed = passed + s
    }

    fun skip() = finish()

    fun finish() {
        step = null
        store.markSeen()
    }
}
