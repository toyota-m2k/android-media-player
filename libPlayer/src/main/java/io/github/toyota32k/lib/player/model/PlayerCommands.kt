/**
 * View版 UI 用のコマンド（android-binding）
 *
 * core 分割（:libPlayerCore）前は PlayerControllerModel / IPlaylistHandler / IChapterHandler のメンバーだったもの。
 * core を android-binding に依存させないため、:libPlayer の拡張プロパティとして提供する（パッケージは従来どおり）。
 * 利用側のソースでは、import の追加が必要になる場合がある。
 *   例: import io.github.toyota32k.lib.player.model.commandPlay
 *
 * 同じモデルに対しては、常に同じコマンドインスタンスを返す（UiObjectStore でキャッシュ）。
 * commandVolume のように、ハンドラを持たずに UI 間のイベントとして使うコマンドがあるため。
 */
@file:Suppress("unused")

package io.github.toyota32k.lib.player.model

import android.view.View
import io.github.toyota32k.binder.Binder
import io.github.toyota32k.binder.clickReleaseBinding
import io.github.toyota32k.binder.command.ICommand
import io.github.toyota32k.binder.command.IUnitCommand
import io.github.toyota32k.binder.command.LiteCommand
import io.github.toyota32k.binder.command.LiteUnitCommand
import io.github.toyota32k.binder.command.bindCommand
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * モデルごとに UI 用のオブジェクト（コマンドなど）を保持するストア
 * モデルが GC されたら、一緒に破棄される。
 * 値からモデルを強参照するとリークするため、コマンドはモデルを WeakReference で参照すること。
 */
internal object UiObjectStore {
    private val store = WeakHashMap<Any, MutableMap<String, Any>>()

    @Suppress("UNCHECKED_CAST")
    fun <O : Any, T : Any> get(owner: O, key: String, factory: (WeakReference<O>) -> T): T = synchronized(store) {
        store.getOrPut(owner) { mutableMapOf() }.getOrPut(key) { factory(WeakReference(owner)) } as T
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> getOrNull(owner: Any, key: String): T? = synchronized(store) {
        store[owner]?.get(key) as? T
    }

    fun put(owner: Any, key: String, value: Any) = synchronized(store) {
        store.getOrPut(owner) { mutableMapOf() }[key] = value
    }
}

private fun <O : Any> O.unitCommand(key: String, action: O.() -> Unit): LiteUnitCommand =
    UiObjectStore.get(this, key) { ref -> LiteUnitCommand { ref.get()?.action() } }

private fun <O : Any, T> O.paramCommand(key: String, action: O.(T) -> Unit): LiteCommand<T> =
    UiObjectStore.get(this, key) { ref -> LiteCommand<T> { ref.get()?.action(it) } }

// region PlayerControllerModel

/** ボリュームパネルの表示切り替え（ハンドラは UI 側でバインドする） */
val PlayerControllerModel.commandVolume: LiteUnitCommand
    get() = UiObjectStore.get(this, "commandVolume") { LiteUnitCommand() }
val PlayerControllerModel.commandChangeRange: LiteCommand<Boolean>
    get() = paramCommand("commandChangeRange") { next: Boolean -> changeRange(next) }
val PlayerControllerModel.commandPlay: LiteUnitCommand
    get() = unitCommand("commandPlay") { playerModel.play() }
val PlayerControllerModel.commandPause: LiteUnitCommand
    get() = unitCommand("commandPause") { playerModel.stop() }

val PlayerControllerModel.commandSeekLarge: LiteCommand<Boolean>
    get() = paramCommand("commandSeekLarge") { forward: Boolean -> seekRelative(forward, seekLarge) }
val PlayerControllerModel.commandSeekMedium: LiteCommand<Boolean>
    get() = paramCommand("commandSeekMedium") { forward: Boolean -> seekRelative(forward, seekMedium) }
val PlayerControllerModel.commandSeekSmall: LiteCommand<Boolean>
    get() = paramCommand("commandSeekSmall") { forward: Boolean -> seekRelative(forward, seekSmall) }

val PlayerControllerModel.commandStartFrameStepLarge: LiteCommand<Boolean>
    get() = paramCommand("commandStartFrameStepLarge") { forward: Boolean -> startFrameStepping(forward, seekLarge) }
val PlayerControllerModel.commandStartFrameStepMedium: LiteCommand<Boolean>
    get() = paramCommand("commandStartFrameStepMedium") { forward: Boolean -> startFrameStepping(forward, seekMedium) }
val PlayerControllerModel.commandStartFrameStepSmall: LiteCommand<Boolean>
    get() = paramCommand("commandStartFrameStepSmall") { forward: Boolean -> startFrameStepping(forward, seekSmall) }
val PlayerControllerModel.commandStopFrameStep: LiteUnitCommand
    get() = unitCommand("commandStopFrameStep") { stopFrameStepping() }

val PlayerControllerModel.commandFullscreen: LiteUnitCommand
    get() = unitCommand("commandFullscreen") { setWindowMode(PlayerControllerModel.WindowMode.FULLSCREEN) }
val PlayerControllerModel.commandPinP: LiteUnitCommand
    get() = unitCommand("commandPinP") { setWindowMode(PlayerControllerModel.WindowMode.PINP) }
val PlayerControllerModel.commandCollapse: LiteUnitCommand
    get() = unitCommand("commandCollapse") { setWindowMode(PlayerControllerModel.WindowMode.NORMAL) }
val PlayerControllerModel.commandSnapshot: LiteUnitCommand
    get() = unitCommand("commandSnapshot") { snapshot() }
val PlayerControllerModel.commandRotate: LiteCommand<Rotation>
    get() = paramCommand("commandRotate") { rotation: Rotation -> playerModel.rotate(rotation) }
val PlayerControllerModel.commandLockSlider: LiteUnitCommand
    get() = unitCommand("commandLockSlider") { toggleSliderLock() }

// endregion

// region IPlaylistHandler / IChapterHandler

val IPlaylistHandler.commandNext: IUnitCommand
    get() = unitCommand("commandNext") { next() }
val IPlaylistHandler.commandPrev: IUnitCommand
    get() = unitCommand("commandPrev") { previous() }

val IChapterHandler.commandNextChapter: IUnitCommand
    get() = unitCommand("commandNextChapter") { nextChapter() }
val IChapterHandler.commandPrevChapter: IUnitCommand
    get() = unitCommand("commandPrevChapter") { prevChapter() }

// endregion

// region RelativeSeek

/**
 * 相対シークのボタンをバインドする
 * repeatInterval > 0 のときは、ボタンを押している間コマ送りを続ける（離すと停止）。
 */
fun PlayerControllerModel.RelativeSeek.bind(binder: Binder, seekCommand: ICommand<Boolean>, startCommand: ICommand<Boolean>, stopCommand: IUnitCommand, backButton: View, forwardButton: View) {
    if (backwardRepeatInterval>0L) {
        binder.clickReleaseBinding(backButton) { start->
            if (start) {
                startCommand.invoke(false)
            } else {
                stopCommand.invoke()
            }
        }
    } else {
        binder.bindCommand(startCommand, backButton, false)
    }
    if (forwardRepeatInterval>0L) {
        binder.clickReleaseBinding(forwardButton) { start->
            if (start) {
                startCommand.invoke(true)
            } else {
                stopCommand.invoke()
            }
        }
    } else {
        binder.bindCommand(startCommand, forwardButton, true)
    }
}

// endregion
