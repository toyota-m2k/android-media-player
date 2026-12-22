package io.github.toyota32k.lib.player.view

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.PopupMenu
import androidx.core.view.children
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.android.material.slider.Slider
import io.github.toyota32k.binder.Binder
import io.github.toyota32k.binder.BoolConvert
import io.github.toyota32k.binder.VisibilityBinding
import io.github.toyota32k.binder.command.LiteUnitCommand
import io.github.toyota32k.binder.command.bindCommand
import io.github.toyota32k.binder.enableBinding
import io.github.toyota32k.binder.longClickBinding
import io.github.toyota32k.binder.multiEnableBinding
import io.github.toyota32k.binder.multiVisibilityBinding
import io.github.toyota32k.binder.visibilityBinding
import io.github.toyota32k.lib.player.R
import io.github.toyota32k.lib.player.TpLib
import io.github.toyota32k.lib.player.databinding.V2ControlPanelBinding
import io.github.toyota32k.lib.player.model.IChapterHandler
import io.github.toyota32k.lib.player.model.IPlaylistHandler
import io.github.toyota32k.lib.player.model.PlayerControllerModel
import io.github.toyota32k.lib.player.model.RangedPlayModel
import io.github.toyota32k.lib.player.model.Rotation
import io.github.toyota32k.lib.player.model.commandPlay
import io.github.toyota32k.lib.player.model.commandPause
import io.github.toyota32k.lib.player.model.commandLockSlider
import io.github.toyota32k.lib.player.model.commandVolume
import io.github.toyota32k.lib.player.model.bind
import io.github.toyota32k.lib.player.model.commandSeekLarge
import io.github.toyota32k.lib.player.model.commandSeekMedium
import io.github.toyota32k.lib.player.model.commandSeekSmall
import io.github.toyota32k.lib.player.model.commandStartFrameStepLarge
import io.github.toyota32k.lib.player.model.commandStartFrameStepMedium
import io.github.toyota32k.lib.player.model.commandStartFrameStepSmall
import io.github.toyota32k.lib.player.model.commandStopFrameStep
import io.github.toyota32k.lib.player.model.commandFullscreen
import io.github.toyota32k.lib.player.model.commandSnapshot
import io.github.toyota32k.lib.player.model.commandPinP
import io.github.toyota32k.lib.player.model.commandCollapse
import io.github.toyota32k.lib.player.model.commandRotate
import io.github.toyota32k.lib.player.model.commandNext
import io.github.toyota32k.lib.player.model.commandPrev
import io.github.toyota32k.lib.player.model.commandNextChapter
import io.github.toyota32k.lib.player.model.commandPrevChapter
import io.github.toyota32k.utils.android.StyledAttrRetriever
import io.github.toyota32k.utils.android.activity
import io.github.toyota32k.utils.lifecycle.ConstantLiveData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

