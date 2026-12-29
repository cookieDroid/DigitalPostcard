package com.digitalpostcard.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.digitalpostcard.config.DeviceConfig
import com.digitalpostcard.data.PostcardCloudRepository
import com.digitalpostcard.data.PostcardReceipt
import com.digitalpostcard.data.ReceiptStore
import com.digitalpostcard.render.ImageLoader
import com.digitalpostcard.render.PostcardRenderer
import com.digitalpostcard.render.Rgb565Encoder
import com.digitalpostcard.work.PostcardUploadWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ComposerUiState(
    val sourcePhoto: Bitmap? = null,
    val renderedPreview: Bitmap? = null,
    val zoomFactor: Float = 1.0f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val title: String = DeviceConfig.DEFAULT_TITLE,
    val subtitle: String = DeviceConfig.DEFAULT_SUBTITLE,
    val note: String = "",
    val titleSizePx: Int = DeviceConfig.DEFAULT_TITLE_SIZE_PX,
    val textColorInt: Int = DeviceConfig.DEFAULT_COLOR_INT,
    val isLoadingPhoto: Boolean = false,
    val isEnqueueing: Boolean = false,
    val isRefreshingStatus: Boolean = false
)

sealed interface ComposerEvent {
    data class ShowMessage(val message: String) : ComposerEvent
}

