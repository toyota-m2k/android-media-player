package io.github.toyota32k.lib.player.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.toyota32k.lib.player.model.IChapterHandler
import io.github.toyota32k.lib.player.model.IPlaylistHandler
import io.github.toyota32k.lib.player.model.PlayerControllerModel
import io.github.toyota32k.lib.player.model.RangedPlayModel
import io.github.toyota32k.lib.player.model.Rotation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * プレーヤーのコントロールパネル（View版 ControlPanel の Compose 版）
 *
 * ボタン列（幅が足りなければ縮小：View版の Viewbox 相当）+ SliderPanel。
 * 各ボタンの表示／有効状態は View版と同じ条件で PlayerControllerModel から決まる。
 *
 * @param onVolumeClick 音量ボタンが押されたとき（VideoPlayer は VolumePanel を表示する）。null なら mute をトグルする。
 */
@Composable
fun ControlPanel(
    model: PlayerControllerModel,
    modifier: Modifier = Modifier,
    background: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0x50 / 255f),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    buttonSize: Dp = 40.dp,
    showChapterBar: Boolean = true,
    sliderColors: PlayerSliderColors = PlayerSliderDefaults.colors(),
    sliderDimensions: PlayerSliderDimensions = PlayerSliderDefaults.dimensions,
    onVolumeClick: (() -> Unit)? = null,
) {
    val playerModel = model.playerModel
    val chapterHandler = playerModel as? IChapterHandler
    val playlistHandler = playerModel as? IPlaylistHandler
    val scope = rememberCoroutineScope()

    val isPlaying by playerModel.isPlaying.collectAsStateWithLifecycle()
    val isReady by playerModel.isReady.collectAsStateWithLifecycle()
    val isPhoto by playerModel.isCurrentSourcePhoto.collectAsStateWithLifecycle()
    val photoOption by playerModel.photoViewerOption.collectAsStateWithLifecycle()
    val windowMode by model.windowMode.collectAsStateWithLifecycle()
    val mute by model.mute.collectAsStateWithLifecycle()
    val locked by model.lockSlider.collectAsStateWithLifecycle(false)
    val takingSnapshot by model.takingSnapshot.collectAsStateWithLifecycle()
    val permitSnapshot by model.permitSnapshot.collectAsStateWithLifecycle()
    val permitPinP by model.permitPinP.collectAsStateWithLifecycle()
    val duration by playerModel.naturalDuration.collectAsStateWithLifecycle()
    val hasPrevVideo by (playlistHandler?.hasPrevious ?: FALSE).collectAsStateWithLifecycle()
    val hasNextVideo by (playlistHandler?.hasNext ?: FALSE).collectAsStateWithLifecycle()

    val readyVideo = isReady && !isPhoto
    val showPlayPause = !isPhoto || photoOption.isSlideShowEnabled

    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Column(
            modifier
                .fillMaxWidth()
                .background(background)
                .padding(contentPadding)
        ) {
            ScaleDownToFitWidth(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    @Composable
                    fun button(icon: ImageVector, descId: Int, enabled: Boolean = true, mirror: Boolean = false, onClick: () -> Unit) {
                        PlayerIconButton(
                            icon, stringResource(descId), enabled = enabled, size = buttonSize,
                            iconModifier = if (mirror) Modifier.graphicsLayer(scaleX = -1f) else Modifier,
                            onClick = onClick
                        )
                    }

                    // ボタンの並びは View版（v2_control_panel.xml）と同じ
                    if (showPlayPause) {
                        if (isPlaying) {
                            button(PlayerIcons.Pause, R.string.player_compose_desc_pause) { playerModel.stop() }
                        } else {
                            button(PlayerIcons.Play, R.string.player_compose_desc_play, isReady) { playerModel.play() }
                        }
                    }
                    if (!isPhoto) {
                        // S, M, L の順に [後退][前進]
                        listOf(model.seekSmall to PlayerIcons.SeekForwardS, model.seekMedium to PlayerIcons.SeekForwardM, model.seekLarge to PlayerIcons.SeekForwardL)
                            .forEach { (s, icon) ->
                                if (s != null) {
                                    SeekButton(model, s, forward = false, icon = icon, enabled = readyVideo, size = buttonSize)
                                    SeekButton(model, s, forward = true, icon = icon, enabled = readyVideo, size = buttonSize)
                                }
                            }
                    }
                    if (chapterHandler != null && !isPhoto) {
                        button(PlayerIcons.PrevChapter, R.string.player_compose_desc_prev_chapter, readyVideo) { chapterHandler.prevChapter() }
                        button(PlayerIcons.NextChapter, R.string.player_compose_desc_next_chapter, readyVideo) { chapterHandler.nextChapter() }
                    }
                    if (playlistHandler != null && model.showNextPreviousButton) {
                        button(PlayerIcons.Prev, R.string.player_compose_desc_prev_video, hasPrevVideo) { playlistHandler.previous() }
                        button(PlayerIcons.Next, R.string.player_compose_desc_next_video, hasNextVideo) { playlistHandler.next() }
                    }
                    if (model.enableVolumeController && !isPhoto) {
                        button(if (mute) PlayerIcons.VolumeMuted else PlayerIcons.Volume, R.string.player_compose_desc_volume, readyVideo) {
                            if (onVolumeClick != null) onVolumeClick() else model.mute.value = !mute
                        }
                    }
                    if (model.snapshotHandler != null) {
                        SnapshotButton(model, enabled = isReady && !takingSnapshot && permitSnapshot, size = buttonSize)
                    }
                    if (model.enableRotateLeft) {
                        button(PlayerIcons.RotateLeft, R.string.player_compose_desc_rotate_left, isReady) { playerModel.rotate(Rotation.LEFT) }
                    }
                    if (model.enableRotateRight) {
                        button(PlayerIcons.RotateRight, R.string.player_compose_desc_rotate_right, isReady) { playerModel.rotate(Rotation.RIGHT) }
                    }
                    if (model.enableSliderLock && !isPhoto) {
                        if (locked) {
                            button(PlayerIcons.Locked, R.string.player_compose_desc_unlock_slider, readyVideo) { model.toggleSliderLock() }
                        } else {
                            button(PlayerIcons.Unlocked, R.string.player_compose_desc_lock_slider, readyVideo) { model.toggleSliderLock() }
                        }
                    }
                    val magnify = model.magnifySliderHandler
                    if (magnify != null && !isPhoto) {
                        button(PlayerIcons.Magnifier, R.string.player_compose_desc_magnify, duration > RangedPlayModel.MIN_DURATION) {
                            val d = playerModel.naturalDuration.value
                            if (playerModel.isCurrentSourcePhoto.value || d < RangedPlayModel.MIN_DURATION) return@button
                            scope.launch {
                                val before = model.rangePlayModel.value
                                val after = magnify(before, d)
                                if (before != after) {
                                    model.setRangePlayModel(after)
                                }
                            }
                        }
                    }
                    if (model.supportPinP) {
                        button(PlayerIcons.Pinp, R.string.player_compose_desc_pinp, isReady && permitPinP) { model.setWindowMode(PlayerControllerModel.WindowMode.PINP) }
                    }
                    if (model.supportFullscreen && windowMode != PlayerControllerModel.WindowMode.FULLSCREEN) {
                        button(PlayerIcons.Fullscreen, R.string.player_compose_desc_fullscreen, isReady) { model.setWindowMode(PlayerControllerModel.WindowMode.FULLSCREEN) }
                    }
                    if (model.supportFullscreen && windowMode != PlayerControllerModel.WindowMode.NORMAL) {
                        button(PlayerIcons.Collapse, R.string.player_compose_desc_collapse) { model.setWindowMode(PlayerControllerModel.WindowMode.NORMAL) }
                    }
                }
            }
            if (!isPhoto) {
                SliderPanel(
                    model,
                    contentColor = contentColor,
                    showChapterBar = showChapterBar,
                    sliderColors = sliderColors,
                    sliderDimensions = sliderDimensions
                )
            }
        }
    }
}

