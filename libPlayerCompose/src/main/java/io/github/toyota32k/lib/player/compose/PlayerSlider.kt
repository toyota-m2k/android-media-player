package io.github.toyota32k.lib.player.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.toyota32k.lib.player.model.IChapterList
import io.github.toyota32k.lib.player.model.IMutableChapterList
import io.github.toyota32k.lib.player.model.PlayerControllerModel
import io.github.toyota32k.lib.player.model.Range
import kotlin.math.roundToLong

/**
 * PlayerSlider の配色
 * View版 PlayerSlider の amp* 属性に対応（デフォルト値も View版に合わせている）。
 */
@Immutable
data class PlayerSliderColors(
    val railLeft: Color,            // 再生済み部分（View版: ampRailLeftColor = colorTertiary）
    val railRight: Color,           // 未再生部分（ampRailRightColor = colorSecondary）
    val disabledChapter: Color,     // 無効チャプター（ampRangeDisabledColor = colorSurfaceInverse）
    val marker: Color,              // チャプターマーカー（ampMarkerTintColor = colorOnSurfaceVariant）
    val markerTick: Color,          // レール上のチャプター区切り（ampRangeTickColor = colorSurfaceVariant）
    val underThumbOuter: Color,     // ampUnderThumbOuterColor = colorSurfaceInverse
    val underThumbInner: Color,     // ampUnderThumbInnerColor = colorPrimaryInverse
    val thumbFill: Color,           // ic_slider_thumb の塗り (colorPrimary, alpha 0.3)
    val thumbRing: Color,           // ic_slider_thumb の輪 (colorOnSurface)
)

/**
 * PlayerSlider の寸法
 * View版の DEF_* 定数に対応。
 */
@Immutable
data class PlayerSliderDimensions(
    val railHeight: Dp = 6.dp,
    val disabledChapterHeight: Dp = 1.dp,
    val markerTickWidth: Dp = 1.dp,
    val markerWidth: Dp = 5.dp,
    val markerHeight: Dp = 10.dp,
    val underThumbOuterWidth: Dp = 3.dp,
    val underThumbInnerWidth: Dp = 1.dp,
    val thumbSize: Dp = 24.dp,
    val railMarginStart: Dp = 5.dp,
    val railMarginEnd: Dp = 5.dp,
)

object PlayerSliderDefaults {
    @Composable
    fun colors(
        railLeft: Color = MaterialTheme.colorScheme.tertiary,
        railRight: Color = MaterialTheme.colorScheme.secondary,
        disabledChapter: Color = MaterialTheme.colorScheme.inverseSurface,
        marker: Color = MaterialTheme.colorScheme.onSurfaceVariant,
        markerTick: Color = MaterialTheme.colorScheme.surfaceVariant,
        underThumbOuter: Color = MaterialTheme.colorScheme.inverseSurface,
        underThumbInner: Color = MaterialTheme.colorScheme.inversePrimary,
        thumbFill: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
        thumbRing: Color = MaterialTheme.colorScheme.onSurface,
    ) = PlayerSliderColors(railLeft, railRight, disabledChapter, marker, markerTick, underThumbOuter, underThumbInner, thumbFill, thumbRing)

    val dimensions = PlayerSliderDimensions()
}

/**
 * 動画の再生位置スライダー（View版 PlayerSlider の Compose 版）
 *
 * @param position 再生位置 (ms)
 * @param duration 総再生時間 (ms)。0 のときは何も描画しない。
 * @param onPositionChangedByUser ユーザー操作（タップ／ドラッグ）による位置変更
 * @param playRange 部分再生範囲。指定するとスライダーはこの範囲だけを表示する。
 * @param chapterList チャプターリスト（無効チャプターとマーカーを描画）。IMutableChapterList なら変更に追随する。
 * @param showChapterBar false ならチャプター（無効区間・マーカー）を描画しない
 */
