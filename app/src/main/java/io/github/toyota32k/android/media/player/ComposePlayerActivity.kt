package io.github.toyota32k.android.media.player

import android.app.Application
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.toyota32k.lib.player.compose.VideoPlayer
import io.github.toyota32k.lib.player.compose.rememberPlayerZoomState
import io.github.toyota32k.lib.player.model.PlayerControllerModel
import io.github.toyota32k.lib.player.model.IMediaSourceWithChapter
import io.github.toyota32k.lib.player.model.Range
import io.github.toyota32k.lib.player.model.RangedPlayModel
import io.github.toyota32k.lib.player.model.chapter.MutableChapterList
import io.github.toyota32k.lib.player.model.skipChapter
import java.util.concurrent.atomic.AtomicLong
import io.github.toyota32k.logger.UtLogConfig
import io.github.toyota32k.utils.UtLib
import io.github.toyota32k.utils.android.RefBitmap
import io.github.toyota32k.utils.android.RefBitmapFlow

/**
 * Compose 版プレーヤー (libPlayerCompose) のサンプル。
 * View 版のサンプル (MainActivity) と同じ PlayerControllerModel を、Compose の UI で操作する。
 */
class ComposePlayerActivity : ComponentActivity() {
    class ComposePlayerViewModel(application: Application) : AndroidViewModel(application) {
        val snapshot = RefBitmapFlow(null)

        val playerControllerModel = PlayerControllerModel.Builder(application, viewModelScope)
            .supportChapter()
            .supportSnapshot(this::onSnapshot)
            .enableRotateLeft()
            .enableRotateRight()
            .enableSeekSmall(0, 0)
            .enableSeekMedium(1000, 3000)
            .enableSeekLarge(5000, 10000)
            .enableSliderLock(true)
            .counterInMs()
            .enablePhotoViewer()
            .supportMagnifySlider(::magnify)
            .enableVolumeController(true)
            .build()
        val playerModel get() = playerControllerModel.playerModel

        /**
         * チャプター付きのソース（スライダーのチャプター描画の確認用）
         */
        class ChapterFileSource(val fileUri: Uri, override val type: String, val chapterList: MutableChapterList) : IMediaSourceWithChapter {
            override val id: String get() = uri
            override val uri: String get() = fileUri.toString()
            override val name: String get() = fileUri.lastPathSegment ?: "noname"
            override val trimming: Range = Range.empty
            override val startPosition = AtomicLong(0)
            override suspend fun getChapterList() = chapterList
        }
        private var chapterList = MutableChapterList()

        fun setSource(uri: Uri) {
            val type = getApplication<Application>().contentResolver.getType(uri)
            chapterList = MutableChapterList()
            playerModel.setSource(ChapterFileSource(uri, when { type == "image/gif" -> "gif"; type?.startsWith("image") == true -> "png"; else -> "mp4" }, chapterList))
        }

        /** 現在位置にチャプターを追加 */
        fun addChapter() {
            chapterList.addChapter(playerModel.currentPosition, "", null)
        }
        /** 現在位置を含むチャプターのスキップ（無効化）を切り替え */
        fun toggleSkip() {
            val chapter = chapterList.getChapterAround(playerModel.currentPosition) ?: return
            chapterList.skipChapter(chapter, !chapter.skip)
        }

        /** 拡大スライダー：範囲再生のオン／オフを切り替える（サンプルなので固定幅） */
        @Suppress("RedundantSuspendModifier")
        private suspend fun magnify(current: RangedPlayModel?, duration: Long): RangedPlayModel? {
            if (current != null) return null
            val span = (duration / 2).coerceAtLeast(60_000L)
            return if (span < duration) RangedPlayModel(duration, span, 60_000L) else null
        }

        private fun onSnapshot(pos: Long, bitmap: RefBitmap) {
            snapshot.value = bitmap
        }

        override fun onCleared() {
            super.onCleared()
            snapshot.dispose()
            playerControllerModel.close()
        }
    }

    private val viewModel by viewModels<ComposePlayerViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        UtLogConfig.logLevel = Log.DEBUG
        UtLib.initialize(applicationContext)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ComposePlayerScreen(viewModel, onRecreate = { recreate() })
                }
            }
        }
    }
}

@Composable
private fun ComposePlayerScreen(vm: ComposePlayerActivity.ComposePlayerViewModel, onRecreate: () -> Unit) {
    val model = vm.playerControllerModel
    val zoomState = rememberPlayerZoomState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.setSource(uri)
    }

    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        VideoPlayer(
            model = model,
            zoomState = zoomState,
            modifier = Modifier.weight(1f),
            onTap = { vm.playerModel.togglePlay() },
            onDoubleTap = { zoomState.reset() },
            onLongPress = { picker.launch(arrayOf("video/*", "image/*")) },
        )
        // サンプル用の操作（プレーヤーの操作は VideoPlayer の ControlPanel で行う）
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { picker.launch(arrayOf("video/*", "image/*")) }) { Text("Open") }
            Button(onClick = { vm.addChapter() }) { Text("Add Chapter") }
            Button(onClick = { vm.toggleSkip() }) { Text("Toggle Skip") }
            Button(onClick = onRecreate) { Text("Recreate") }
        }
    }

    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val bitmap = snapshot?.bitmapOrNull
    if (bitmap != null) {
        AlertDialog(
            onDismissRequest = { vm.snapshot.value = null },
            confirmButton = { TextButton(onClick = { vm.snapshot.value = null }) { Text("Close") } },
            title = { Text("Snapshot ${bitmap.width}x${bitmap.height}") },
            text = { Image(bitmap = bitmap.asImageBitmap(), contentDescription = null) },
        )
    }
}
