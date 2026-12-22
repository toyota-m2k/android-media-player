package io.github.toyota32k.lib.player.view

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.core.graphics.drawable.toBitmap
import com.bumptech.glide.Glide
import com.bumptech.glide.integration.okhttp3.OkHttpUrlLoader
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.bumptech.glide.signature.ObjectKey
import io.github.toyota32k.lib.player.TpLib
import io.github.toyota32k.lib.player.model.IPlayerModel
import io.github.toyota32k.lib.player.model.PhotoContent
import io.github.toyota32k.lib.player.model.PhotoSizeOption
import io.github.toyota32k.logger.UtLog
import io.github.toyota32k.utils.IDisposable
import io.github.toyota32k.utils.android.RefBitmap.Companion.toRef
import io.github.toyota32k.utils.android.RefBitmapHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.InputStream
import java.lang.ref.WeakReference
import kotlin.math.max

/**
 * IPlayerModel#photoContent を ImageView に描画する（View版の写真ビューア）
 *
 * core 分割前は BasicPlayerModel が ImageView を直接操作していたが、その処理をここに移した。
 * - PhotoContent.Decoded: IPhotoLoader が返した Bitmap をそのまま表示する。
 * - PhotoContent.ToLoad: Glide で読み込み、結果を IPlayerModel#onPhotoLoaded / onPhotoLoadFailed で通知する。
 *
 * 表示中の Bitmap は自前の RefBitmapHolder で参照を保持する。モデルが次の写真に切り替えて参照を解放しても、
 * ImageView が描画中の Bitmap が recycle されないようにするため。
 */
internal class PhotoViewRenderer(private val model: IPlayerModel, photoView: ImageView) : IDisposable {
    companion object {
        val logger by lazy { UtLog("PVR", TpLib.logger) }

        private var registeredOkHttpClient: WeakReference<OkHttpClient>? = null

        /**
         * Glide に OkHttpUrlLoader を登録する（PlayerControllerModel.Builder#customOkHttpClient で指定されたクライアント）
         * core 分割前は Builder#build() で行っていた。
         */
        fun registerOkHttpClient(context: Context, client: OkHttpClient?) {
            if (client == null || registeredOkHttpClient?.get() === client) return
            Glide.get(context.applicationContext).registry.replace(
                GlideUrl::class.java,
                InputStream::class.java,
                OkHttpUrlLoader.Factory(client)
            )
            registeredOkHttpClient = WeakReference(client)
        }
    }

    private val viewRef = WeakReference(photoView)
    private val holder = RefBitmapHolder()
    private val job: Job = model.scope.launch(Dispatchers.Main.immediate) {
        model.photoContent.collect { render(it) }
    }

    private fun render(content: PhotoContent) {
        val view = viewRef.get() ?: return
        when (content) {
            is PhotoContent.None -> {
                view.setImageDrawable(null)
                holder.set(null)
            }
            is PhotoContent.Decoded -> {
                // 新しい Bitmap をセットしてから古い Bitmap の参照を解放する
                view.setImageBitmap(content.bitmap.bitmapOrNull)
                holder.set(content.bitmap)
            }
            is PhotoContent.ToLoad -> {
                view.setImageDrawable(null)
                holder.set(null)
                loadWithGlide(view, content)
            }
        }
    }

    private fun loadWithGlide(photoView: ImageView, content: PhotoContent.ToLoad) {
        val src = content.source
        val context = photoView.context
        Glide.with(context)
            // Glide は GIF の種類を自動で判別するので asGif() は不要。
            .load(src.uri)
            // 次画像のロード中に直前画像を placeholder として保持すると黒フラッシュは防げるが、
            // デバイス回転時に直前画像が Glide によって recycle されて強制終了することがある。
            // そのため、Glide は GIF (AnimationGIF) の表示専用とし、それ以外 (JPG/PNG) は OS 標準 API で展開する（IPhotoLoader）。
            .dontAnimate()
            .listener(object : RequestListener<Drawable> {
                override fun onLoadFailed(
                    e: GlideException?,
                    model: Any?,
                    target: Target<Drawable?>,
                    isFirstResource: Boolean
                ): Boolean {
                    logger.error("Failed to load image: ${e?.message}")
                    viewRef.get()?.setImageDrawable(null)
                    this@PhotoViewRenderer.model.onPhotoLoadFailed(src)
                    return false
                }
                override fun onResourceReady(
                    resource: Drawable,
                    model: Any,
                    target: Target<Drawable?>?,
                    dataSource: com.bumptech.glide.load.DataSource,
                    isFirstResource: Boolean
                ): Boolean {
                    // Glide が保持している Bitmap を外部で recycle すると状態異常になるため、スナップショット用にはコピーを渡す
                    val bitmap = if (resource is BitmapDrawable) {
                        resource.bitmap.let { it.copy(it.config ?: Bitmap.Config.ARGB_8888, false) }.toRef()
                    } else {
                        resource.toBitmap().toRef()   // GIF などは新しく作られた Bitmap なので自分のもの
                    }
                    this@PhotoViewRenderer.model.onPhotoLoaded(src, resource.intrinsicWidth, resource.intrinsicHeight, bitmap)
                    return false // false を返すと、Glide が通常どおり ImageView に画像を表示する
                }
            })
            .run {
                when (content.sizeOption) {
                    PhotoSizeOption.Original -> override(Target.SIZE_ORIGINAL)
                    PhotoSizeOption.FitToImageView -> override(photoView.width, photoView.height)
                    PhotoSizeOption.LimitByScreen -> {
                        val size = context.resources.displayMetrics.run { max(widthPixels, heightPixels) }
                        override(size, size)
                    }
                }
            }.run {
                val hint = content.cacheHint
                if (hint != null) {
                    signature(ObjectKey(hint))
                } else this
            }
            .diskCacheStrategy(DiskCacheStrategy.NONE)
            .into(photoView)
    }

    override fun dispose() {
        job.cancel()
        viewRef.get()?.setImageDrawable(null)
        viewRef.clear()
        holder.dispose()
    }
}
