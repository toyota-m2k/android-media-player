package io.github.toyota32k.lib.player.compose

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerZoomStateTest {
    private fun fitted() = PlayerZoomState().apply {
        // 表示領域 1000x600 に、高さを合わせて 800x600 のコンテンツを表示
        updateLayout(Size(1000f, 600f), Size(800f, 600f))
    }

    @Test
    fun panWithoutZoomKeepsNotZoomed() {
        // 上・左方向（負の pan）でも -0.0 が残らず、拡大していない扱いのまま
        for (pan in listOf(Offset(0f, -50f), Offset(-50f, 0f), Offset(-30f, -30f), Offset(40f, 40f))) {
            val state = fitted()
            state.transform(Offset(500f, 300f), pan, 1f)
            assertFalse("pan=$pan offset=${state.offset}", state.isZoomed)
            assertEquals(Offset.Zero, state.offset)
        }
    }

    @Test
    fun panWhileZoomedIsClamped() {
        val state = fitted()
        state.transform(Offset(500f, 300f), Offset.Zero, 2f)   // 1600x1200 → 余り x:300, y:300
        assertTrue(state.isZoomed)
        state.transform(Offset(500f, 300f), Offset(-1000f, 1000f), 1f)
        assertEquals(Offset(-300f, 300f), state.offset)
    }

    @Test
    fun tinyOverflowFromFittingIsIgnored() {
        // フィット計算の誤差で、コンテンツが表示領域よりわずかに大きい場合
        val state = PlayerZoomState().apply { updateLayout(Size(2560f, 1600f), Size(2026.6667f, 1600.0001f)) }
        state.transform(Offset(1280f, 800f), Offset(0f, 30f), 1f)
        assertFalse("offset=${state.offset}", state.isZoomed)
    }
}
