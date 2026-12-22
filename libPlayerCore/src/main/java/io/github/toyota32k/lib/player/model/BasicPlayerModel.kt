package io.github.toyota32k.lib.player.model

import android.app.Application
import android.content.Context
import android.util.Size
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import io.github.toyota32k.lib.player.TpLib
import io.github.toyota32k.lib.player.common.formatTimeMs
import io.github.toyota32k.logger.UtLog
import io.github.toyota32k.utils.FlowableEvent
import io.github.toyota32k.utils.IUtPropOwner
import io.github.toyota32k.utils.UtManualIncarnateResetableValue
import io.github.toyota32k.utils.android.RefBitmap
import io.github.toyota32k.utils.android.RefBitmapFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(UnstableApi::class)
open class BasicPlayerModel(
    context: Context,
    coroutineScope: CoroutineScope,
    initialAutoPlay:Boolean,
    override val continuousPlay:Boolean,
    private val customPhotoLoader: IPhotoLoader?,
    photoViewerOption: PhotoViewerOption = PhotoViewerOption.DISABLED,
    /**
     * 自己署名サーバや独自プロキシなど、ExoPlayer の既定 (HttpsURLConnection ベース) と異なる
     * トラスト設定や HTTP クライアントを使いたいときにアプリから差し替える。null なら
     * `DefaultDataSource.Factory(context)` を使う (=従来挙動)。
     */
    dataSourceFactory: DataSource.Factory? = null,
) : IPlayerModel, IUtPropOwner {
    companion object {
        val logger by lazy { UtLog("PM", TpLib.logger) }
    }

    override val photoViewerOption = MutableStateFlow<PhotoViewerOption>(photoViewerOption)
    override fun setPhotoViewerOption(option:PhotoViewerOption) {
        val src = currentSource.value
        stopSlideShow()
        photoViewerOption.value = option
        if (src!=null) {
            startSlideShow(src)
        }
    }

    // region Properties / Status
    private var autoPlay:Boolean = initialAutoPlay

    final override val context: Application = context.applicationContext as Application           // ApplicationContextならViewModelが持っていても大丈夫だと思う。

    /**
     * エラーメッセージ
     */
    final override val errorMessage: StateFlow<String?> = MutableStateFlow(null)

    enum class PlayerState {
        None,       // 初期状態
        Loading,
        Ready,
        Error,
    }
    protected val state: StateFlow<PlayerState> = MutableStateFlow(PlayerState.None)
    protected val ended = MutableStateFlow(false)                   // 次回再生開始時に先頭に戻すため、最後まで再生したことを覚えておくフラグ
    private val watchPositionEvent = FlowableEvent(initial = false, autoReset = false)    // スライダー位置監視を止めたり、再開したりするためのイベント

    // ExoPlayerのリスナー
    private val listener =  PlayerListener()

    /**
     * ExoPlayer のインスタンス（UI が購読して Player を関連付ける）
     * resetablePlayer の onIncarnate（コンストラクタ内で呼ばれる）から設定するため、resetablePlayer より前に宣言すること。
     */
    final override val exoPlayer: StateFlow<ExoPlayer?> = MutableStateFlow(null)

    // Volume Control
    final override val volume = MutableStateFlow(1f)
    final override val mute = MutableStateFlow(false)

    /**
     * メディア取得用 DataSource.Factory。アプリから渡された factory を優先し、
     * なければ ExoPlayer 既定 (`DefaultDataSource.Factory(context)`) を使う。
     */
    private val effectiveDataSourceFactory: DataSource.Factory =
        dataSourceFactory ?: DefaultDataSource.Factory(context)

//    private val resetables = ManualResetables()
    private val resetablePlayer = UtManualIncarnateResetableValue(
        onIncarnate = {
            // ExoPlayer 内部が MediaItem から MediaSource を作るパス用にも
            // DataSource.Factory を差し込んでおく (setMediaItem 系を使った場合のため)。
            val mediaSourceFactory = DefaultMediaSourceFactory(context)
                .setDataSourceFactory(effectiveDataSourceFactory)
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(mediaSourceFactory)
                .build().apply {
                    addListener(listener)
                    this@BasicPlayerModel.volume.value = this.volume
                    this@BasicPlayerModel.mute.value = false
                    this@BasicPlayerModel.exoPlayer.mutable.value = this
                }
        },
        onReset = { player->
            // UI（PlayerView/PlayerNotificationManager など）が player を手放せるよう、release前に null を通知する
            exoPlayer.mutable.value = null
            player.removeListener(listener)
            player.release()
        }
    )


    final override val scope = CoroutineScope( coroutineScope.coroutineContext + SupervisorJob() )
    private val isVideoPlaying = MutableStateFlow(false)
    private val isPhotoPlaying = MutableStateFlow(false)
    final override val isPlaying: StateFlow<Boolean> = combine(isVideoPlaying, isPhotoPlaying) { v, p -> v || p }.stateIn(scope, SharingStarted.Eagerly, false)
    final override val isLoading = state.map { it == PlayerState.Loading }.stateIn(scope, SharingStarted.Eagerly, false)
    final override val isReady = state.map { it == PlayerState.Ready }.stateIn(scope, SharingStarted.Eagerly, false)
    final override val isError = state.map { it == PlayerState.Error }.stateIn(scope, SharingStarted.Lazily, false)

    // ExoPlayer
    private val isDisposed:Boolean get() = !resetablePlayer.hasValue      // close済みフラグ
    protected val player: ExoPlayer? get() = if(resetablePlayer.hasValue) resetablePlayer.value else null

    protected inline fun withPlayer(fn:(ExoPlayer)->Unit) {
        player?.apply{ fn(this) } ?: logger.error("no exoPlayer now")
    }
    protected inline fun <T> runOnPlayer(def:T, fn:ExoPlayer.()->T):T {
        return player?.run {
            fn()
        } ?: def
    }
    protected inline fun runOnPlayer(fn:ExoPlayer.()->Unit) {
        player?.apply {
            fn()
        }
    }

    private var _frameDuration:Long = 0L
    private val frameDuration:Long get() {
        if(_frameDuration==0L) {
            val rate = runOnPlayer(0L) { videoFormat?.frameRate?.toLong() ?: 24L }
            _frameDuration = (if(rate>10) 1000L/rate else 100L).coerceAtLeast(10L)
        }
        return _frameDuration
    }

    /**
     * 現在再生中の動画のソース
     */
    override val currentSource:StateFlow<IMediaSource?> = MutableStateFlow(null)
    override val currentSourceType: StateFlow<String?> = currentSource.map { it?.type?.lowercase() }.stateIn(scope, SharingStarted.Lazily,null)
    override val isCurrentSourcePhoto: StateFlow<Boolean> = currentSourceType.map {
        when (it) {
            "jpg", "jpeg", "png", "gif" -> true
            else -> false
        }
    }.stateIn(scope, SharingStarted.Lazily, false)
    override val isCurrentSourceVideo: StateFlow<Boolean> = currentSourceType.map { it == "mp4" }.stateIn(scope, SharingStarted.Lazily, false)

    /**
     * Photo Viewer
     */
    override val shownBitmap: RefBitmapFlow = RefBitmapFlow()
    override val photoContent: StateFlow<PhotoContent> = MutableStateFlow(PhotoContent.None)
    // UI 側の読み込み（PhotoContent.ToLoad）が完了したソース。
    // 画面回転などで UI が再読み込みしたときに、スライドショーのタイマーを再始動しないために使う。
    private var photoLoadedSource: IMediaSource? = null

    /**
     * 動画の全再生時間
     */
    override val naturalDuration: StateFlow<Long> = MutableStateFlow(0L)

    /**
     * 動画の画面サイズ情報
     * ExoPlayerの動画読み込みが成功したとき onVideoSizeChanged()イベントから設定される。
     */
    override val videoSize: StateFlow<Size?> = MutableStateFlow(null)

    /**
     * 再生範囲（部分再生用）
     */
    override val playRange: StateFlow<Range?> = MutableStateFlow(null)

    /**
     * （外部から）エラーメッセージを設定する
     */
    @Suppress("unused")
    fun setErrorMessage(msg:String?) {
        errorMessage.mutable.value = msg
    }

    /**
     * Chapter List (cache)
     */
    override val chapterList: StateFlow<IChapterList?> = MutableStateFlow<IChapterList?>(null)

    // endregion

    // region Operation

    /**
     * 回転
     */
    final override val rotation = MutableStateFlow(0)
    override fun rotate(value: Rotation) {
        if(value == Rotation.NONE) {
            rotation.value = 0
        } else {
            rotation.value = Rotation.normalize(rotation.value + value.degree)
        }
    }

    // endregion

    // region Initialize / Termination

    init {
        isVideoPlaying.onEach {
            if (it) {
                watchPositionEvent.set()
            }
        }.launchIn(scope)

        ended.onEach {
            if (it) {
                onPlaybackCompleted()
            }
        }.launchIn(scope)

        combine(volume,mute) { volume, mute ->
            if(!mute) volume else 0f
        }.onEach { v ->
            player?.volume = v
        }.launchIn(scope)

        currentSource.onEach { src->
            chapterList.mutable.value = null
            if(src?.isPhoto == true) {
                loadPhoto(src)
            } else {
                unloadPhoto()
                chapterList.mutable.value = (src as? IMediaSourceWithChapter)?.getChapterList()
            }
        }.launchIn(scope)


        scope.launch {
            while (!isDisposed) {
                watchPositionEvent.waitOne()
                if (isVideoPlaying.value) {
                    withPlayer { player ->
                        val src = currentSource.value
                        val pos = player.currentPosition
                        playerSeekPosition.mutable.value = pos
                        // 部分再生のチェック
                        val range = playRange.value?.takeIf { it.isTerminated }
                        val endPosition = range?.end ?: naturalDuration.value
                        var adjustedPosition = range.clamp(pos)

                        if (src is IMediaSourceWithChapter) {
                            val chapterList = this@BasicPlayerModel.chapterList.value
                            if (chapterList?.isNotEmpty==true) {
                                // 無効区間、トリミングによる再生スキップの処理
                                val dr = chapterList.disabledRanges(src.trimming)
                                val hit = dr.firstOrNull { it.contains(adjustedPosition) }
                                if (hit != null) {
                                    adjustedPosition = if (hit.end == 0L || hit.end >= endPosition) {
                                        endPosition
                                    } else {
                                        range.clamp(hit.end)
                                    }
                                }
                            }
                        }
                        if (adjustedPosition != pos) {
                            if(adjustedPosition>=endPosition) {
                                ended.value = true
                            }
                            seekTo(adjustedPosition)
                        }
                    }
                } else {
                    watchPositionEvent.reset()
                }
                delay(50.milliseconds)
            }
        }
    }

    private fun unloadPhoto() {
        photoLoadedSource = null
        photoContent.mutable.value = PhotoContent.None
        shownBitmap.value = null
    }

    private suspend fun loadPhoto(src:IMediaSource) {
        // 以前は ImageView が attach されていなければ何もしなかったが、
        // 現在は UI の有無に関係なく photoContent を更新し、UI は attach 時にそれを描画する。
        photoLoadedSource = null
        // state.mutable.value = PlayerState.Loading
        // PhotoLoader （カスタムローダーがセットされていなければデフォルトのローダーを使用）
        val loader = customPhotoLoader ?: IPhotoLoader.defaultLoader
        val info = loader.loadBitmap(src)
        if (info==null || info.error) {
            // loadBitmapが null を返したときはbitmapを表示しない
            // info.error == true なら、ERRORの文字を表示する。
            unloadPhoto()
            state.mutable.value = if(info?.error==true) PlayerState.Error else  PlayerState.Ready
            return
        }

        val bitmap = info.bitmap
        if (bitmap!=null) {
            // PhotoLoader が Bitmapを返したら、そのまま表示する（UI 側のローダーは使わない）
            videoSize.mutable.value = Size(bitmap.width, bitmap.height)
            state.mutable.value = PlayerState.Ready
            // 先に shownBitmap で参照を確保してから UI に通知する（UI が受け取った時点で Bitmap が有効であることを保証）
            shownBitmap.value = bitmap
            photoContent.mutable.value = PhotoContent.Decoded(src, bitmap)
            return
        }

        // UI 側の既定のローダー（View版は Glide）で読み込んでもらう。
        // 結果は onPhotoLoaded / onPhotoLoadFailed で通知される。
        // Glide の使い方（GIFアニメ専用にしている理由、placeholder を使わない理由など）は、View版の PhotoViewRenderer を参照。
        shownBitmap.value = null
        photoContent.mutable.value = PhotoContent.ToLoad(src, photoSizeOption, info.cacheHint)
    }

    /**
     * PhotoContent.ToLoad の読み込み完了（UI から呼ばれる）
     */
    override fun onPhotoLoaded(source: IMediaSource, width: Int, height: Int, bitmap: RefBitmap?) {
        if (source != currentSource.value) {
            bitmap?.release()
            return
        }
        videoSize.mutable.value = Size(width, height)
        state.mutable.value = PlayerState.Ready
        shownBitmap.value = bitmap
        if (photoLoadedSource == source) {
            // 画面回転などで UI が同じ写真を読み込み直しただけなので、スライドショーのタイマーは再始動しない
            return
        }
        photoLoadedSource = source
        if (isPhotoViewerEnabled) {
            startSlideShow(source)
        }
    }

    /**
     * PhotoContent.ToLoad の読み込み失敗（UI から呼ばれる）
     */
    override fun onPhotoLoadFailed(source: IMediaSource) {
        if (source != currentSource.value) return
        logger.error("Failed to load image: ${source.uri}")
        photoLoadedSource = null
        shownBitmap.value = null
        state.mutable.value = PlayerState.Error
        if (isPhotoViewerEnabled) {
            CoroutineScope(Dispatchers.Main).launch {
                delay(1.seconds)
                if (source == currentSource.value && isPhotoPlaying.value) {
                    ended.value = true
                }
            }
        }
    }

    override fun setPlayRange(range: Range?) {
        if(range==null) {
            playRange.mutable.value = null
        } else {
            if(naturalDuration.value>0) {
                playRange.mutable.value = Range.terminate(range, naturalDuration.value)
                val cur = currentPosition
                val pos = range.clamp(cur)
                if(pos != cur) {
                    if(pos == range.end) {
                        seekTo(range.start)
                    } else {
                        seekTo(pos)
                    }
                }
            } else {
                playRange.mutable.value = range
            }
        }
    }

    /**
     * 解放
     */
    override fun close() {
        logger.debug()
        currentSource.mutable.value = null
        resetablePlayer.reset()
        scope.cancel()
    }

    override fun killPlayer() {
        logger.debug()
        resetablePlayer.reset()
    }

    override fun revivePlayer():Boolean {
        logger.debug()
        return resetablePlayer.incarnate()
    }
    // endregion

    // region Seeking

    inner class SeekManagerEx : ISeekManager {
        override val requestedPositionFromSlider = MutableStateFlow(-1L)
        private var lastOperationTick:Long = 0L
        private var fastSync = false
        private var running = false
        init {
            run()
        }

        private fun run() {
            if(running) return
            running = true
            requestedPositionFromSlider.onEach {
                val tick = System.currentTimeMillis()
                if(0<=it && it<=naturalDuration.value) {
                    if(tick-lastOperationTick<500) {
                        setFastSeek()
                    } else {
                        setExactSync()
                    }
                    clippingSeekTo(it, false)
                }
                delay(200L.milliseconds)
            }.onCompletion {
                logger.debug("SeekManager stopped.")
                running = false
            }.launchIn(scope)
        }

        private fun setFastSeek() {
            if(!fastSync) {
                runOnPlayer {
                    setSeekParameters(SeekParameters.CLOSEST_SYNC)
                    fastSync = true
                }
            }
        }
        private fun setExactSync() {
            if(fastSync) {
                runOnPlayer {
                    setSeekParameters(SeekParameters.EXACT)
                    fastSync = false
                }
            }
        }
        fun reset() {
            setExactSync()
            lastOperationTick = 0L
            requestedPositionFromSlider.value = -1L
        }
    }
    override val seekManager = SeekManagerEx()

    /**
     * 0-durationで　引数 pos をクリップして返す。
     */
    protected fun clipPosition(pos:Long, trimming: Range?):Long {
        val duration = naturalDuration.value
        val s:Long
        val e:Long
        if(trimming==null) {
            s = 0L
            e = duration
        } else {
            s = max(0, trimming.start)
            e = if(trimming.end in (s + 1) until duration) trimming.end else duration
        }
        return playRange.value.clamp(pos.coerceIn(s,e))
    }

    /**
     * pseudoClippingを考慮したシーク
     */
    protected fun clippingSeekTo(pos:Long, awareTrimming:Boolean) {
        withPlayer { player ->
            val clippedPos = clipPosition(pos, if (awareTrimming) currentSource.value?.trimming else null)
            player.seekTo(clippedPos)
            playerSeekPosition.mutable.value = player.currentPosition
        }
    }

    override fun seekRelative(seek:Long) {
        if(!isReady.value) return
        withPlayer { player ->
            clippingSeekTo(player.currentPosition + seek, true)
        }
    }

    override fun seekRelativeByFrame(frameCount: Long) {
        if(!isReady.value) return
        val seek = frameCount * frameDuration
        withPlayer { player->
            clippingSeekTo(player.currentPosition + seek, true)
        }
    }

    override fun seekTo(seek:Long) {
        if(!isReady.value) return
        clippingSeekTo(seek, true)
    }

    /**
     * プレーヤー内の再生位置
     * 動画再生中は、タイマーで再生位置(player.currentPosition)を監視して、このFlowにセットする。
     * スライダーは、これをcollectして、シーク位置を同期する。
     */
    override val playerSeekPosition: StateFlow<Long> =  MutableStateFlow(0L)

    /**
     * PlaylistPlayerModel は、BasicPlayerModelインスタンスに委譲することによって IPlayerModel を実装しているため、
     * init で、 ended を subscribeした、onPlaybackCompleted では、 PlaylistPlayerModel#onPlaybackCompleted が呼ばれない。
     * 苦肉の策で、デリゲートを設定できるようにした。
     */
    var onPlaybackCompletedHandler: (() -> Boolean)? = null
    /**
     * 再生中に EOS に達したときの処理
     * デフォルト： 再生を止めて先頭にシークする
     */
    override fun onPlaybackCompleted() {
        if(onPlaybackCompletedHandler?.invoke()==true) {
            return
        }
        pause()
        clippingSeekTo(0, true)
    }

    // endregion

    // region Frame Step

    /**
     * 指定位置にシークして、そのフレームが描画されるのを待つ
     */
    private suspend fun ExoPlayer.seekAndAwaitFrame(pos: Long, seekParams: SeekParameters= SeekParameters.EXACT) {
        return suspendCancellableCoroutine { cont ->
            val l = object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    removeListener(this)
                    logger.debug {"frame-step: sought at ${formatTimeMs(currentPosition, duration)}" }
                    if (cont.isActive) cont.resume(Unit)
                }
            }
            addListener(l)
            cont.invokeOnCancellation {
                removeListener(l)
                logger.debug("frame-step: canceled")
            }
            logger.debug{"frame-step: seeking to ${formatTimeMs(pos,duration)}"}
            setSeekParameters(seekParams)
            seekTo(pos)
        }
    }

    private var frameStepJob: Job? = null
    private var playingOnStartingFrameStep = false

    /**
     * コマ送りの開始
     * @param forward   true:進む / false:戻る
     * @param stepMs    コマ送りのシーク時間(ms) / 0: 最小単位(frameDuration) / <0: キーフレームへシーク
     */
    override fun startFrameStepping(forward:Boolean, stepMs: Long, intervalMs: Long) {
        frameStepJob?.cancel()
        frameStepJob = scope.launch {
            playingOnStartingFrameStep = isPlaying.value
            runOnPlayer { playWhenReady = false }
            while (isActive) {
                val player = player ?: break
                val current = player.currentPosition
                val sign = if (forward) 1L else -1L
                var seekParams = SeekParameters.EXACT
                val offset = if (stepMs < 0) {
                    // NEXT_SYNC/PREVIOUS_SYNCで、フレーム単位（最小単位）でのシークができるかと期待したが、
                    // 動かしてみると１秒程度シークしてしまう。
                    seekParams = if (forward) {
                        SeekParameters.NEXT_SYNC
                    } else {
                        SeekParameters.PREVIOUS_SYNC
                    }
                    sign
                } else if (stepMs == 0L) {
                    frameDuration * sign
                } else {
                    stepMs * sign
                }
                val next = clipPosition(current + offset, currentSource.value?.trimming)
                if (next == current) break
                logger.debug { "frame-step: seek from $current to $next" }

                val tick = System.currentTimeMillis()
                // 描画されない場合の保険にタイムアウトを付ける
                try {
                    withTimeoutOrNull(5000.milliseconds) {
                        player.seekAndAwaitFrame(next, seekParams)
                    }
                } finally {
                    // スライダーを合わせる
                    val after = player.currentPosition
                    playerSeekPosition.mutable.value = after
                    logger.debug {"frame-step: actual sought from $current to $after (${after-current} ms)"}
                }

                // シークに要した時間を差し引いて、インターバルの残りがあればを待つ。
                val consumption = System.currentTimeMillis() - tick
                logger.debug { "frame-step: seek-consumption: $consumption ms" }
                val remain = intervalMs - consumption
                if (remain > 0L) {
                    logger.debug { "frame-step: delay $remain ms" }
                    delay(remain.milliseconds)
                }
            }
        }
    }

    override fun stopFrameStepping() {
        frameStepJob?.cancel()
        frameStepJob = null
        if (playingOnStartingFrameStep) {
            playingOnStartingFrameStep = false
            runOnPlayer { playWhenReady = true }
        }
    }

    // region ExoPlayer Video Player

    /**
     * ExoPlayerのイベントリスナークラス
     */
    inner class PlayerListener :  Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width==0||videoSize.height==0) return
            this@BasicPlayerModel.videoSize.mutable.value = Size(videoSize.width, videoSize.height)
        }

        override fun onPlayerError(error: PlaybackException) {
            logger.stackTrace(error)
            if(!isReady.value) {
                state.mutable.value = PlayerState.Error
            } else {
                tryRecoverItemError(error)
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            isVideoPlaying.value = playWhenReady
            playerSeekPosition.mutable.value = currentPosition
        }

        override fun onPlaybackStateChanged(playbackState:Int) {
            super.onPlaybackStateChanged(playbackState)
            when(playbackState) {
                Player.STATE_IDLE -> {
                    state.mutable.value = PlayerState.None
                }
                Player.STATE_BUFFERING -> {
                    if(state.value == PlayerState.None) {
                        state.mutable.value = PlayerState.Loading
                    }
                }
                Player.STATE_READY ->  {
                    ended.value = false
                    state.mutable.value = PlayerState.Ready
                    naturalDuration.mutable.value = runOnPlayer(0L) {
                        duration.coerceAtLeast(0L)
                    }
                    playRange.value?.apply {
                        if(!isTerminated) {
                            setPlayRange(this)
                        }
                    }

                }
                Player.STATE_ENDED -> {
                    ended.value = true
                }
                else -> {}
            }
        }
    }

    override val currentPosition: Long
        get() = runOnPlayer(0L) { currentPosition }


    // PlayerView / PlayerNotificationManager への関連付けは、exoPlayer を使って UI 側で行う。
    // （View版: :libPlayer の associatePlayerView / dissociatePlayerView / associateNotificationManager 拡張関数）

    // endregion

    // region Handling Media Sources

    @Suppress("unused")
    fun MediaItem.getAmvSource(): IMediaSource {
        return this.localConfiguration!!.tag as IMediaSource
    }

    fun makeMediaSource(item:IMediaSource) : MediaSource {
        return ProgressiveMediaSource.Factory(effectiveDataSourceFactory).createMediaSource(MediaItem.Builder().setUri(item.uri).setTag(item).build())
    }

    override fun setSource(src:IMediaSource?) {
        if (src == null) {
            reset()
            return
        }
        prepareAndSetSource(src)
    }

    private fun prepareAndSetSource(src: IMediaSource) {
        if (src is IMediaSourcePreparer) {
            CoroutineScope(Dispatchers.Main).launch {
                if (src.onSourceLoading()) {
                    setSourceCore(src)
                    src.onSourceLoaded()
                }
            }
        } else {
            setSourceCore(src)
        }
    }

    private fun setSourceCore(src:IMediaSource) {
//        naturalDuration.mutable.value = 0L    --> reset
//        currentSource.mutable.value = src     --> reset
        reset(src)
        setPlayRange(null)

        val isPhoto = src.isPhoto
        val pos = if (isPhoto) {
            ended.value = false
            0
        } else {
            max(src.trimming.start, src.startPosition.getAndSet(0L))
        }

        runOnPlayer {
            _frameDuration = 0L // 次回必要になれば再取得される
            if (!isPhoto) {
                // Video or Audio
                setMediaSource(makeMediaSource(src), pos)
                prepare()
            } else {
                // Photo
                stop()
                clearMediaItems()
            }
        }
        if (autoPlay) {
            play()
        }
    }

    // endregion

    // region Controlling Player
    private fun reset(newSource: IMediaSource?) {
        logger.debug()
        pause()
        state.mutable.value = PlayerState.None
        naturalDuration.mutable.value = 0L
        currentSource.mutable.value = newSource
        playRange.mutable.value = null
        seekManager.reset()
        playerSeekPosition.mutable.value = 0L
        withPlayer { player->
            player.stop()
            player.clearMediaItems()
        }
    }
    /**
     * 再初期化
     */
    override fun reset() {
        logger.debug()
        reset(null)
    }

    /**
     * Play / Pauseをトグル
     */
    override fun togglePlay() {
        if(isDisposed) return
        val item = currentSource.value ?: return
        if (!item.isPhoto) {
            if (runOnPlayer(false) { playWhenReady }) {
                stop()
            } else {
                play()
            }
        } else if (isPhotoSlideShowEnabled) {
            if (isPhotoPlaying.value) {
                stop()
            } else {
                play()
            }
        }
    }

    private var slideShowJob: Job? = null
    private fun startSlideShow(src: IMediaSource) {
        if (isPhotoSlideShowEnabled) {
            if (!src.isPhoto) return
            slideShowJob?.cancel()
            slideShowJob = null
            isPhotoPlaying.value = true
            slideShowJob = CoroutineScope(Dispatchers.Main).launch {
                delay(photoSlideShowDuration)
                if (src == currentSource.value && isPhotoPlaying.value) {
                    ended.value = true
                }
            }
        }
    }
    private fun stopSlideShow() {
        if (isPhotoSlideShowEnabled) {
            isPhotoPlaying.value = false
            slideShowJob?.cancel()
            slideShowJob = null
        }
    }


    /**
     * （再生中でなければ）再生を開始する
     */
    override fun play() {
        logger.debug()
        if(isDisposed) return
        autoPlay = true
        errorMessage.mutable.value = null
        val item = currentSource.value ?: return
        if (!item.isPhoto) {
            isPhotoPlaying.value = false
            runOnPlayer { playWhenReady = true }
        } else {
            startSlideShow(item)
        }
    }

    /**
     * 再生を中断する
     */
    override fun pause() {
        logger.debug()
        if(isDisposed) return
        stopSlideShow()
        runOnPlayer { playWhenReady = false }
    }

    override fun stop() {
        autoPlay = false
        pause()
    }

    // endregion

    // region PhotoViewer + SlideShow

