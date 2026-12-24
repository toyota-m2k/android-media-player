package io.github.toyota32k.lib.player.model

import io.github.toyota32k.utils.android.RefBitmap
import java.io.File

/**
 * IPhotoLoader#loadBitmap の戻り値のインターフェース
 */
interface IBitmapInfo {
    /**
     * ロードしたビットマップ
     * このフィールドがnullなら、UI 側の既定のローダー（Coil）で IMediaSource#uri から読み込む。
     */
    val bitmap: RefBitmap?

    /**
     * Errorとして扱うかどうか
     */
    val error: Boolean
}

/**
 * IBitmapInfo の実装クラス
 */
class BitmapInfo private constructor(override val bitmap: RefBitmap?, override val error:Boolean=false) : IBitmapInfo {
    companion object {
        /**
         * UI 側の既定のローダー（Coil）に読み込みを任せる。
         * キャッシュは使わず毎回読み込むので、同じ uri のまま画像の内容が変わっても、古い画像が表示されることはない。
         */
        val useDefaultLoader: IBitmapInfo by lazy { BitmapInfo(null) }

        /**
         * エラー用 BitmapInfo（画面上に "ERROR" を表示する
         * エラー表示を行わないばあいは、IBitmapInfo として null を返す。
         */
        val asError: IBitmapInfo by lazy { BitmapInfo(null,true) }

        /**
         * 自力でロードしたビットマップをセット
         */
        fun withBitmap(bitmap: RefBitmap): IBitmapInfo = BitmapInfo(bitmap)

        // region 旧名（Glide を使っていた頃の API）。キャッシュを使わなくなったので、引数は無視する。

        @Deprecated("Glide is no longer used.", ReplaceWith("useDefaultLoader"))
        val useGlide: IBitmapInfo get() = useDefaultLoader

        @Suppress("unused", "UNUSED_PARAMETER")
        @Deprecated("Glide is no longer used. The hint is ignored.", ReplaceWith("useDefaultLoader"))
        fun useGlideWithCustomHint(cacheHint: Any?): IBitmapInfo = useDefaultLoader

        @Suppress("unused", "UNUSED_PARAMETER")
        @Deprecated("Glide is no longer used. The file is ignored.", ReplaceWith("useDefaultLoader"))
        fun useGlide(file: File): IBitmapInfo = useDefaultLoader

        @Suppress("unused", "UNUSED_PARAMETER")
        @Deprecated("Glide is no longer used. The uri is ignored.", ReplaceWith("useDefaultLoader"))
        fun useGlide(uri: String): IBitmapInfo = useDefaultLoader

        // endregion
    }
}
