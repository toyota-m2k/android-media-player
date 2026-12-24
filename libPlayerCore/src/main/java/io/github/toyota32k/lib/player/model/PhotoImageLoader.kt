package io.github.toyota32k.lib.player.model

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import coil3.BitmapImage
import coil3.Image
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.ConnectivityChecker
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Size
import coil3.toBitmap
import io.github.toyota32k.utils.android.RefBitmap
import io.github.toyota32k.utils.android.RefBitmap.Companion.toRef
import okhttp3.OkHttpClient
import java.lang.ref.WeakReference
import kotlin.math.max

/**
 * PhotoContent.ToLoad を Coil で読み込むための、View版 / Compose版 共通の処理。
 */
object PhotoImageLoader {
    private var cached: Pair<WeakReference<OkHttpClient>?, ImageLoader>? = null

    /**
     * 写真表示用の ImageLoader を取得する。OkHttpClient ごとに 1 つ作って使い回す。
     * @param client    HTTP通信に使う OkHttpClient（PlayerControllerModel#okHttpClient）。null なら既定の設定の OkHttpClient。
     */
    @OptIn(ExperimentalCoilApi::class)     // ConnectivityChecker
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
                // Coil は、端末がインターネットに接続していないと判断すると通信せずにエラーにする。
                // LAN 内のサーバーにはインターネット接続がなくてもアクセスできるので、この判定を無効にする。
                add(OkHttpNetworkFetcherFactory(
                    callFactory = { client ?: OkHttpClient() },
                    connectivityChecker = { ConnectivityChecker.ONLINE },
                ))
            }
            .build()
        cached = (client?.let { WeakReference(it) }) to loader
        return loader
    }

    /**
     * 読み込みリクエストを作る。target / listener などは呼び出し側で追加する。
     */
    fun requestBuilder(context: Context, content: PhotoContent.ToLoad): ImageRequest.Builder {
        return ImageRequest.Builder(context)
            .data(content.source.uri)
            .apply {
                when (content.sizeOption) {
                    PhotoSizeOption.Original -> size(Size.ORIGINAL)
                    PhotoSizeOption.FitToImageView -> {}   // 指定しなければ表示領域のサイズで読み込まれる
                    PhotoSizeOption.LimitByScreen -> {
                        val size = context.resources.displayMetrics.run { max(widthPixels, heightPixels) }
                        size(size, size)
                    }
                }
            }
            .precision(Precision.INEXACT)   // 指定サイズより小さい画像を拡大してデコードしない
            .allowHardware(false)           // スナップショットや切り抜きで画素を読めるようにする
            // uri をキーにしたキャッシュを使うと、同じ uri のまま画像が編集されたときに古い画像が表示されてしまう。
            // （なお、GIF アニメは、もともと Coil のメモリキャッシュの対象外）
            .memoryCachePolicy(CachePolicy.DISABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
    }

    /**
     * IPlayerModel#onPhotoLoaded に渡すスナップショット用の Bitmap を作る。
     * モデル側で recycle されても表示中の画像に影響しないよう、必ず別のインスタンスを返す。
     */
    fun snapshotOf(image: Image): RefBitmap {
        val bitmap = if (image is BitmapImage) {
            image.bitmap.let { it.copy(it.config ?: Bitmap.Config.ARGB_8888, false) }
        } else {
            image.toBitmap()   // GIF アニメなどは新しく作られた Bitmap なので自分のもの
        }
        return bitmap.toRef()
    }
}
