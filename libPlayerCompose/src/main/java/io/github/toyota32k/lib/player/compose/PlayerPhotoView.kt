package io.github.toyota32k.lib.player.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import io.github.toyota32k.lib.player.TpLib
import io.github.toyota32k.lib.player.model.IPlayerModel
import io.github.toyota32k.lib.player.model.PhotoContent
import io.github.toyota32k.lib.player.model.PhotoImageLoader
import io.github.toyota32k.logger.UtLog
import io.github.toyota32k.utils.android.RefBitmapHolder
import okhttp3.OkHttpClient

private val logger by lazy { UtLog("PPV", TpLib.logger) }

/**
 * 写真を表示する（IPlayerModel.photoContent を描画する）。
 *
 * - PhotoContent.Decoded: モデルが decode 済みの Bitmap をそのまま表示する。
 *   表示している間は自前の RefBitmapHolder で参照を持つ（モデルが次の写真に切り替えて参照を解放しても recycle されないように）。
 * - PhotoContent.ToLoad: Coil 3 で読み込んで表示する（GIF アニメを含む）。
 *   読み込めたら onPhotoLoaded、失敗したら onPhotoLoadFailed をモデルに通知する（View 版の PhotoViewRenderer と同じ規約）。
 */
@Composable
fun PlayerPhotoView(
    playerModel: IPlayerModel,
    content: PhotoContent,
    modifier: Modifier = Modifier,
    okHttpClient: OkHttpClient? = null,
) {
    when (content) {
        is PhotoContent.None -> {}
        is PhotoContent.Decoded -> DecodedPhoto(content, modifier)
        is PhotoContent.ToLoad -> PhotoToLoad(playerModel, content, modifier, okHttpClient)
    }
}

@Composable
private fun DecodedPhoto(content: PhotoContent.Decoded, modifier: Modifier) {
    val bitmap = content.bitmap.bitmapOrNull ?: return
    // 表示している間、参照を保持する（DisposableEffect は描画より前に実行される）
    DisposableEffect(content.bitmap) {
        val holder = RefBitmapHolder(content.bitmap)
        onDispose { holder.dispose() }
    }
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    Image(
        bitmap = imageBitmap,
        contentDescription = content.source.name,
        contentScale = ContentScale.Fit,
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
private fun PhotoToLoad(playerModel: IPlayerModel, content: PhotoContent.ToLoad, modifier: Modifier, okHttpClient: OkHttpClient?) {
    val context = LocalContext.current
    val imageLoader = remember(okHttpClient) { PhotoImageLoader.get(context, okHttpClient) }
    // AsyncImage は uri などが同じリクエストを同一とみなして再読み込みしないので、
    // 同じ uri のまま編集された画像も読み込み直すよう、content ごとに作り直す。
    key(content) {
        AsyncImage(
            model = remember { PhotoImageLoader.requestBuilder(context, content).build() },
            contentDescription = content.source.name,
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            modifier = modifier.fillMaxSize(),
            onSuccess = { state ->
                val image = state.result.image
                playerModel.onPhotoLoaded(content.source, image.width, image.height, PhotoImageLoader.snapshotOf(image))
            },
            onError = { state ->
                logger.error(state.result.throwable)
                playerModel.onPhotoLoadFailed(content.source)
            },
        )
    }
}
