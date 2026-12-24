package io.github.toyota32k.lib.player.view

import android.widget.ImageView
import coil3.request.Disposable
import coil3.request.target
import io.github.toyota32k.lib.player.TpLib
import io.github.toyota32k.lib.player.model.IPlayerModel
import io.github.toyota32k.lib.player.model.PhotoContent
import io.github.toyota32k.lib.player.model.PhotoImageLoader
import io.github.toyota32k.logger.UtLog
import io.github.toyota32k.utils.IDisposable
import io.github.toyota32k.utils.android.RefBitmapHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.lang.ref.WeakReference

/**
 * IPlayerModel#photoContent を ImageView に描画する（View版の写真ビューア）
 *
 * - PhotoContent.Decoded: IPhotoLoader が返した Bitmap をそのまま表示する。
 * - PhotoContent.ToLoad: Coil で読み込み、結果を IPlayerModel#onPhotoLoaded / onPhotoLoadFailed で通知する。
 *
 * 表示中の Bitmap は自前の RefBitmapHolder で参照を保持する。モデルが次の写真に切り替えて参照を解放しても、
 * ImageView が描画中の Bitmap が recycle されないようにするため。
 */
internal class PhotoViewRenderer(
    private val model: IPlayerModel,
    photoView: ImageView,
    private val okHttpClient: OkHttpClient?,
) : IDisposable {
    companion object {
        val logger by lazy { UtLog("PVR", TpLib.logger) }
    }

    private val viewRef = WeakReference(photoView)
    private val holder = RefBitmapHolder()
    private var loading: Disposable? = null
    private val job: Job = model.scope.launch(Dispatchers.Main.immediate) {
        model.photoContent.collect { render(it) }
    }

    private fun render(content: PhotoContent) {
        val view = viewRef.get() ?: return
        cancelLoading()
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
                load(view, content)
            }
        }
    }

    private fun load(view: ImageView, content: PhotoContent.ToLoad) {
        val request = PhotoImageLoader.requestBuilder(view.context, content)
            .target(view)
            .listener(
                onSuccess = { _, result ->
                    val image = result.image
                    model.onPhotoLoaded(content.source, image.width, image.height, PhotoImageLoader.snapshotOf(image))
                },
                onError = { _, result ->
                    logger.error(result.throwable)
                    model.onPhotoLoadFailed(content.source)
                },
            )
            .build()
        loading = PhotoImageLoader.get(view.context, okHttpClient).enqueue(request)
    }

    /**
     * 読み込みを中止する。
     * 読み込みが終わっていても、Coil は view が再 attach されたときに同じリクエストをやり直すので、必ず呼ぶこと。
     */
    private fun cancelLoading() {
        loading?.dispose()
        loading = null
    }

    override fun dispose() {
        job.cancel()
        cancelLoading()
        viewRef.get()?.setImageDrawable(null)
        viewRef.clear()
        holder.dispose()
    }
}
