package com.digitalpostcard.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.digitalpostcard.config.DeviceConfig
import com.digitalpostcard.data.PostcardReceipt
import com.digitalpostcard.data.ReceiptStatus
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ComposerScreen(viewModel: ComposerViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val receipt by viewModel.receipt.collectAsStateWithLifecycle()
    val workState by viewModel.uploadWorkState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ComposerEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
            }
        }
    }

    // Notification permission state (Android 13+)
    var notificationBannerDismissed by rememberSaveable { mutableStateOf(false) }
    var hasNotificationPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    // Gallery picker (no storage permission needed)
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.onPhotoSelected(uri)
        }
    }

    // Camera capture via FileProvider
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            viewModel.onPhotoSelected(uri)
        }
    }

    fun launchCameraCapture() {
        val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
        val photoFile = File(cameraDir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile
        )
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        }
    }

    val activeColor = Color(uiState.textColorInt)

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Header & Config Warning
            Column {
                Text(
                    text = "Send a Postcard",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "240 × 320 TFT Frame • ${DeviceConfig.DEVICE_ID}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!DeviceConfig.isConfigured()) {
                Surface(
                    color = Color(0xFFFFF8E1),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = Color(0xFFD97706)
                        )
                        Text(
                            text = "Update S3_BUCKET and COGNITO_POOL_ID in DeviceConfig.kt to enable uploads.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF92400E)
                        )
                    }
                }
            }

            // 2. Last Sent Receipt Banner
            if (receipt.postcardId.isNotBlank()) {
                ReceiptBannerCard(
                    receipt = receipt,
                    workState = workState,
                    isRefreshing = uiState.isRefreshingStatus,
                    onRefreshClick = { viewModel.refreshRemoteStatus(silentIfUnconfigured = false) }
                )
            }

            // 3. Notification Permission Strip (API 33+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !hasNotificationPermission &&
                !notificationBannerDismissed
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Get alerts when your postcard is opened",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        TextButton(
                            onClick = {
                                notificationPermissionLauncher.launch(
                                    Manifest.permission.POST_NOTIFICATIONS
                                )
                            }
                        ) {
                            Text("Enable Alerts", fontSize = 12.sp)
                        }
                        TextButton(onClick = { notificationBannerDismissed = true }) {
                            Text("Hide", fontSize = 12.sp)
                        }
                    }
                }
            }

            // 4. Photo Source Buttons (Side-by-Side)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly
                            )
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Gallery")
                }

                OutlinedButton(
                    onClick = {
                        val hasCam = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasCam) {
                            launchCameraCapture()
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Camera")
                }
            }

            // 5. Interactive Live 1:1 Postcard Preview Stage
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFE5E7EB), RoundedCornerShape(16.dp))
                    .padding(vertical = 20.dp, horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                var boxWidthPx by remember { mutableStateOf(DeviceConfig.CARD_W.toFloat()) }

                Box(
                    modifier = Modifier
                        .widthIn(max = 240.dp)
                        .fillMaxWidth()
                        .aspectRatio(DeviceConfig.CARD_W.toFloat() / DeviceConfig.CARD_H.toFloat())
                        .shadow(10.dp, RoundedCornerShape(4.dp))
                        .background(Color.White)
                        .onSizeChanged { size ->
                            if (size.width > 0) {
                                boxWidthPx = size.width.toFloat()
                            }
                        }
                        .pointerInput(uiState.sourcePhoto != null) {
                            if (uiState.sourcePhoto != null) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val previewScale = (boxWidthPx / DeviceConfig.CARD_W.toFloat())
                                        .coerceAtLeast(0.1f)
                                    viewModel.onTransformGesture(
                                        zoomChange = zoom,
                                        panLogicalX = pan.x / previewScale,
                                        panLogicalY = pan.y / previewScale
                                    )
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    uiState.renderedPreview?.let { bitmap ->
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "240×320 Postcard Preview",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.FillBounds
                        )
                    }
                    if (uiState.isLoadingPhoto) {
                        CircularProgressIndicator(color = activeColor)
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Drag or pinch photo to position • Exact 240×320 preview",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF4B5563)
                )
            }

            // 6. Zoom Slider & Reset Fit
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Image Size (Zoom)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = viewModel::onResetFit) {
                        Text("Reset Fit")
                    }
                }
                Slider(
                    value = uiState.zoomFactor,
                    onValueChange = viewModel::onZoomChange,
                    valueRange = DeviceConfig.MIN_ZOOM..DeviceConfig.MAX_ZOOM,
                    enabled = uiState.sourcePhoto != null,
                    colors = SliderDefaults.colors(
                        thumbColor = activeColor,
                        activeTrackColor = activeColor
                    )
                )
            }

            // 7. Headline Text + Font-Size Slider
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = uiState.title,
                    onValueChange = viewModel::onTitleChange,
                    label = { Text("Headline") },
                    placeholder = { Text("e.g. MERRY XMAS") },
                    singleLine = true,
                    supportingText = {
                        Text("${uiState.title.length}/${DeviceConfig.MAX_TITLE_CHARS}")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Size",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = uiState.titleSizePx.toFloat(),
                        onValueChange = { viewModel.onTitleSizeChange(it.roundToInt()) },
                        valueRange = DeviceConfig.MIN_TITLE_SIZE_PX.toFloat()..DeviceConfig.MAX_TITLE_SIZE_PX.toFloat(),
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = activeColor,
                            activeTrackColor = activeColor
                        )
                    )
                    Text(
                        text = "${uiState.titleSizePx}px",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // 8. Subtitle / Location
            OutlinedTextField(
                value = uiState.subtitle,
                onValueChange = viewModel::onSubtitleChange,
                label = { Text("Subtitle / Location") },
                placeholder = { Text("e.g. CHENNAI • DEC 25") },
                singleLine = true,
                supportingText = {
                    Text("${uiState.subtitle.length}/${DeviceConfig.MAX_SUBTITLE_CHARS}")
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            // 9. Personal Note (Metadata Only)
            OutlinedTextField(
                value = uiState.note,
                onValueChange = viewModel::onNoteChange,
                label = { Text("Personal Note") },
                placeholder = { Text("Thinking of you across the miles!") },
                maxLines = 3,
                supportingText = {
                    Text("Sent as postcard note metadata (not drawn on front) • ${uiState.note.length}/${DeviceConfig.MAX_NOTE_CHARS}")
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            // 10. Text Color Swatches
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Text Color",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DeviceConfig.COLOR_SWATCHES.forEach { swatch ->
                        val selected = swatch.colorInt == uiState.textColorInt
                        val scale by animateFloatAsState(
                            targetValue = if (selected) 1.15f else 1.0f,
                            label = "swatch_scale"
                        )
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .scale(scale)
                                .clip(CircleShape)
                                .background(Color(swatch.colorInt))
                                .then(
                                    if (selected) {
                                        Modifier.border(3.dp, Color(0xFF111827), CircleShape)
                                    } else {
                                        Modifier.border(1.dp, Color(0x33000000), CircleShape)
                                    }
                                )
                                .clickable { viewModel.onColorSelected(swatch.colorInt) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            // 11. Primary CTA Button
            Button(
                onClick = viewModel::onSendClicked,
                enabled = uiState.sourcePhoto != null && !uiState.isEnqueueing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = activeColor,
                    contentColor = Color.White
                )
            ) {
                if (uiState.isEnqueueing) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Preparing Postcard...")
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Send to Postcard Frame",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ReceiptBannerCard(
    receipt: PostcardReceipt,
    workState: WorkInfo.State?,
    isRefreshing: Boolean,
    onRefreshClick: () -> Unit
) {
    val (pillBg, pillFg, pillIcon) = when (receipt.status) {
        ReceiptStatus.QUEUED -> Triple(Color(0xFFFEF3C7), Color(0xFF92400E), Icons.Rounded.Schedule)
        ReceiptStatus.UPLOADED -> Triple(Color(0xFFDBEAFE), Color(0xFF1E40AF), Icons.Rounded.CloudDone)
        ReceiptStatus.DELIVERED -> Triple(Color(0xFFD1FAE5), Color(0xFF065F46), Icons.Rounded.CheckCircle)
        ReceiptStatus.SEEN -> Triple(Color(0xFFDCEEEB), Color(0xFF0E4743), Icons.Rounded.DoneAll)
    }

    val label = listOf(receipt.title, receipt.subtitle)
        .filter { it.isNotBlank() }
        .joinToString(" • ")
        .ifBlank { receipt.postcardId }

    val formattedTime = remember(receipt.updatedAt) {
        if (receipt.updatedAt <= 0L) "" else {
            SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                .format(Date(receipt.updatedAt * 1000L))
        }
    }

    val workerHint = when (workState) {
        WorkInfo.State.ENQUEUED -> "Waiting for network..."
        WorkInfo.State.RUNNING -> "Uploading..."
        else -> null
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Last Sent: $label",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = pillBg,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = pillIcon,
                                contentDescription = null,
                                tint = pillFg,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = receipt.status.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = pillFg,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (formattedTime.isNotEmpty()) {
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (workerHint != null && receipt.status == ReceiptStatus.QUEUED) {
                    Text(
                        text = workerHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB45309)
                    )
                }
                if (!receipt.lastError.isNullOrBlank()) {
                    Text(
                        text = receipt.lastError,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB91C1C)
                    )
                }
            }

            IconButton(
                onClick = onRefreshClick,
                enabled = !isRefreshing
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh status"
                    )
                }
            }
        }
    }
}