private val FALSE: StateFlow<Boolean> = MutableStateFlow(false)


/**
 * 相対シークボタン
 * - repeatInterval > 0 のときは、押している間コマ送りを続ける（離すと停止）
 * - それ以外はクリックで1回シーク
 * 後退ボタンは、前進アイコンを左右反転して使う（View版の rotationY=180 と同じ）。
 */
@Composable
private fun SeekButton(
    model: PlayerControllerModel,
    seek: PlayerControllerModel.RelativeSeek,
    forward: Boolean,
    icon: ImageVector,
    enabled: Boolean,
    size: Dp,
) {
    val desc = stringResource(if (forward) R.string.player_compose_desc_seek_forward else R.string.player_compose_desc_seek_back)
    val repeat = (if (forward) seek.forwardRepeatInterval else seek.backwardRepeatInterval) > 0L
    val tint = LocalContentColor.current.let { if (enabled) it else it.copy(alpha = 0.38f) }
    val iconModifier = if (forward) Modifier else Modifier.graphicsLayer(scaleX = -1f)
    if (!repeat) {
        PlayerIconButton(icon, desc, enabled = enabled, size = size, iconModifier = iconModifier) {
            model.seekRelative(forward, seek)
        }
        return
    }
    Box(
        Modifier
            .size(size)
            .semantics {
                contentDescription = desc
                role = Role.Button
                if (enabled) onClick { model.seekRelative(forward, seek); true }
            }
            .pointerInput(enabled, seek, forward) {
                if (!enabled) return@pointerInput
                detectTapGestures(onPress = {
                    model.startFrameStepping(forward, seek)
                    try {
                        tryAwaitRelease()
                    } finally {
                        model.stopFrameStepping()
                    }
                })
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, modifier = iconModifier, tint = tint)
    }
}

