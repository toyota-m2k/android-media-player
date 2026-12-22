package io.github.toyota32k.lib.player.compose

import androidx.compose.ui.geometry.Offset
import io.github.toyota32k.utils.gesture.Direction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerFlickTest {
    private val minDistance = 100f
    private val minVelocity = 2000f
    private fun classify(delta: Offset, velocity: Offset) = classifyFlick(delta, velocity, minDistance, minVelocity)

    @Test
    fun verticalFlick() {
        assertEquals(PlayerFlick(true, Direction.End), classify(Offset(10f, 300f), Offset(0f, 3000f)))
        assertEquals(PlayerFlick(true, Direction.Start), classify(Offset(-10f, -300f), Offset(0f, -3000f)))
    }

    @Test
    fun horizontalFlick() {
        assertEquals(PlayerFlick(false, Direction.End), classify(Offset(300f, 50f), Offset(3000f, 0f)))
        assertEquals(PlayerFlick(false, Direction.Start), classify(Offset(-300f, 50f), Offset(-3000f, 0f)))
    }

    @Test
    fun axisIsDecidedByLargerMovement() {
        // 縦の方が大きければ、横の速度が大きくても縦として判定する（縦の速度が足りないのでフリックではない）
        assertNull(classify(Offset(200f, 250f), Offset(5000f, 100f)))
    }

    @Test
    fun tooShortOrTooSlowIsNotFlick() {
        assertNull(classify(Offset(0f, 100f), Offset(0f, 5000f)))     // 距離が下限ちょうど（超えていない）
        assertNull(classify(Offset(0f, 500f), Offset(0f, 2000f)))     // 速度が下限ちょうど
        assertNull(classify(Offset(0f, 500f), Offset(0f, 1000f)))     // 遅いドラッグ
        assertNull(classify(Offset.Zero, Offset.Zero))                 // タップ
    }
}
