package io.github.toyota32k.lib.player.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.toyota32k.lib.player.common.formatTime
import io.github.toyota32k.lib.player.model.PlayerControllerModel

/**
 * 再生位置カウンター + PlayerSlider + 範囲移動ボタン（View版 SliderPanel の Compose 版）
 *
 * ```
 *  00:12                                 01:23
 * [<] ----------------O------------------ [>]     ← [<][>] は範囲再生(rangePlayModel)中のみ
 * ```
 */
@Composable
fun SliderPanel(
    model: PlayerControllerModel,
    modifier: Modifier = Modifier,
    contentColor: Color = LocalContentColor.current,
    showChapterBar: Boolean = true,
    sliderColors: PlayerSliderColors = PlayerSliderDefaults.colors(),
    sliderDimensions: PlayerSliderDimensions = PlayerSliderDefaults.dimensions,
) {
    val playerModel = model.playerModel
    val counter by model.counterText.collectAsStateWithLifecycle("")
    val duration by playerModel.naturalDuration.collectAsStateWithLifecycle()
    val playRange by playerModel.playRange.collectAsStateWithLifecycle()
    val rangePlay by model.rangePlayModel.collectAsStateWithLifecycle()
    val hasPrev by model.hasPrevRange.collectAsStateWithLifecycle()
    val hasNext by model.hasNextRange.collectAsStateWithLifecycle()

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            val textStyle = MaterialTheme.typography.labelMedium
            Text(counter, color = contentColor, style = textStyle, modifier = Modifier.padding(start = sliderDimensions.railMarginStart))
            Spacer(Modifier.weight(1f))
            Text(
                formatTime(playRange?.end?.takeIf { it > 0 } ?: duration, duration),
                color = contentColor, style = textStyle,
                modifier = Modifier.padding(end = sliderDimensions.railMarginEnd)
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (rangePlay != null) {
                PlayerIconButton(PlayerIcons.PrevRange, stringResource(R.string.player_compose_desc_prev_range), enabled = hasPrev, tint = contentColor) {
                    model.changeRange(false)
                }
            }
            PlayerSlider(
                model,
                modifier = Modifier.weight(1f),
                showChapterBar = showChapterBar,
                colors = sliderColors,
                dimensions = sliderDimensions
            )
            if (rangePlay != null) {
                PlayerIconButton(PlayerIcons.NextRange, stringResource(R.string.player_compose_desc_next_range), enabled = hasNext, tint = contentColor) {
                    model.changeRange(true)
                }
            }
        }
    }
}

/**
 * プレーヤーのボタン（View版 ImageButton 40dp 相当）
 */
@Composable
internal fun PlayerIconButton(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = LocalContentColor.current,
    size: Dp = 40.dp,
    iconModifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = modifier.size(size), enabled = enabled) {
        Icon(
            icon, contentDescription,
            modifier = iconModifier,
            tint = if (enabled) tint else tint.copy(alpha = 0.38f)
        )
    }
}
