package io.github.toyota32k.lib.player.compose

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.toyota32k.lib.player.model.PlayerControllerModel

/**
 * ミュートボタン + 音量スライダー（View版 VolumePanel の Compose 版）
 * - model.volume は 0f〜1f（ExoPlayer の volume と同じ）
 */
@Composable
fun VolumePanel(
    model: PlayerControllerModel,
    modifier: Modifier = Modifier,
    contentColor: Color = LocalContentColor.current,
) {
    val volume by model.volume.collectAsStateWithLifecycle()
    val mute by model.mute.collectAsStateWithLifecycle()
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PlayerIconButton(
            if (mute) PlayerIcons.VolumeMuted else PlayerIcons.Volume,
            stringResource(R.string.player_compose_desc_volume),
            tint = contentColor,
        ) {
            model.mute.value = !mute
        }
        Slider(
            value = volume.coerceIn(0f, 1f),
            onValueChange = { model.volume.value = it },
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f),
        )
    }
}
