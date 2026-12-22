package io.github.toyota32k.lib.player.model

import io.github.toyota32k.utils.android.RefBitmap

/**
 * 写真ビューアで表示すべき内容
 *
 * IPlayerModel#photoContent で公開され、UI（View版: ImageView、Compose版: Image）がこれを購読して描画する。
 *
 * Bitmap の参照カウントについて:
 * Decoded#bitmap はモデル（shownBitmap）が参照を保持している。モデルは次の写真に切り替えるときに参照を解放するため、
 * UI はこの Bitmap を表示している間、自分でも参照を保持（RefBitmapHolder などで addRef）すること。
 * そうしないと、UI が古い Bitmap を描画している途中で recycle される可能性がある。
 */
sealed interface PhotoContent {
    /**
     * 表示する写真がない（動画再生中、または写真がまだ読み込まれていない）
     */
    data object None : PhotoContent

    /**
     * IPhotoLoader が Bitmap を返した。UI は、この Bitmap をそのまま表示する。
     */
    class Decoded(val source: IMediaSource, val bitmap: RefBitmap) : PhotoContent

    /**
     * IPhotoLoader が Bitmap を返さなかった（BitmapInfo.useGlide など）。
     * UI 側の既定のローダー（View版は Glide）で source.uri から読み込み、
     * 結果を IPlayerModel#onPhotoLoaded / onPhotoLoadFailed で通知すること。
     *
     * @param sizeOption    読み込むサイズの指定（FitToImageView は描画先のサイズを使う）
     * @param cacheHint     IBitmapInfo#cacheHint（キャッシュのキーに使う。null なら指定しない）
     */
    class ToLoad(val source: IMediaSource, val sizeOption: PhotoSizeOption, val cacheHint: Any?) : PhotoContent
}
