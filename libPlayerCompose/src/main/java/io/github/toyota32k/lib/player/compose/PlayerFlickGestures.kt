package io.github.toyota32k.lib.player.compose

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.toyota32k.utils.gesture.Direction
import kotlin.math.abs

/**
 * フリック（弾くような速いドラッグ）と判定する条件
 *
 * 既定値は View 版（android-utilities の UtGestureInterpreter）と同じ。
 *
 * @param minDistance 指を離すまでに動いた距離の下限（縦フリックなら縦方向の距離）
 * @param minVelocity 指を離したときの速度の下限（1 秒あたり）
 */
@Immutable
data class PlayerFlickThresholds(
    val minDistance: Dp = 100.dp,
    val minVelocity: Dp = 2000.dp,
)

object PlayerFlickDefaults {
    val thresholds = PlayerFlickThresholds()
}

/**
 * フリックの判定結果
 * @param vertical true:縦フリック、false:横フリック
 * @param direction Start:上／左、End:下／右
 */
internal data class PlayerFlick(val vertical: Boolean, val direction: Direction)

/**
 * 移動量と速度から、フリックかどうかを判定する（View 版 UtGestureInterpreter#onFling と同じ判定）。
 * 縦・横は移動量の大きい方で決め、その方向の距離と速度がどちらも下限を超えたときにフリックとみなす。
 *
 * @param delta 指が触れた位置から離した位置までの移動量（px）
 * @param velocity 指を離したときの速度（px/秒）
 * @return フリックでなければ null
 */
internal fun classifyFlick(delta: Offset, velocity: Offset, minDistancePx: Float, minVelocityPx: Float): PlayerFlick? {
    val vertical = abs(delta.y) >= abs(delta.x)
    val distance = if (vertical) delta.y else delta.x
    val speed = if (vertical) velocity.y else velocity.x
    if (abs(distance) <= minDistancePx || abs(speed) <= minVelocityPx) return null
    return PlayerFlick(vertical, if (distance > 0) Direction.End else Direction.Start)
}

/**
 * フリックを検出する。
 *
 * - タップや拡大の処理を妨げないよう、イベントは消費せず Initial パスで観察するだけにする。
 * - 2 本指以上の操作（ピンチ）と、拡大中（zoomState.isZoomed：ドラッグはスクロールになる）は無視する。
 * - コールバックが null の向きのフリックは通知しない。
 */
internal fun Modifier.playerFlickGestures(
    zoomState: PlayerZoomState,
    thresholds: PlayerFlickThresholds,
    onFlick: (PlayerFlick) -> Unit,
): Modifier = this.then(
    Modifier.pointerInput(zoomState, thresholds) {
        val minDistancePx = thresholds.minDistance.toPx()
        val minVelocityPx = thresholds.minVelocity.toPx()
        awaitPointerEventScope {
            while (true) {
                // 最初の指が触れるのを待つ
                var event = awaitPointerEvent(PointerEventPass.Initial)
                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                val tracker = VelocityTracker()
                tracker.addPointerInputChange(down)
                val start = down.position
                var end = start
                var multiTouch = false
                // 指が離れるまで追跡する
                while (true) {
                    event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } > 1) multiTouch = true
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    tracker.addPointerInputChange(change)
                    end = change.position
                    if (!change.pressed) break
                }
                if (multiTouch || zoomState.isZoomed) continue
                val v = tracker.calculateVelocity()
                classifyFlick(end - start, Offset(v.x, v.y), minDistancePx, minVelocityPx)?.let(onFlick)
            }
        }
    }
)
