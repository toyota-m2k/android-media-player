package io.github.toyota32k.lib.player.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.toyota32k.lib.player.model.PlayerControllerModel
import io.github.toyota32k.utils.gesture.Direction
import kotlin.math.abs
import kotlin.math.min

/**
 * 動画・写真の表示領域（View 版の ExoPlayerHost に相当）。
 *
 * - 動画／写真を、表示領域に収まるようアスペクト比を保って配置し、IPlayerModel.rotation に従って回転する。
 * - pinch で拡大、ドラッグでスクロールする（zoomState）。
 * - 読み込み中はプログレス、エラー時はエラーメッセージを重ねて表示する。
 * - CAPTURE_PLAYER 方式のスナップショットを PlayerControllerModel に提供する。
 *
 * @param contentAlignment 表示領域の中でのコンテンツの位置（View 版は既定が上寄せ、ampPlayerCenteringVertically で中央）
 * @param onDoubleTap ダブルタップ。指定すると、シングルタップ（onTap）はダブルタップでないと分かるまで遅れて呼ばれる。
 *   拡大のリセットに使う場合は `{ zoomState.reset() }` を渡す。
 * @param onFlickVertical 縦のフリック（Direction.Start:上向き、End:下向き）。null ならフリックを検出しない。
 * @param onFlickHorizontal 横のフリック（Direction.Start:左向き、End:右向き）。null ならフリックを検出しない。
 *   フリックは、2 本指の操作と拡大中（ドラッグはスクロールになる）には検出しない。
 * @param flickThresholds フリックとみなす距離と速度
 */
@Composable
fun PlayerHost(
    model: PlayerControllerModel,
    modifier: Modifier = Modifier,
    zoomState: PlayerZoomState = rememberPlayerZoomState(),
    contentAlignment: Alignment = Alignment.Center,
    background: Color = Color.Black,
    onTap: ((Offset) -> Unit)? = null,
    onDoubleTap: ((Offset) -> Unit)? = null,
    onLongPress: ((Offset) -> Unit)? = null,
    onFlickVertical: ((Direction) -> Unit)? = null,
    onFlickHorizontal: ((Direction) -> Unit)? = null,
    flickThresholds: PlayerFlickThresholds = PlayerFlickDefaults.thresholds,
) {
    val playerModel = model.playerModel
    val player by playerModel.exoPlayer.collectAsStateWithLifecycle()
    val videoSize by playerModel.videoSize.collectAsStateWithLifecycle()
    val rotation by playerModel.rotation.collectAsStateWithLifecycle()
    val currentSource by playerModel.currentSource.collectAsStateWithLifecycle()
    val photoContent by playerModel.photoContent.collectAsStateWithLifecycle()
    val isLoading by playerModel.isLoading.collectAsStateWithLifecycle()
    val isError by playerModel.isError.collectAsStateWithLifecycle()
    val errorMessage by playerModel.errorMessage.collectAsStateWithLifecycle()
    val photoViewerOption by playerModel.photoViewerOption.collectAsStateWithLifecycle()
    val isPhoto = photoViewerOption.isEnabled && currentSource?.isPhoto == true

    // スナップショット（CAPTURE_PLAYER）の提供。モデルは弱参照で持つので、composition が参照を保持する
    val surfaceState = rememberPlayerVideoSurfaceState()
    DisposableEffect(model, surfaceState) {
        model.exoPlayerSnapshotSource = surfaceState
        onDispose {
            if (model.exoPlayerSnapshotSource === surfaceState) {
                model.exoPlayerSnapshotSource = null
            }
        }
    }
    // ソースが変わったら拡大を元に戻す
    LaunchedEffect(currentSource) { zoomState.reset() }

    // フリック：pointerInput を作り直さずに済むよう、コールバックは最新のものを参照する
    val currentOnFlickVertical by rememberUpdatedState(onFlickVertical)
    val currentOnFlickHorizontal by rememberUpdatedState(onFlickHorizontal)
    val flickEnabled = onFlickVertical != null || onFlickHorizontal != null

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(background)
            .clipToBounds()
            .playerZoomGestures(zoomState)
            .then(
                if (flickEnabled) {
                    Modifier.playerFlickGestures(zoomState, flickThresholds) { flick ->
                        if (flick.vertical) currentOnFlickVertical?.invoke(flick.direction)
                        else currentOnFlickHorizontal?.invoke(flick.direction)
                    }
                } else Modifier
            )
            .pointerInput(onTap, onDoubleTap, onLongPress) {
                detectTapGestures(onTap = onTap, onDoubleTap = onDoubleTap, onLongPress = onLongPress)
            },
        contentAlignment = contentAlignment,
    ) {
        val density = LocalDensity.current
        // 制約が無制限のとき（LinearLayout の layout_weight で、ComposeView が高さ UNSPECIFIED で測られる場合など）は、
        // 最小値を使う。無制限の値（Constraints.Infinity）からサイズを作ると、Constraints で表せずに例外になる。
        val viewportW = (if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth).toFloat()
        val viewportH = (if (constraints.hasBoundedHeight) constraints.maxHeight else constraints.minHeight).toFloat()

        // 回転後の表示サイズが表示領域に収まるように、回転前のコンテンツのサイズを決める
        val vs = videoSize
        val contentSize: Size = if (viewportW <= 0f || viewportH <= 0f) {
            Size.Zero
        } else if (vs == null || vs.width <= 0 || vs.height <= 0) {
            // サイズが分からない間（写真の読み込み中など）は表示領域いっぱいにする
            Size(viewportW, viewportH)
        } else {
            val quarterTurn = abs(rotation % 180) != 0
            val (w, h) = if (quarterTurn) vs.height to vs.width else vs.width to vs.height
            val ratio = min(viewportW / w, viewportH / h)
            val fitW = w * ratio
            val fitH = h * ratio
            if (quarterTurn) Size(fitH, fitW) else Size(fitW, fitH)
        }
        zoomState.updateLayout(Size(viewportW, viewportH), contentSize)

        Box(
            modifier = Modifier
                .size(with(density) { contentSize.width.toDp() }, with(density) { contentSize.height.toDp() })
                .graphicsLayer {
                    rotationZ = rotation.toFloat()
                    scaleX = zoomState.scale
                    scaleY = zoomState.scale
                    translationX = zoomState.offset.x
                    translationY = zoomState.offset.y
                },
        ) {
            // 動画の surface は常に配置しておき、写真のときは見えなくする（付け外しで黒画面にならないように）
            PlayerVideoSurface(
                player = player,
                state = surfaceState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (isPhoto) 0f else 1f },
            )
            if (isPhoto) {
                PlayerPhotoView(playerModel, photoContent, Modifier.fillMaxSize(), model.okHttpClient)
            }
        }

        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }
        if (isError) {
            Text(
                text = errorMessage ?: stringResource(R.string.player_compose_error),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}
