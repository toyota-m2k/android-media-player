package io.github.toyota32k.lib.player.compose

import io.github.toyota32k.lib.player.model.IChapterList
import io.github.toyota32k.lib.player.model.Range
import kotlin.math.roundToLong

/**
 * PlayerSlider の 再生位置 ⇔ X座標 変換（純粋関数／UI非依存）
 *
 * - [duration] 総再生時間 (ms)
 * - [playRange] 部分再生範囲（null なら全体）。end==0 は「最後まで」
 * - [left] レール左端の X座標 (px)
 * - [width] レールの幅 (px)
 */
class PlayerSliderGeometry(
    val duration: Long,
    playRange: Range?,
    val left: Float,
    val width: Float,
) {
    val startPosition: Long
    val endPosition: Long

    init {
        val r = playRange?.let { Range.terminate(it, duration) }
        startPosition = r?.start ?: 0L
        endPosition = (r?.end ?: duration).coerceAtLeast(startPosition)
    }

    val playLength: Long get() = endPosition - startPosition
    val isValid: Boolean get() = duration > 0L && playLength > 0L && width > 0f

    fun clampPosition(position: Long): Long = position.coerceIn(startPosition, endPosition)

    fun positionToX(position: Long): Float {
        if (playLength <= 0L) return left
        return (position - startPosition).toFloat() / playLength.toFloat() * width + left
    }

    fun xToPosition(x: Float): Long {
        if (width <= 0f) return startPosition
        return clampPosition(((x - left) / width * playLength).roundToLong() + startPosition)
    }

    /**
     * [start]-[end] の範囲（end==0 は最後まで）を、表示範囲にクリップした X座標の区間に変換する。
     * 表示範囲外なら null
     */
    fun rangeToX(start: Long, end: Long): ClosedFloatingPointRange<Float>? {
        val e = if (end == 0L) duration else end
        if (e <= startPosition || endPosition <= start || e <= start) return null
        return positionToX(clampPosition(start))..positionToX(clampPosition(e))
    }

    companion object {
        /**
         * チャプターマーカーの位置リスト（先頭チャプターは除く：View版と同じ）
         */
        fun markerPositions(chapterList: IChapterList?): List<Long> =
            chapterList?.chapters?.drop(1)?.map { it.position } ?: emptyList()
    }
}