@Composable
fun PlayerSlider(
    position: Long,
    duration: Long,
    onPositionChangedByUser: (Long) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    playRange: Range? = null,
    chapterList: IChapterList? = null,
    showChapterBar: Boolean = true,
    colors: PlayerSliderColors = PlayerSliderDefaults.colors(),
    dimensions: PlayerSliderDimensions = PlayerSliderDefaults.dimensions,
    onDragStateChanged: ((dragging: Boolean) -> Unit)? = null,
) {
    // IMutableChapterList の中身が変わったら再描画する
    var chapterRevision by remember { mutableIntStateOf(0) }
    DisposableEffect(chapterList) {
        val disposable = (chapterList as? IMutableChapterList)?.modifiedListener?.addForever { chapterRevision++ }
        onDispose { disposable?.dispose() }
    }
    val disabledRanges = remember(chapterList, chapterRevision, showChapterBar) {
        if (showChapterBar) chapterList?.disabledRanges() ?: emptyList() else emptyList()
    }
    val markers = remember(chapterList, chapterRevision, showChapterBar) {
        if (showChapterBar) PlayerSliderGeometry.markerPositions(chapterList) else emptyList()
    }

    // ドラッグ中は、モデルからの位置ではなくユーザーの指の位置を表示する（シーク反映待ちの間に thumb が戻るのを防ぐ）
    var dragPosition by remember { mutableStateOf<Long?>(null) }
    val currentOnChanged by rememberUpdatedState(onPositionChangedByUser)
    val currentOnDrag by rememberUpdatedState(onDragStateChanged)
    val currentDuration by rememberUpdatedState(duration)
    val currentPlayRange by rememberUpdatedState(playRange)

    val markerPainter = rememberVectorPainter(PlayerIcons.PlayerSliderMarker)
    val d = dimensions
    // 縦方向のレイアウト（レール中心を基準とした上端・下端）。マーカーはレールの下に置く（View版と同じ）
    val upperHeight = maxOf(d.thumbSize / 2, d.railHeight / 2)
    val lowerHeight = maxOf(d.thumbSize / 2, d.railHeight / 2 + d.markerHeight)
    val horizontalStart = maxOf(d.railMarginStart, d.thumbSize / 2, d.markerWidth / 2)
    val horizontalEnd = maxOf(d.railMarginEnd, d.thumbSize / 2, d.markerWidth / 2)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(upperHeight + lowerHeight)
            // 無効チャプター部分のレールを BlendMode.Clear で消すため、オフスクリーンに描く
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                alpha = if (enabled) 1f else 0.5f
            }
            .semantics {
                val g = PlayerSliderGeometry(duration, playRange, 0f, 1f)
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = g.clampPosition(dragPosition ?: position).toFloat(),
                    range = g.startPosition.toFloat()..g.endPosition.toFloat().coerceAtLeast(g.startPosition.toFloat()),
                )
                if (enabled) {
                    setProgress { target ->
                        currentOnChanged(g.clampPosition(target.roundToLong()))
                        true
                    }
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val left = horizontalStart.toPx()
                val right = horizontalEnd.toPx()
                fun xToPosition(x: Float): Long =
                    PlayerSliderGeometry(currentDuration, currentPlayRange, left, size.width - left - right).xToPosition(x)

                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (currentDuration <= 0L) return@awaitEachGesture
                    down.consume()
                    currentOnDrag?.invoke(true)
                    try {
                        var pos = xToPosition(down.position.x)
                        dragPosition = pos
                        currentOnChanged(pos)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val p = xToPosition(change.position.x)
                            if (p != pos) {
                                pos = p
                                dragPosition = p
                                currentOnChanged(p)
                            }
                            change.consume()
                        }
                    } finally {
                        dragPosition = null
                        currentOnDrag?.invoke(false)
                    }
                }
            }
    ) {
        if (duration <= 0L) return@Canvas
        val left = horizontalStart.toPx()
        val right = horizontalEnd.toPx()
        val g = PlayerSliderGeometry(duration, playRange, left, size.width - left - right)
        if (!g.isValid) return@Canvas

        val cy = upperHeight.toPx()
        val pos = g.clampPosition(dragPosition ?: position)
        val posX = g.positionToX(pos)
        val railH = d.railHeight.toPx()

        // Rail
        drawHLine(colors.railLeft, g.positionToX(g.startPosition), posX, cy, railH)
        drawHLine(colors.railRight, posX, g.positionToX(g.endPosition), cy, railH)

        // Disabled chapters: レールを消して細線を引く
        for (r in disabledRanges) {
            val xr = g.rangeToX(r.start, r.end) ?: continue
            drawHLine(Color.Black, xr.start, xr.endInclusive, cy, railH, BlendMode.Clear)
            drawHLine(colors.disabledChapter, xr.start, xr.endInclusive, cy, d.disabledChapterHeight.toPx())
        }

        // Markers (レールの下) と Marker Tick（レール上の区切り線）
        val mw = d.markerWidth.toPx()
        val mh = d.markerHeight.toPx()
        val tickW = d.markerTickWidth.toPx()
        val markerTop = cy + railH / 2
        for (m in markers) {
            if (m < g.startPosition || g.endPosition < m) continue
            val x = g.positionToX(m)
            translate(x - mw / 2, markerTop) {
                with(markerPainter) { draw(Size(mw, mh), colorFilter = ColorFilter.tint(colors.marker)) }
            }
            drawHLine(colors.markerTick, x - tickW / 2, x + tickW / 2, cy, railH)
        }

        // Under thumb
        val ow = d.underThumbOuterWidth.toPx()
        val iw = d.underThumbInnerWidth.toPx()
        if (ow > 0f) drawHLine(colors.underThumbOuter, posX - ow / 2, posX + ow / 2, cy, railH)
        if (iw > 0f) drawHLine(colors.underThumbInner, posX - iw / 2, posX + iw / 2, cy, railH)

        // Thumb (ic_slider_thumb 相当：半透明の円 + 輪)
        val ts = d.thumbSize.toPx()
        if (ts > 0f) {
            val outer = ts * 10f / 24f
            val ringWidth = ts * 2f / 24f
            drawCircle(colors.thumbFill, radius = outer, center = Offset(posX, cy))
            drawCircle(colors.thumbRing, radius = outer - ringWidth / 2, center = Offset(posX, cy), style = Stroke(ringWidth))
        }
    }
}

