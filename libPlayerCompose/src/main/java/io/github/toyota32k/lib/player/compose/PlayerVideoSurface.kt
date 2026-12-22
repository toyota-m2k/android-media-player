package io.github.toyota32k.lib.player.compose

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import io.github.toyota32k.lib.player.model.PlayerControllerModel

/**
 * 動画の描画先（TextureView）を保持し、スナップショット（CAPTURE_PLAYER）を提供する。
 *
 * media3-ui-compose の PlayerSurface は内部の View を公開しないため、スナップショットが撮れない。
 * また、SurfaceView は graphicsLayer による回転・拡大に追従しない（View 版も同じ理由で texture_view を使っている）。
 * そのため、TextureView を AndroidView で配置し、player.setVideoTextureView() で接続する。
 */
@Stable
class PlayerVideoSurfaceState : PlayerControllerModel.IScreenshotSource {
    internal var textureView: TextureView? by mutableStateOf(null)

    /**
     * 表示中のフレームを、TextureView の表示サイズで取得する（動画本来の解像度ではない）。
     * TextureView がまだ配置されていなければ null。
     */
    override suspend fun takeScreenshot(): Bitmap? {
        val view = textureView ?: return null
        return if (view.isAvailable) view.bitmap else null
    }
}

@Composable
fun rememberPlayerVideoSurfaceState(): PlayerVideoSurfaceState = remember { PlayerVideoSurfaceState() }

/**
 * 動画を表示する。サイズとアスペクト比は呼び出し側（PlayerHost）が決める。
 * player が null の間（killPlayer 中など）は何も描画しない。
 */
@Composable
fun PlayerVideoSurface(
    player: Player?,
    modifier: Modifier = Modifier,
    state: PlayerVideoSurfaceState = rememberPlayerVideoSurfaceState(),
) {
    AndroidView(
        factory = { context -> TextureView(context).also { state.textureView = it } },
        onRelease = { if (state.textureView === it) state.textureView = null },
        modifier = modifier,
    )
    val view = state.textureView
    DisposableEffect(player, view) {
        if (player != null && view != null) {
            player.setVideoTextureView(view)
        }
        onDispose {
            if (player != null && view != null) {
                player.clearVideoTextureView(view)
            }
        }
    }
}
