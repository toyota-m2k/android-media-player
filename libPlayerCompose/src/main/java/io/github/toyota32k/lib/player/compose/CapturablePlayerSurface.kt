package io.github.toyota32k.lib.player.compose

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.modifiers.resizeWithContentScale
import androidx.media3.ui.compose.state.rememberPresentationState
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * スパイク: media3-ui-compose の PlayerSurface は内部の SurfaceView を公開しないため、
 * スナップショット (PixelCopy) 用に SurfaceView を自前で保持する Surface を用意する。
 */
@Stable
class PlayerSurfaceCapturer {
    // AndroidView の factory で生成された後に DisposableEffect を再実行させるため State で保持する
    internal var surfaceView: SurfaceView? by mutableStateOf(null)

    /**
     * 表示中のフレームを SurfaceView の表示サイズでキャプチャする。
     * SurfaceView が未生成・サイズ0の場合は null。
     */
    suspend fun capture(): Bitmap? {
        val view = surfaceView ?: return null
        if (view.width <= 0 || view.height <= 0 || !view.holder.surface.isValid) return null
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        return suspendCancellableCoroutine { cont ->
            PixelCopy.request(view, bitmap, { result ->
                if (result == PixelCopy.SUCCESS) {
                    cont.resume(bitmap)
                } else {
                    bitmap.recycle()
                    cont.resume(null)
                }
            }, Handler(Looper.getMainLooper()))
        }
    }
}

@Composable
fun rememberPlayerSurfaceCapturer(): PlayerSurfaceCapturer = remember { PlayerSurfaceCapturer() }

/**
 * スパイク: SurfaceView を自前で保持する動画 Surface。
 * アスペクト比の維持には media3-ui-compose の PresentationState / resizeWithContentScale を使う。
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun CapturablePlayerSurface(
    player: Player?,
    capturer: PlayerSurfaceCapturer,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val presentationState = rememberPresentationState(player)
    Box(modifier, contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context -> SurfaceView(context).also { capturer.surfaceView = it } },
            modifier = Modifier.resizeWithContentScale(contentScale, presentationState.videoSizeDp),
            onRelease = { capturer.surfaceView = null },
        )
    }
    val view = capturer.surfaceView
    DisposableEffect(player, view) {
        if (player != null && view != null) {
            player.setVideoSurfaceView(view)
        }
        onDispose {
            if (player != null && view != null) {
                player.clearVideoSurfaceView(view)
            }
        }
    }
}
