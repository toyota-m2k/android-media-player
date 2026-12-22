package io.github.toyota32k.android.media.player

import android.app.Application
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import io.github.toyota32k.lib.player.compose.CapturablePlayerSurface
import io.github.toyota32k.lib.player.compose.rememberPlayerSurfaceCapturer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * フェーズ0スパイク:
 *  - Compose コンパイラプラグイン / media3-ui-compose が AGP 9.5.3 (KGP 2.2.10) 環境で動くか
 *  - ContentFrame (公式) と CapturablePlayerSurface (自前 SurfaceView) の比較
 *  - 自前 SurfaceView からの PixelCopy スナップショット
 *  - 構成変更 (画面回転) をまたいだ再生継続 (Player は ViewModel が保持)
 *
 * adb からの起動例:
 *   adb shell am start -n io.github.toyota32k.android.media.player/.ComposeSpikeActivity --es url <動画URL>
 */
class ComposeSpikeActivity : ComponentActivity() {
    class SpikeViewModel(application: Application) : AndroidViewModel(application) {
        val player: ExoPlayer = ExoPlayer.Builder(application).build()
        val useCapturable = MutableStateFlow(true)
        val snapshot = MutableStateFlow<Bitmap?>(null)
        var sourceSet = false

        fun setSource(uri: String) {
            sourceSet = true
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.play()
        }

        override fun onCleared() {
            player.release()
        }
    }

    private val viewModel: SpikeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i(TAG, "onCreate: restored=${savedInstanceState != null} position=${viewModel.player.currentPosition} playing=${viewModel.player.isPlaying}")
        if (!viewModel.sourceSet) {
            viewModel.setSource(intent.getStringExtra("url") ?: DEFAULT_URL)
        }
        setContent {
            MaterialTheme {
                SpikeScreen(viewModel, onToggleOrientation = ::toggleOrientation)
            }
        }
    }

    /**
     * 構成変更 (回転) と同じく Activity を再生成する。
     * Android 16 以降の大画面端末では requestedOrientation が無視されるため、回転の代わりに recreate() で確認する。
     */
    private fun toggleOrientation() {
        Log.i(TAG, "recreate: position=${viewModel.player.currentPosition} playing=${viewModel.player.isPlaying}")
        recreate()
    }

    companion object {
        const val TAG = "ComposeSpike"
        // media3 のデモアプリで使われている公開テスト動画
        const val DEFAULT_URL = "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4"
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun SpikeScreen(vm: ComposeSpikeActivity.SpikeViewModel, onToggleOrientation: () -> Unit) {
    val useCapturable by vm.useCapturable.collectAsStateWithLifecycle()
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val capturer = rememberPlayerSurfaceCapturer()
    val playPause = rememberPlayPauseButtonState(vm.player)
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.setSource(uri.toString())
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        FlowRow(
            Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = playPause::onClick, enabled = playPause.isEnabled) {
                Text(if (playPause.showPlay) "Play" else "Pause")
            }
            Button(onClick = { vm.useCapturable.value = !useCapturable }) {
                Text(if (useCapturable) "Surface: Capturable" else "Surface: ContentFrame")
            }
            Button(
                enabled = useCapturable,
                onClick = {
                    scope.launch {
                        val bmp = capturer.capture()
                        Log.i(ComposeSpikeActivity.TAG, "snapshot: ${bmp?.let { "${it.width}x${it.height}" } ?: "null"}")
                        vm.snapshot.value = bmp
                    }
                },
            ) { Text("Snapshot") }
            Button(onClick = onToggleOrientation) { Text("Recreate") }
            Button(onClick = { picker.launch(arrayOf("video/*")) }) { Text("Open") }
        }
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black)) {
            if (useCapturable) {
                CapturablePlayerSurface(vm.player, capturer, Modifier.fillMaxSize())
            } else {
                ContentFrame(player = vm.player, modifier = Modifier.fillMaxSize())
            }
            snapshot?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = "snapshot",
                    modifier = Modifier.padding(8.dp).size(160.dp).background(Color.DarkGray),
                )
            }
        }
    }
}