class ComposerViewModel(
    private val appContext: Context,
    private val receiptStore: ReceiptStore,
    private val cloudRepository: PostcardCloudRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ComposerUiState())
    val uiState: StateFlow<ComposerUiState> = _uiState.asStateFlow()

    val receipt: StateFlow<PostcardReceipt> = receiptStore.receiptFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PostcardReceipt()
    )

    val uploadWorkState: StateFlow<WorkInfo.State?> =
        WorkManager.getInstance(appContext)
            .getWorkInfosForUniqueWorkFlow(PostcardUploadWorker.UNIQUE_WORK_NAME)
            .map { infos -> infos.firstOrNull()?.state }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = null
            )

    private val _events = MutableSharedFlow<ComposerEvent>()
    val events: SharedFlow<ComposerEvent> = _events.asSharedFlow()

    init {
        rerender()
    }

    fun onPhotoSelected(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPhoto = true) }
            val loaded = ImageLoader.loadOrientedBitmap(appContext, uri)
            if (loaded == null) {
                _uiState.update { it.copy(isLoadingPhoto = false) }
                _events.emit(ComposerEvent.ShowMessage("Could not load selected photo."))
                return@launch
            }
            val previous = _uiState.value.sourcePhoto
            _uiState.update {
                it.copy(
                    sourcePhoto = loaded,
                    zoomFactor = 1.0f,
                    offsetX = 0f,
                    offsetY = 0f,
                    isLoadingPhoto = false
                )
            }
            rerender()
            if (previous != null && previous !== loaded && !previous.isRecycled) {
                previous.recycle()
            }
        }
    }

    fun onTransformGesture(zoomChange: Float, panLogicalX: Float, panLogicalY: Float) {
        _uiState.update { state ->
            if (state.sourcePhoto == null) return@update state
            val nextZoom = (state.zoomFactor * zoomChange)
                .coerceIn(DeviceConfig.MIN_ZOOM, DeviceConfig.MAX_ZOOM)
            state.copy(
                zoomFactor = nextZoom,
                offsetX = state.offsetX + panLogicalX,
                offsetY = state.offsetY + panLogicalY
            )
        }
        rerender()
    }

    fun onZoomChange(zoom: Float) {
        _uiState.update {
            it.copy(zoomFactor = zoom.coerceIn(DeviceConfig.MIN_ZOOM, DeviceConfig.MAX_ZOOM))
        }
        rerender()
    }

    fun onResetFit() {
        _uiState.update { it.copy(zoomFactor = 1.0f, offsetX = 0f, offsetY = 0f) }
        rerender()
    }

    fun onTitleChange(value: String) {
        _uiState.update { it.copy(title = value.take(DeviceConfig.MAX_TITLE_CHARS)) }
        rerender()
    }

    fun onSubtitleChange(value: String) {
        _uiState.update { it.copy(subtitle = value.take(DeviceConfig.MAX_SUBTITLE_CHARS)) }
        rerender()
    }

    fun onNoteChange(value: String) {
        _uiState.update { it.copy(note = value.take(DeviceConfig.MAX_NOTE_CHARS)) }
    }

    fun onTitleSizeChange(sizePx: Int) {
        _uiState.update {
            it.copy(
                titleSizePx = sizePx.coerceIn(
                    DeviceConfig.MIN_TITLE_SIZE_PX,
                    DeviceConfig.MAX_TITLE_SIZE_PX
                )
            )
        }
        rerender()
    }

    fun onColorSelected(colorInt: Int) {
        _uiState.update { it.copy(textColorInt = colorInt) }
        rerender()
    }

    fun onSendClicked() {
        val state = _uiState.value
        if (state.sourcePhoto == null) {
            viewModelScope.launch {
                _events.emit(ComposerEvent.ShowMessage("Choose a photo first."))
            }
            return
        }
        if (!DeviceConfig.isConfigured()) {
            viewModelScope.launch {
                _events.emit(
                    ComposerEvent.ShowMessage(
                        "Update S3_BUCKET and COGNITO_POOL_ID in DeviceConfig.kt before sending."
                    )
                )
            }
            return
        }
        if (state.isEnqueueing) return

        viewModelScope.launch {
            _uiState.update { it.copy(isEnqueueing = true) }
            try {
                val postcardId = "pc-${System.currentTimeMillis()}"
                val outFile = withContext(Dispatchers.IO) {
                    val bitmap = PostcardRenderer.render(
                        photo = state.sourcePhoto,
                        zoomFactor = state.zoomFactor,
                        offsetX = state.offsetX,
                        offsetY = state.offsetY,
                        title = state.title,
                        subtitle = state.subtitle,
                        titleSizePx = state.titleSizePx,
                        textColorInt = state.textColorInt
                    )
                    val rgb565Bytes = Rgb565Encoder.encodeBitmapToRgb565Be(bitmap)
                    bitmap.recycle()

                    val outboxDir = File(appContext.filesDir, "outbox").apply { mkdirs() }
                    // Clean up superseded .rgb565 files
                    outboxDir.listFiles()?.forEach { file ->
                        if (file.isFile && file.extension == "rgb565") {
                            file.delete()
                        }
                    }

                    val target = File(outboxDir, "$postcardId.rgb565")
                    target.writeBytes(rgb565Bytes)
                    target
                }

                receiptStore.markQueued(
                    postcardId = postcardId,
                    title = state.title,
                    subtitle = state.subtitle
                )

                PostcardUploadWorker.enqueue(
                    context = appContext,
                    filePath = outFile.absolutePath,
                    postcardId = postcardId,
                    title = state.title,
                    subtitle = state.subtitle,
                    note = state.note
                )

                _events.emit(ComposerEvent.ShowMessage("Postcard queued for delivery"))
            } catch (e: Exception) {
                _events.emit(
                    ComposerEvent.ShowMessage(
                        "Failed to queue postcard: ${e.localizedMessage ?: "Unknown error"}"
                    )
                )
            } finally {
                _uiState.update { it.copy(isEnqueueing = false) }
            }
        }
    }

    fun refreshRemoteStatus(silentIfUnconfigured: Boolean = true) {
        if (!DeviceConfig.isConfigured()) {
            if (!silentIfUnconfigured) {
                viewModelScope.launch {
                    _events.emit(ComposerEvent.ShowMessage("Configure AWS in DeviceConfig.kt first."))
                }
            }
            return
        }
        if (_uiState.value.isRefreshingStatus) return

        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingStatus = true) }
            try {
                val remote = withContext(Dispatchers.IO) {
                    cloudRepository.fetchLatestStatus()
                }
                if (remote != null) {
                    receiptStore.applyStatus(
                        postcardId = remote.postcardId,
                        status = remote.status,
                        timestampEpochSeconds = remote.timestampEpochSeconds
                    )
                }
            } catch (_: Exception) {
                if (!silentIfUnconfigured) {
                    _events.emit(ComposerEvent.ShowMessage("Could not refresh status from S3."))
                }
            } finally {
                _uiState.update { it.copy(isRefreshingStatus = false) }
            }
        }
    }

    private fun rerender() {
        val state = _uiState.value
        val nextBitmap = PostcardRenderer.render(
            photo = state.sourcePhoto,
            zoomFactor = state.zoomFactor,
            offsetX = state.offsetX,
            offsetY = state.offsetY,
            title = state.title,
            subtitle = state.subtitle,
            titleSizePx = state.titleSizePx,
            textColorInt = state.textColorInt
        )
        _uiState.update { it.copy(renderedPreview = nextBitmap) }
    }

    class Factory(
        private val appContext: Context,
        private val receiptStore: ReceiptStore,
        private val cloudRepository: PostcardCloudRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ComposerViewModel(appContext, receiptStore, cloudRepository) as T
        }
    }
}
