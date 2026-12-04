package app.podium

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.podium.core.designsystem.component.FocusList
import app.podium.core.designsystem.component.LocalRowPadding
import app.podium.core.designsystem.component.MenuRow
import app.podium.core.designsystem.component.SectionHeader
import app.podium.core.designsystem.component.LocalScreenInsets
import app.podium.core.designsystem.theme.PodiumTheme
import app.podium.core.designsystem.theme.Spacing
import app.podium.core.designsystem.type.PodiumText
import app.podium.core.interaction.rememberFocusListState

private const val SOURCE_REPOSITORY = "https://github.com/jiezi135/audioring"
private const val UPSTREAM_REPOSITORY = "https://github.com/GHOSTxASR/podium-music-player"
private const val ORIGINAL_AUTHOR = "AshmitRoy（GHOSTxASR）"

private enum class AboutIcon { GitHub }

private sealed interface AboutItem {
    data class Section(val title: String) : AboutItem
    data class Info(val label: String, val value: String) : AboutItem
    data class Action(val label: String, val subtitle: String, val icon: AboutIcon, val onClick: () -> Unit) : AboutItem
}

/** Settings ▸ About: source repository, license and original author. */
@Composable
fun AboutScreen() {
    val context = LocalContext.current
    val focus = rememberFocusListState("about")
    val versionText = "v${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）" +
        if (BuildConfig.DEBUG) " · Debug" else ""
    val items = remember(versionText) {
        listOf(
            AboutItem.Section("应用信息"),
            AboutItem.Info("版本", versionText),
            AboutItem.Section("开源协议与署名"),
            AboutItem.Action("开源仓库地址", SOURCE_REPOSITORY, AboutIcon.GitHub) {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_REPOSITORY)))
                }.onFailure {
                    Toast.makeText(context, "未找到可打开链接的浏览器", Toast.LENGTH_SHORT).show()
                }
            },
            AboutItem.Info("上游仓库", UPSTREAM_REPOSITORY),
            AboutItem.Info("主项目许可证", "GNU GPL v3.0（GPL-3.0）"),
            AboutItem.Info("原作者", ORIGINAL_AUTHOR),
        )
    }

    FocusList(
        items = items,
        state = focus,
        key = { item ->
            when (item) {
                is AboutItem.Section -> "section:${item.title}"
                is AboutItem.Info -> "info:${item.label}"
                is AboutItem.Action -> "action:${item.label}"
            }
        },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = { index ->
            (items[index] as? AboutItem.Action)?.onClick()
        },
        focusable = { it !is AboutItem.Section },
        modifier = Modifier.fillMaxSize(),
    ) { item, _, focused ->
        when (item) {
            is AboutItem.Section -> SectionHeader(item.title)
            is AboutItem.Info -> InfoRow(item.label, item.value, focused)
            is AboutItem.Action -> MenuRow(
                label = item.label,
                focused = focused,
                value = item.subtitle,
                leadingContent = { AboutIcon(item.icon) },
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, focused: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = LocalRowPadding.current, vertical = Spacing.s),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PodiumText(
                label,
                if (focused) PodiumTheme.type.rowFocused else PodiumTheme.type.row,
                PodiumTheme.colors.labelPrimary,
            )
        }
        Spacer(Modifier.height(Spacing.xs))
        PodiumText(
            value,
            PodiumTheme.type.footnote,
            PodiumTheme.colors.labelSecondary,
            maxLines = 2,
        )
    }
}

@Composable
private fun AboutIcon(icon: AboutIcon, modifier: Modifier = Modifier) {
    val tint = PodiumTheme.colors.labelSecondary
    val resource = R.drawable.ic_github
    Image(
        painter = painterResource(resource),
        contentDescription = "GitHub",
        modifier = modifier.size(24.dp),
        colorFilter = ColorFilter.tint(tint),
    )
}

