package io.github.toyota32k.lib.player.compose

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Size
import coil3.toBitmap
import io.github.toyota32k.lib.player.TpLib
import io.github.toyota32k.lib.player.model.IPlayerModel
import io.github.toyota32k.lib.player.model.PhotoContent
import io.github.toyota32k.lib.player.model.PhotoSizeOption
import io.github.toyota32k.logger.UtLog
import io.github.toyota32k.utils.android.RefBitmap.Companion.toRef
import io.github.toyota32k.utils.android.RefBitmapHolder
import okhttp3.OkHttpClient
import java.lang.ref.WeakReference
import kotlin.math.max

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
    val imageLoader = remember(okHttpClient) { PlayerImageLoader.get(context, okHttpClient) }
    val request = remember(content) {
        val src = content.source
        ImageRequest.Builder(context)
            .data(src.uri)
            .apply {
                when (content.sizeOption) {
                    PhotoSizeOption.Original -> size(Size.ORIGINAL)
                    PhotoSizeOption.FitToImageView -> {}   // 指定しなければ表示領域のサイズで読み込まれる
                    PhotoSizeOption.LimitByScreen -> {
                        val size = context.resources.displayMetrics.run { max(widthPixels, heightPixels) }
                        size(size, size)
                    }
                }
                content.cacheHint?.let { hint ->
                    memoryCacheKey("${src.uri}#$hint")
                }
            }
            .diskCachePolicy(CachePolicy.DISABLED)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = content.source.name,
        imageLoader = imageLoader,
        contentScale = ContentScale.Fit,
        modifier = modifier.fillMaxSize(),
        onSuccess = { state ->
            val image = state.result.image
            // Coil のメモリキャッシュが持っている Bitmap をモデル側で recycle されないよう、スナップショット用にはコピーを渡す
            val bitmap = if (image is BitmapImage) {
                image.bitmap.let { it.copy(it.config ?: Bitmap.Config.ARGB_8888, false) }
            } else {
                image.toBitmap()   // GIF アニメなどは新しく作られた Bitmap なので自分のもの
            }
            playerModel.onPhotoLoaded(content.source, image.width, image.height, bitmap.toRef())
        },
        onError = { state ->
            PlayerImageLoader.logger.error(state.result.throwable)
            playerModel.onPhotoLoadFailed(content.source)
        },
    )
}

/**
 * 写真表示用の Coil ImageLoader。OkHttpClient ごとに 1 つ作って使い回す。
 */
internal object PlayerImageLoader {
    val logger by lazy { UtLog("PIL", TpLib.logger) }
    private var cached: Pair<WeakReference<OkHttpClient>?, ImageLoader>? = null

    @Synchronized
    fun get(context: Context, client: OkHttpClient?): ImageLoader {
        cached?.let { (clientRef, loader) ->
            if (clientRef?.get() === client) return loader
        }
        val loader = ImageLoader.Builder(context.applicationContext)
            .components {
                // GIF アニメ。API 28 以上は ImageDecoder ベース、それ未満は Movie ベースのデコーダーを使う
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                if (client != null) {
                    add(OkHttpNetworkFetcherFactory(callFactory = { client }))
                }
            }
            .build()
        cached = (client?.let { WeakReference(it) }) to loader
        return loader
    }
}
