package app.podium.feature.library

import app.podium.core.model.ArtistCredit
import app.podium.core.model.SourceId
import app.podium.core.model.SourceRef
import app.podium.core.model.Track
import app.podium.core.model.TrackId
import org.junit.Test
import kotlin.test.assertEquals

class LibraryOrderTest {

    private fun track(title: String) = Track(
        id = TrackId.of(SourceId("test"), title),
        source = SourceRef(SourceId("test"), title),
        title = title,
        artists = listOf(ArtistCredit("测试歌手")),
    )

    @Test
    fun `Chinese episode titles sort naturally by episode number`() {
        val titles = listOf(
            "成瘾第七期",
            "成瘾第三期",
            "成瘾第二期",
            "成瘾第五期",
            "成瘾第六期",
            "成瘾第四期",
            "成瘾第一期",
        )
        val sorted = titles.map(::track).sortTracks(SongSort.TITLE).map { it.title }
        assertEquals(
            listOf(
                "成瘾第一期",
                "成瘾第二期",
                "成瘾第三期",
                "成瘾第四期",
                "成瘾第五期",
                "成瘾第六期",
                "成瘾第七期",
            ),
            sorted,
        )
    }

    @Test
    fun `ASCII numeric suffixes sort naturally`() {
        val titles = listOf("Song 10", "Song 2", "Song 1")
        val sorted = titles.map(::track).sortTracks(SongSort.TITLE).map { it.title }
        assertEquals(listOf("Song 1", "Song 2", "Song 10"), sorted)
    }
}
