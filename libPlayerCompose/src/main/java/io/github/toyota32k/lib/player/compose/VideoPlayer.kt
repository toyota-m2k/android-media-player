package io.github.toyota32k.lib.player.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.toyota32k.lib.player.model.PlayerControllerModel
import io.github.toyota32k.utils.gesture.Direction

/**
 * プレーヤー画面 + コントロールパネル（View版 VideoPlayerView の Compose 版）
 *
 * - PlayerHost の下端に ControlPanel を重ねる（model.showControlPanel で表示切替）
 * - ControlPanel の音量ボタンで VolumePanel を表示し、パネル外のタップで閉じる
 * - タップ・ダブルタップ・長押し・フリックの引数は PlayerHost に渡す（意味は PlayerHost を参照）
 */
@Composable
fun VideoPlayer(
    model: PlayerControllerModel,
    modifier: Modifier = Modifier,
    zoomState: PlayerZoomState = rememberPlayerZoomState(),
    playerBackground: Color = Color.Black,
    panelBackground: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0x50 / 255f),
    panelContentColor: Color = MaterialTheme.colorScheme.onSurface,
    showChapterBar: Boolean = true,
    sliderColors: PlayerSliderColors = PlayerSliderDefaults.colors(),
    sliderDimensions: PlayerSliderDimensions = PlayerSliderDefaults.dimensions,
    onTap: ((androidx.compose.ui.geometry.Offset) -> Unit)? = null,
    onDoubleTap: ((androidx.compose.ui.geometry.Offset) -> Unit)? = null,
    onLongPress: ((androidx.compose.ui.geometry.Offset) -> Unit)? = null,
    onFlickVertical: ((Direction) -> Unit)? = null,
    onFlickHorizontal: ((Direction) -> Unit)? = null,
    flickThresholds: PlayerFlickThresholds = PlayerFlickDefaults.thresholds,
) {
    val showControlPanel by model.showControlPanel.collectAsStateWithLifecycle()
    val currentSource by model.playerModel.currentSource.collectAsStateWithLifecycle()
    var showVolumePanel by rememberSaveable { mutableStateOf(false) }
    // 写真に切り替わったら音量パネルは閉じる
    LaunchedEffect(currentSource) {
        if (currentSource?.isPhoto == true) showVolumePanel = false
    }

    Box(modifier) {
        PlayerHost(
            model,
            modifier = Modifier.fillMaxSize(),
            zoomState = zoomState,
            background = playerBackground,
            onTap = onTap,
            onDoubleTap = onDoubleTap,
            onLongPress = onLongPress,
            onFlickVertical = onFlickVertical,
            onFlickHorizontal = onFlickHorizontal,
            flickThresholds = flickThresholds,
        )
        if (showVolumePanel) {
            // ガード：パネル外のタップで閉じる
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        showVolumePanel = false
                    }
            )
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            if (showVolumePanel) {
                CompositionLocalProvider(LocalContentColor provides panelContentColor) {
                    VolumePanel(model, Modifier.background(panelBackground))
                }
            }
            if (showControlPanel) {
                ControlPanel(
                    model,
                    background = panelBackground,
                    contentColor = panelContentColor,
                    showChapterBar = showChapterBar,
                    sliderColors = sliderColors,
                    sliderDimensions = sliderDimensions,
                    onVolumeClick = {
                        if (model.playerModel.currentSource.value?.isPhoto != true) {
                            showVolumePanel = true
                        }
                    }
                )
            }
        }
    }
}