/**
 * スナップショットボタン
 * snapshotSourceSelectable のときは、長押しでスナップショットの取得方法を選択するメニューを出す。
 */
@Composable
private fun SnapshotButton(model: PlayerControllerModel, enabled: Boolean, size: Dp) {
    var menu by remember { mutableStateOf(false) }
    val tint = LocalContentColor.current.let { if (enabled) it else it.copy(alpha = 0.38f) }
    Box(
        Modifier
            .size(size)
            .combinedClickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = null,
                interactionSource = null,
                indication = ripple(bounded = false, radius = size / 2),
                onLongClick = if (model.snapshotSourceSelectable) ({ menu = true }) else null,
                onClick = { model.snapshot() },
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(PlayerIcons.Camera, stringResource(R.string.player_compose_desc_snapshot), tint = tint)
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            for (source in PlayerControllerModel.SnapshotSource.entries) {
                DropdownMenuItem(
                    text = { Text(stringResource(source.resId)) },
                    onClick = {
                        menu = false
                        model.snapshotSource = source
                        model.snapshot()
                    }
                )
            }
        }
    }
}

/**
 * 子要素を幅無制限で測り、親の幅に収まらなければ縮小して中央に置く（View版 Viewbox 相当）
 */
@Composable
private fun ScaleDownToFitWidth(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val placeable = measurables.first().measure(Constraints(maxHeight = constraints.maxHeight))
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width
        val scale = if (placeable.width > maxWidth && placeable.width > 0) maxWidth.toFloat() / placeable.width else 1f
        val width = if (constraints.hasBoundedWidth) maxWidth else placeable.width
        val height = (placeable.height * scale).toInt().coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            val x = (width - placeable.width) / 2
            val y = (height - placeable.height) / 2
            placeable.placeWithLayer(x, y) {
                scaleX = scale
                scaleY = scale
            }
        }
    }
}

