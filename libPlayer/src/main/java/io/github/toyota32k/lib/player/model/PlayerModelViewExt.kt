/**
 * View版 UI 用の IPlayerModel 拡張
 *
 * core 分割（:libPlayerCore）前は IPlayerModel のメンバーだったもの。
 * core を View に依存させないため、:libPlayer の拡張関数として提供する（パッケージは従来どおり）。
 * 利用側のソースでは、import の追加が必要になる場合がある。
 *   例: import io.github.toyota32k.lib.player.model.associatePlayerView
 */
@file:Suppress("unused")

package io.github.toyota32k.lib.player.model

import android.widget.ImageView
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerNotificationManager
import androidx.media3.ui.PlayerView
import io.github.toyota32k.lib.player.view.PhotoViewRenderer
import io.github.toyota32k.utils.IDisposable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import okhttp3.OkHttpClient

/**
 * PlayerView に（現在の）Player を関連付ける
 */
fun IPlayerModel.associatePlayerView(playerView: PlayerView) {
    val player = exoPlayer.value
    if (player != null) {
        playerView.player = player
    } else {
        BasicPlayerModel.logger.error("no exoPlayer now")
    }
}

/**
 * PlayerView から Player を切り離す
 */
fun IPlayerModel.dissociatePlayerView(playerView: PlayerView) {
    playerView.player = null
}

/**
 * バックグラウンド再生（PlayerNotificationManager）対応用
 * killPlayer() / revivePlayer() で Player が作り直されても、manager に追従させる。
 */
@OptIn(UnstableApi::class)
fun IPlayerModel.associateNotificationManager(manager: PlayerNotificationManager) {
    UiObjectStore.getOrNull<Job>(this, "notificationManagerJob")?.cancel()
    val job = exoPlayer.onEach { manager.setPlayer(it) }.launchIn(scope)
    UiObjectStore.put(this, "notificationManagerJob", job)
}

/**
 * 写真ビューア用の ImageView を関連付ける
 * photoContent を購読して ImageView に描画する。不要になったら、戻り値を dispose すること。
 * @param okHttpClient  サーバー上の写真の読み込みに使う OkHttpClient（PlayerControllerModel#okHttpClient）
 */
@JvmOverloads
fun IPlayerModel.attachPhotoView(photoView: ImageView, okHttpClient: OkHttpClient? = null): IDisposable {
    return PhotoViewRenderer(this, photoView, okHttpClient)
}