private fun DrawScope.drawHLine(color: Color, x1: Float, x2: Float, y: Float, height: Float, blendMode: BlendMode = BlendMode.SrcOver) {
    if (x2 <= x1 || height <= 0f) return
    drawLine(color, Offset(x1, y), Offset(x2, y), strokeWidth = height, cap = StrokeCap.Butt, blendMode = blendMode)
}

/**
 * PlayerControllerModel にバインドした PlayerSlider
 * - 位置: playerSeekPosition（表示） / seekManager.requestedPositionFromSlider（ユーザー操作）
 * - 有効: isReady && !lockSlider
 */
@Composable
fun PlayerSlider(
    model: PlayerControllerModel,
    modifier: Modifier = Modifier,
    showChapterBar: Boolean = true,
    colors: PlayerSliderColors = PlayerSliderDefaults.colors(),
    dimensions: PlayerSliderDimensions = PlayerSliderDefaults.dimensions,
) {
    val playerModel = model.playerModel
    val position by playerModel.playerSeekPosition.collectAsStateWithLifecycle()
    val duration by playerModel.naturalDuration.collectAsStateWithLifecycle()
    val playRange by playerModel.playRange.collectAsStateWithLifecycle()
    val chapterList by playerModel.chapterList.collectAsStateWithLifecycle()
    val isReady by playerModel.isReady.collectAsStateWithLifecycle()
    val locked by model.lockSlider.collectAsStateWithLifecycle(false)
    PlayerSlider(
        position = position,
        duration = duration,
        onPositionChangedByUser = { playerModel.seekManager.requestedPositionFromSlider.value = it },
        modifier = modifier,
        enabled = isReady && !locked,
        playRange = playRange,
        chapterList = chapterList,
        showChapterBar = showChapterBar,
        colors = colors,
        dimensions = dimensions,
    )
}
