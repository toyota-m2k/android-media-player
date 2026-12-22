package io.github.toyota32k.lib.player.compose

import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import io.github.toyota32k.lib.player.model.VisibleAreaParams

/**
 * 動画・写真の拡大／スクロールの状態。
 *
 * scale はコンテンツ中央をピボットとする拡大率、offset はコンテンツ中央の移動量（ピクセル、表示座標系）。
 * View 版の UtManipulationAgent（pinch で拡大、ドラッグでスクロール）に相当する。
 * 構成変更（回転など）をまたいで保持される。
 */
@Stable
class PlayerZoomState(initialScale: Float = 1f, initialOffset: Offset = Offset.Zero, val minScale: Float = 1f, val maxScale: Float = 10f) {
    var scale by mutableFloatStateOf(initialScale)
        private set
    var offset by mutableStateOf(initialOffset)
        private set

    // 表示領域（PlayerHost）とコンテンツ（拡大前の表示サイズ）。PlayerHost がレイアウト時に設定する
    internal var viewportSize: Size = Size.Zero
    internal var contentSize: Size = Size.Zero

    val isZoomed: Boolean get() = scale != 1f || offset != Offset.Zero

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    /**
     * centroid（表示領域内の座標）を中心に zoomChange 倍し、pan だけ移動する。
     */
    fun transform(centroid: Offset, pan: Offset, zoomChange: Float) {
        val newScale = (scale * zoomChange).coerceIn(minScale, maxScale)
        val actualZoom = newScale / scale
        val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
        // centroid の下にあるコンテンツの点が、拡大後も centroid の下に来るように offset を補正する
        val fromCentroid = offset - (centroid - center)
        scale = newScale
        offset = clampOffset(fromCentroid * actualZoom + (centroid - center) + pan)
    }

    internal fun updateLayout(viewport: Size, content: Size) {
        viewportSize = viewport
        contentSize = content
        offset = clampOffset(offset)
    }

    private fun clampOffset(o: Offset): Offset {
        // 拡大したコンテンツが表示領域より大きい方向だけスクロールできる（端が表示領域の内側に入らない）
        // 表示領域にフィットさせたコンテンツは、浮動小数点の誤差で表示領域よりわずかに大きくなることがある（実測 6.1e-5px）。
        // そのままだと拡大していないのにドラッグで offset が微小にずれて isZoomed が true になるので、1px 未満の余りは無視する。
        fun limit(over: Float): Float = if (over < 1f) 0f else over / 2f
        val maxX = limit(contentSize.width * scale - viewportSize.width)
        val maxY = limit(contentSize.height * scale - viewportSize.height)
        // + 0f で -0.0 を 0.0 にする。Offset の等価比較はビット比較なので、-0.0 が残ると Offset.Zero と一致せず、
        // 拡大していないのに（上・左方向へドラッグしただけで）isZoomed が true になってしまう。
        return Offset(o.x.coerceIn(-maxX, maxX) + 0f, o.y.coerceIn(-maxY, maxY) + 0f)
    }

    /**
     * 現在表示されている範囲を、コンテンツに対する割合で返す（View 版 VideoPlayerView#visibleAreaParams に相当）。
     * 回転は考慮しない（View 版と同じ）。
     */
    val visibleAreaParams: VisibleAreaParams
        get() {
            if (scale == 1f && offset == Offset.Zero) return VisibleAreaParams.IDENTITY
            val cw = contentSize.width
            val ch = contentSize.height
            if (cw <= 0f || ch <= 0f) return VisibleAreaParams.IDENTITY
            // 表示領域の左上・右下を、拡大前のコンテンツ座標に戻す
            fun toContent(p: Offset): Offset {
                val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                return (p - center - offset) / scale + Offset(cw / 2f, ch / 2f)
            }
            val s = toContent(Offset.Zero)
            val e = toContent(Offset(viewportSize.width, viewportSize.height))
            return VisibleAreaParams(
                (s.x / cw).coerceIn(0f, 1f),
                (s.y / ch).coerceIn(0f, 1f),
                (e.x / cw).coerceIn(0f, 1f),
                (e.y / ch).coerceIn(0f, 1f),
            )
        }

    companion object {
        val Saver: Saver<PlayerZoomState, *> = listSaver(
            save = { listOf(it.scale, it.offset.x, it.offset.y, it.minScale, it.maxScale) },
            restore = { PlayerZoomState(it[0], Offset(it[1], it[2]), it[3], it[4]) },
        )
    }
}

@Composable
fun rememberPlayerZoomState(minScale: Float = 1f, maxScale: Float = 10f): PlayerZoomState =
    rememberSaveable(saver = PlayerZoomState.Saver) { PlayerZoomState(minScale = minScale, maxScale = maxScale) }

/**
 * pinch で拡大、ドラッグでスクロールする。
 */
fun Modifier.playerZoomGestures(state: PlayerZoomState): Modifier =
    pointerInput(state) {
        detectTransformGestures { centroid, pan, zoom, _ ->
            state.transform(centroid, pan, zoom)
        }
    }
