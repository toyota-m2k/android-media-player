package io.github.toyota32k.lib.player.compose

import io.github.toyota32k.lib.player.model.Range
import io.github.toyota32k.lib.player.model.addChapter
import io.github.toyota32k.lib.player.model.chapter.ChapterList
import io.github.toyota32k.lib.player.model.chapter.MutableChapterList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSliderGeometryTest {
    private val eps = 0.001f

    @Test
    fun fullRange() {
        val g = PlayerSliderGeometry(duration = 10_000L, playRange = null, left = 10f, width = 100f)
        assertTrue(g.isValid)
        assertEquals(0L, g.startPosition)
        assertEquals(10_000L, g.endPosition)
        assertEquals(10f, g.positionToX(0L), eps)
        assertEquals(60f, g.positionToX(5_000L), eps)
        assertEquals(110f, g.positionToX(10_000L), eps)
        assertEquals(5_000L, g.xToPosition(60f))
        // 範囲外の x はクランプされる
        assertEquals(0L, g.xToPosition(-50f))
        assertEquals(10_000L, g.xToPosition(500f))
    }

    @Test
    fun roundTrip() {
        val g = PlayerSliderGeometry(duration = 123_456L, playRange = null, left = 7f, width = 1234f)
        for (p in listOf(0L, 1L, 999L, 61_234L, 123_456L)) {
            // 1px 未満の誤差で往復できること
            val back = g.xToPosition(g.positionToX(p))
            assertTrue("p=$p back=$back", kotlin.math.abs(back - p) <= 123_456L / 1234)
        }
    }

    @Test
    fun playRange() {
        val g = PlayerSliderGeometry(duration = 10_000L, playRange = Range(2_000L, 4_000L), left = 0f, width = 200f)
        assertEquals(2_000L, g.startPosition)
        assertEquals(4_000L, g.endPosition)
        assertEquals(0f, g.positionToX(2_000L), eps)
        assertEquals(100f, g.positionToX(3_000L), eps)
        assertEquals(3_000L, g.xToPosition(100f))
        assertEquals(2_000L, g.clampPosition(0L))
        assertEquals(4_000L, g.clampPosition(9_000L))
    }

    @Test
    fun openEndedPlayRange() {
        // end==0 は「最後まで」
        val g = PlayerSliderGeometry(duration = 10_000L, playRange = Range(6_000L, 0L), left = 0f, width = 100f)
        assertEquals(6_000L, g.startPosition)
        assertEquals(10_000L, g.endPosition)
    }

    @Test
    fun invalid() {
        assertFalse(PlayerSliderGeometry(0L, null, 0f, 100f).isValid)
        assertFalse(PlayerSliderGeometry(1000L, null, 0f, 0f).isValid)
        // 長さゼロでも例外にならない
        val g = PlayerSliderGeometry(0L, null, 5f, 100f)
        assertEquals(5f, g.positionToX(0L), eps)
        assertEquals(0L, g.xToPosition(50f))
    }

    @Test
    fun rangeToX() {
        val g = PlayerSliderGeometry(duration = 10_000L, playRange = Range(2_000L, 6_000L), left = 0f, width = 400f)
        // 完全に内側
        val r1 = g.rangeToX(3_000L, 4_000L)!!
        assertEquals(100f, r1.start, eps)
        assertEquals(200f, r1.endInclusive, eps)
        // 表示範囲にまたがる → クリップ
        val r2 = g.rangeToX(1_000L, 3_000L)!!
        assertEquals(0f, r2.start, eps)
        assertEquals(100f, r2.endInclusive, eps)
        // end==0 は最後まで → 表示範囲の終端でクリップ
        val r3 = g.rangeToX(5_000L, 0L)!!
        assertEquals(300f, r3.start, eps)
        assertEquals(400f, r3.endInclusive, eps)
        // 範囲外
        assertNull(g.rangeToX(0L, 2_000L))
        assertNull(g.rangeToX(6_000L, 8_000L))
        assertNull(g.rangeToX(4_000L, 4_000L))
    }

    @Test
    fun markers() {
        ChapterList.MIN_CHAPTER_INTERVAL = 100L
        assertEquals(emptyList<Long>(), PlayerSliderGeometry.markerPositions(null))
        val list = MutableChapterList()
        list.addChapter(1_000L, "a", false)
        list.addChapter(3_000L, "b", false)
        // 先頭チャプター (0) は除く
        assertEquals(listOf(1_000L, 3_000L), PlayerSliderGeometry.markerPositions(list))
    }
}