//    override fun enablePhotoViewer(duration: Duration) {
//        photoSlideShowModel.enablePhotoViewer(true)
//        photoSlideShowModel.setSlideShowDuration(duration)
//    }

    // ImageView への描画は UI 側で行う（View版: :libPlayer の attachPhotoView 拡張関数）

    // endregion

    // Recovering Video Loading Error

    private var mRecoveringErrorHandler: (suspend (Throwable, IMediaSource) -> IMediaSource?)? = null

    /**
     * エラー回復ハンドラを設定する
     * 通常は構築時にビルダーから設定する。
     */
    override fun setItemErrorRecoveringHandler(handler: (suspend (Throwable, IMediaSource) -> IMediaSource?)?) {
        mRecoveringErrorHandler = handler
    }

    /**
     * エラー発生時に回復を試行する。
     */
    private fun tryRecoverItemError(e: PlaybackException) {
        val handler = mRecoveringErrorHandler ?: return
        val source = currentSource.value ?: return
        CoroutineScope(Dispatchers.Main).launch {
            val r = handler(e, source)
            if (r!=null) {
                r.startPosition.set(playerSeekPosition.value)
                autoPlay = true
                setSource(r)
            }
        }
    }

}

val IPlayerModel.isPhotoViewerEnabled: Boolean get() = photoViewerOption.value.isEnabled
val IPlayerModel.isPhotoSlideShowEnabled: Boolean get() = photoViewerOption.value.isSlideShowEnabled
val IPlayerModel.photoSlideShowDuration: Duration get() = photoViewerOption.value.slideShowDuration
val IPlayerModel.photoSizeOption: PhotoSizeOption get() = photoViewerOption.value.sizeOption