class ControlPanel @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0)
    : FrameLayout(context, attrs, defStyleAttr), Slider.OnChangeListener {
    companion object {
        val logger get() = TpLib.logger
        fun createButtonColorStateList(sar:StyledAttrRetriever):ColorStateList {
            val buttonEnabled = sar.getColor(
                R.styleable.ControlPanel_ampButtonTintColor,
                androidx.appcompat.R.attr.colorPrimary,
                Color.BLACK
            )
            val buttonDisabled = sar.getColorWithAlphaOnFallback(
                R.styleable.ControlPanel_ampButtonDisabledTintColor,
                com.google.android.material.R.attr.colorOnSurface,
                Color.BLACK, alpha = 0x50
            )
            return ColorStateList(
                arrayOf(
                    intArrayOf(android.R.attr.state_enabled),
                    intArrayOf(),
                ),
                intArrayOf(buttonEnabled, buttonDisabled)
            )
        }

        fun isAttrByParent(sar: StyledAttrRetriever):Boolean {
            return sar.sa.getBoolean(R.styleable.ControlPanel_ampAttrsByParent, false)
        }
    }

    val controls = V2ControlPanelBinding.inflate(LayoutInflater.from(context), this, true)

    fun setControlPanelAttributes(sar:StyledAttrRetriever) {
        val panelBackground = sar.getDrawableWithAlphaOnFallback(
            R.styleable.ControlPanel_ampPanelBackgroundColor,
            com.google.android.material.R.attr.colorSurface,
            def = Color.WHITE, alpha = 0x50
        )

        val buttonTint = createButtonColorStateList(sar)
        val padding = sar.sa.getDimensionPixelSize(R.styleable.ControlPanel_ampPanelPadding, 0)
        val paddingStart = sar.sa.getDimensionPixelSize(R.styleable.ControlPanel_ampPanelPaddingStart, padding)
        val paddingTop = sar.sa.getDimensionPixelSize(R.styleable.ControlPanel_ampPanelPaddingTop, padding)
        val paddingEnd = sar.sa.getDimensionPixelSize(R.styleable.ControlPanel_ampPanelPaddingEnd, padding)
        val paddingBottom = sar.sa.getDimensionPixelSize(R.styleable.ControlPanel_ampPanelPaddingBottom, padding)

        controls.apply {
            controlPanelRoot.background = panelBackground
            controlPanelRoot.setPadding(paddingStart, paddingTop, paddingEnd, paddingBottom)
            controlButtons.children.forEach { (it as? ImageButton)?.imageTintList = buttonTint }
        }

        controls.sliderPanel.setSliderPanelAttributes(sar)
    }


    init {
        StyledAttrRetriever(context, attrs,R.styleable.ControlPanel, defStyleAttr,0).use { sar ->
            if (!isAttrByParent(sar)) {
                // 親の属性を継承しないときは、initのタイミングで属性を設定
                setControlPanelAttributes(sar)
            }
        }
    }

    private lateinit var model: PlayerControllerModel

    fun bindViewModel(model: PlayerControllerModel, binder: Binder) {
        this.model = model

//        controls.slider.addOnChangeListener(this)
//        controls.chapterView.bindViewModel(model.playerModel, binder)
        controls.sliderPanel.bindViewModel(model, binder)

        val chapterHandler = model.playerModel as? IChapterHandler
        val playlistHandler = model.playerModel as? IPlaylistHandler

        binder
            .visibilityBinding(controls.playButton, combine(model.playerModel.isPlaying, model.playerModel.isCurrentSourcePhoto, model.playerModel.photoViewerOption) { playing, photo, option -> !playing && (!photo||option.isSlideShowEnabled) }, BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .visibilityBinding(controls.pauseButton, combine(model.playerModel.isPlaying, model.playerModel.isCurrentSourcePhoto, model.playerModel.photoViewerOption) { playing, photo, option -> playing && (!photo||option.isSlideShowEnabled) }, BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .visibilityBinding(controls.fullscreenButton, model.windowMode.map { model.supportFullscreen && it!=PlayerControllerModel.WindowMode.FULLSCREEN }, BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .visibilityBinding(controls.collapseButton, model.windowMode.map { model.supportFullscreen && it!=PlayerControllerModel.WindowMode.NORMAL }, BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .visibilityBinding(controls.pinpButton, ConstantLiveData(model.supportPinP), BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .visibilityBinding(controls.snapshotButton, ConstantLiveData(model.snapshotHandler!=null), BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .visibilityBinding(controls.rotateLeft, ConstantLiveData(model.enableRotateLeft), BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .visibilityBinding(controls.rotateRight, ConstantLiveData(model.enableRotateRight), BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .visibilityBinding(controls.volumeButton, model.mute.map { !it && model.enableVolumeController }, BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .visibilityBinding(controls.volumeMutedButton, model.mute.map { it && model.enableVolumeController }, BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .visibilityBinding(controls.sliderPanel, model.playerModel.isCurrentSourcePhoto, BoolConvert.Inverse, VisibilityBinding.HiddenMode.HideByGone)
            .visibilityBinding(controls.magnifyButton, model.playerModel.isCurrentSourcePhoto.map { !it && model.magnifySliderHandler!=null }, BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .multiVisibilityBinding(arrayOf(controls.seekBackLButton,controls.seekForwardLButton), model.playerModel.isCurrentSourcePhoto.map { !it && model.seekLarge!=null }, BoolConvert.Straight,VisibilityBinding.HiddenMode.HideByGone)
            .multiVisibilityBinding(arrayOf(controls.seekBackMButton,controls.seekForwardMButton), model.playerModel.isCurrentSourcePhoto.map { !it && model.seekMedium!=null}, BoolConvert.Straight,VisibilityBinding.HiddenMode.HideByGone)
            .multiVisibilityBinding(arrayOf(controls.seekBackSButton,controls.seekForwardSButton), model.playerModel.isCurrentSourcePhoto.map { !it && model.seekSmall!=null}, BoolConvert.Straight,VisibilityBinding.HiddenMode.HideByGone)
            .multiVisibilityBinding(arrayOf(controls.prevChapterButton, controls.nextChapterButton), model.playerModel.isCurrentSourcePhoto.map { !it && chapterHandler!=null}, BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .multiVisibilityBinding(arrayOf(controls.prevVideoButton, controls.nextVideoButton), ConstantLiveData(playlistHandler!=null && model.showNextPreviousButton), BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .multiEnableBinding(arrayOf(
                controls.playButton,
//                controls.pauseButton,
                controls.rotateLeft,
                controls.rotateRight,
                controls.fullscreenButton,
                controls.pinpButton
                ), model.playerModel.isReady)
            .multiEnableBinding(arrayOf(
                controls.seekBackLButton,
                controls.seekBackMButton,
                controls.seekBackSButton,
                controls.seekForwardLButton,
                controls.seekForwardMButton,
                controls.seekForwardSButton,
                controls.prevChapterButton,
                controls.nextChapterButton,
                controls.lockSliderButton,
                controls.unlockSliderButton,
                controls.volumeButton,
                controls.volumeMutedButton,
                ), combine(model.playerModel.isReady, model.playerModel.isCurrentSourcePhoto) { r, p -> r && !p })
            .enableBinding(controls.snapshotButton, combine(model.playerModel.isReady,model.takingSnapshot, model.permitSnapshot) { r, s, p -> r && !s && p})
            .enableBinding(controls.pinpButton, combine(model.playerModel.isReady, model.permitPinP) { r,p-> r && p })
            .enableBinding(controls.magnifyButton, model.playerModel.naturalDuration.map { it>RangedPlayModel.MIN_DURATION })
            .bindCommand(model.commandPlay, controls.playButton)
            .bindCommand(model.commandPause, controls.pauseButton)
            .bindCommand(model.commandLockSlider, controls.lockSliderButton, controls.unlockSliderButton)
            .bindCommand(model.commandVolume, controls.volumeButton, controls.volumeMutedButton)
            .visibilityBinding(controls.lockSliderButton, combine(model.lockSlider, model.playerModel.isCurrentSourcePhoto) { lock,photo-> model.enableSliderLock && !lock && !photo }, BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .visibilityBinding(controls.unlockSliderButton, combine(model.lockSlider, model.playerModel.isCurrentSourcePhoto) { lock,photo-> model.enableSliderLock && lock && !photo }, BoolConvert.Straight, VisibilityBinding.HiddenMode.HideByGone)
            .conditional(model.seekLarge!=null) {
                model.seekLarge?.bind(this, model.commandSeekLarge, model.commandStartFrameStepLarge, model.commandStopFrameStep, controls.seekBackLButton, controls.seekForwardLButton)
            }
            .conditional(model.seekMedium!=null) {
                model.seekMedium?.bind(this, model.commandSeekMedium, model.commandStartFrameStepMedium, model.commandStopFrameStep, controls.seekBackMButton, controls.seekForwardMButton)
            }
            .conditional(model.seekSmall!=null) {
                model.seekSmall?.bind(this, model.commandSeekSmall, model.commandStartFrameStepSmall, model.commandStopFrameStep, controls.seekBackSButton, controls.seekForwardSButton)
            }
            .bindCommand(model.commandFullscreen, controls.fullscreenButton)
            .bindCommand(model.commandSnapshot, controls.snapshotButton)
            .longClickBinding(controls.snapshotButton, ::selectSnapshotSource)
            .bindCommand(model.commandPinP, controls.pinpButton)
            .bindCommand(model.commandCollapse, controls.collapseButton)
            .bindCommand(model.commandRotate, controls.rotateLeft, Rotation.LEFT)
            .bindCommand(model.commandRotate, controls.rotateRight, Rotation.RIGHT)
            .apply {
                if(playlistHandler!=null ) {
                    enableBinding(controls.prevVideoButton, playlistHandler.hasPrevious)
                    enableBinding(controls.nextVideoButton, playlistHandler.hasNext)
                    bindCommand(playlistHandler.commandNext, controls.nextVideoButton)
                    bindCommand(playlistHandler.commandPrev, controls.prevVideoButton)
                }
                if(chapterHandler!=null) {
                    bindCommand(chapterHandler.commandNextChapter, controls.nextChapterButton)
                    bindCommand(chapterHandler.commandPrevChapter, controls.prevChapterButton)
                }
                if(model.magnifySliderHandler!=null) {
                    bindCommand(LiteUnitCommand {
                        if (model.playerModel.isCurrentSourcePhoto.value) return@LiteUnitCommand
                        val duration = model.playerModel.naturalDuration.value
                        if (duration < RangedPlayModel.MIN_DURATION) return@LiteUnitCommand
                        model.playerModel.scope.launch {
                            val before = model.rangePlayModel.value
                            // PlayerControllerModel が別モジュール（core）になったため smart cast できない
                            val handler = model.magnifySliderHandler ?: return@launch
                            val after = handler(before, duration)
                            if (before!=after) {
                                model.setRangePlayModel(after)
                            }
                        }
                    }, controls.magnifyButton)
                }
            }
    }

    @SuppressLint("RestrictedApi")
    override fun onValueChange(slider: Slider, value: Float, fromUser: Boolean) {
        if(fromUser) {
//            logger.debug("XX2: ${value.roundToLong()} / ${slider.valueTo.roundToLong()}")
            model.playerModel.seekManager.requestedPositionFromSlider.value = value.roundToLong()
        }
    }

    private fun selectSnapshotSource(anchor: View):Boolean {
        if (!model.snapshotSourceSelectable) return false
        val owner = activity() as? LifecycleOwner ?: return false
        val selection = MutableStateFlow<Int?>(null)
        PopupMenu(context, anchor).apply {
            setOnMenuItemClickListener {
                selection.value = it.itemId
                true
            }
            setOnDismissListener {
                selection.value = -1
            }
            inflate(R.menu.menu_snapshot_source)
        }.show()
        owner.lifecycleScope.launch {
            val sel = selection.first { it != null }
            when(sel) {
                R.id.capture -> model.snapshotSource = PlayerControllerModel.SnapshotSource.CAPTURE_PLAYER
                R.id.extract -> model.snapshotSource = PlayerControllerModel.SnapshotSource.FRAME_EXTRACTOR
                else -> return@launch
            }
            model.commandSnapshot.invoke()
        }
        return true
    }
}