package com.digitalpostcard.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.digitalpostcard.ble.BleConnectionState
import com.digitalpostcard.ble.BleTransferManager
import com.digitalpostcard.config.DeviceConfig
import com.digitalpostcard.log.AppLogger
import com.digitalpostcard.log.LogLevel
import com.digitalpostcard.render.DailyCardRenderer
import com.digitalpostcard.render.DailyQuote
import com.digitalpostcard.render.DailyQuoteProvider
import com.digitalpostcard.render.ImageSaver
import com.digitalpostcard.render.Rgb565Encoder
import com.digitalpostcard.work.MidnightCardWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun MainTabsScreen(
    viewModel: ComposerViewModel,
    bleManager: BleTransferManager,
    settingsStore: com.digitalpostcard.data.SettingsStore
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Edit, contentDescription = "Compose") },
                    label = { Text("Compose", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = "Daily") },
                    label = { Text("Daily", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Bluetooth, contentDescription = "BLE") },
                    label = { Text("BLE", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Rounded.Terminal, contentDescription = "Logs") },
                    label = { Text("Logs", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = "Settings") },
                    label = { Text("Settings", fontSize = 11.sp) }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> ComposerScreen(viewModel = viewModel)
                1 -> DailyPreviewTab(viewModel = viewModel)
                2 -> BleTransferTab(viewModel = viewModel, bleManager = bleManager)
                3 -> LogsTab()
                4 -> SettingsTab(settingsStore = settingsStore)
            }
        }
    }
}

@Composable
private fun DailyPreviewTab(viewModel: ComposerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now() }

    var quote by remember { mutableStateOf(DailyQuoteProvider.offlineQuoteFor(today)) }
    var datePreview by remember { mutableStateOf<Bitmap?>(null) }
    var monthPreview by remember { mutableStateOf<Bitmap?>(null) }
    var autoSyncEnabled by rememberSaveable { mutableStateOf(true) }
    var isRefreshingQuote by remember { mutableStateOf(false) }

    // Render transient previews on enter and recycle immediately on leave (no memory caching)
    LaunchedEffect(uiState.textColorInt, quote) {
        val nextDate = withContext(Dispatchers.Default) {
            DailyCardRenderer.renderDateCard(today, quote, uiState.textColorInt)
        }
        val nextMonth = withContext(Dispatchers.Default) {
            DailyCardRenderer.renderMonthCard(today, uiState.textColorInt)
        }
        val oldDate = datePreview
        val oldMonth = monthPreview
        datePreview = nextDate
        monthPreview = nextMonth
        oldDate?.takeIf { !it.isRecycled && it !== nextDate }?.recycle()
        oldMonth?.takeIf { !it.isRecycled && it !== nextMonth }?.recycle()
    }

    DisposableEffect(Unit) {
        onDispose {
            datePreview?.takeIf { !it.isRecycled }?.recycle()
            monthPreview?.takeIf { !it.isRecycled }?.recycle()
            datePreview = null
            monthPreview = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Daily Cards & Preview",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Scheduled for midnight (00:01) to S3 • Previews are transient and recycled on exit",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Midnight auto-sync toggle
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Midnight Auto-Sync", fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Generates & uploads Date + Month cards at 00:01",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoSyncEnabled,
                    onCheckedChange = { enabled ->
                        autoSyncEnabled = enabled
                        if (enabled) {
                            MidnightCardWorker.scheduleNextMidnight(context)
                        } else {
                            MidnightCardWorker.cancelSchedule(context)
                        }
                    }
                )
            }
        }

        // Quote badge & refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                color = if (quote.isFromOnline) Color(0xFFD1FAE5) else Color(0xFFFEF3C7),
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    text = if (quote.isFromOnline) "Quote: Online" else "Quote: Offline Fallback",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (quote.isFromOnline) Color(0xFF065F46) else Color(0xFF92400E),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            OutlinedButton(
                enabled = !isRefreshingQuote,
                onClick = {
                    scope.launch {
                        isRefreshingQuote = true
                        quote = withContext(Dispatchers.IO) {
                            DailyQuoteProvider.fetchForDate(today)
                        }
                        isRefreshingQuote = false
                    }
                }
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Fetch Quote")
            }
        }

        // 3-card preview pane: Day / Month / Image
        Text("Preview Pane (Day / Month / Image)", fontWeight = FontWeight.SemiBold)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PreviewCardTile(
                label = "Date Card",
                bitmap = datePreview,
                modifier = Modifier.weight(1f),
                onSave = {
                    datePreview?.let { bmp ->
                        val ok = ImageSaver.saveBitmapToGallery(context, bmp, "postcard_date_$today")
                        Toast.makeText(
                            context,
                            if (ok) "Date card saved to Pictures/DigitalPostcard" else "Save failed",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            )
            PreviewCardTile(
                label = "Month Card",
                bitmap = monthPreview,
                modifier = Modifier.weight(1f),
                onSave = {
                    monthPreview?.let { bmp ->
                        val ok = ImageSaver.saveBitmapToGallery(context, bmp, "postcard_month_$today")
                        Toast.makeText(
                            context,
                            if (ok) "Month card saved to Pictures/DigitalPostcard" else "Save failed",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            )
            PreviewCardTile(
                label = "Image Card",
                bitmap = uiState.renderedPreview,
                modifier = Modifier.weight(1f),
                onSave = {
                    uiState.renderedPreview?.let { bmp ->
                        val ok = ImageSaver.saveBitmapToGallery(context, bmp, "postcard_image")
                        Toast.makeText(
                            context,
                            if (ok) "Image card saved to Pictures/DigitalPostcard" else "Save failed",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            )
        }

        // Manual trigger button
        Button(
            onClick = {
                MidnightCardWorker.runNow(context)
                Toast.makeText(context, "Daily cards queued for S3 upload", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Generate & Upload Now (Manual Trigger)")
        }
    }
}

@Composable
private fun PreviewCardTile(
    label: String,
    bitmap: Bitmap?,
    modifier: Modifier = Modifier,
    onSave: () -> Unit
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(DeviceConfig.CARD_W.toFloat() / DeviceConfig.CARD_H.toFloat())
        ) {
            if (bitmap != null && !bitmap.isRecycled) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = label,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
        OutlinedButton(
            onClick = onSave,
            enabled = bitmap != null && !bitmap.isRecycled,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Download, contentDescription = "Save $label", modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun BleTransferTab(
    viewModel: ComposerViewModel,
    bleManager: BleTransferManager
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val bleState by bleManager.state.collectAsStateWithLifecycle()

    val requiredPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN
            )
        }
    }

    var hasBlePermissions by remember {
        mutableStateOf(
            requiredPermissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasBlePermissions = results.values.all { it }
        if (hasBlePermissions) {
            bleManager.startScan()
        } else {
            AppLogger.w("BLE", "BLE permissions denied by user")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "ESP32 Direct BLE Upload",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Service: ${DeviceConfig.BLE_SERVICE_UUID}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = FontFamily.Monospace
        )

        // Status Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "State: ${bleState.connectionState.name}",
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Connected: ${bleState.connectedDeviceName ?: "None"} • MTU: ${bleState.negotiatedMtu}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                bleState.lastStatusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (bleState.isTransferring || bleState.progress > 0f) {
                    LinearProgressIndicator(
                        progress = { bleState.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = String.format("%.1f%% • %.1f KB/s", bleState.progress * 100f, bleState.speedKbps),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }

        // Scan / Disconnect Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    if (!hasBlePermissions) {
                        permissionLauncher.launch(requiredPermissions)
                    } else if (bleState.isScanning) {
                        bleManager.stopScan()
                    } else {
                        bleManager.startScan()
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (bleState.isScanning) "Stop Scan" else "Scan ESP32")
            }
            OutlinedButton(
                onClick = { bleManager.disconnect() },
                enabled = bleState.connectionState != BleConnectionState.DISCONNECTED,
                modifier = Modifier.weight(1f)
            ) {
                Text("Disconnect")
            }
        }

        // Manual upload current composed photo postcard
        Button(
            onClick = {
                val bmp = uiState.renderedPreview
                if (bmp == null || bmp.isRecycled) {
                    Toast.makeText(context, "Compose an image postcard first", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                val bytes = Rgb565Encoder.encodeBitmapToRgb565Be(bmp)
                bleManager.uploadRgb565(bytes, slot = DeviceConfig.BLE_SLOT_IMAGE)
            },
            enabled = bleState.connectionState == BleConnectionState.READY &&
                uiState.sourcePhoto != null &&
                !bleState.isTransferring,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Rounded.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Upload Current Image via BLE")
        }

        // Discovered devices
        if (bleState.devices.isNotEmpty()) {
            Text("Discovered Devices", fontWeight = FontWeight.SemiBold)
            bleState.devices.forEach { dev ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${dev.address} • ${dev.rssi} dBm",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = { bleManager.connect(dev.device) }) {
                            Text("Connect")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogsTab() {
    val context = LocalContext.current
    val allEntries by AppLogger.entries.collectAsStateWithLifecycle()
    var selectedTag by rememberSaveable { mutableStateOf("ALL") }
    val filtered = remember(allEntries, selectedTag) {
        AppLogger.filterByTag(allEntries, selectedTag)
    }
    val listState = rememberLazyListState()

    LaunchedEffect(filtered.size) {
        if (filtered.isNotEmpty()) {
            listState.animateScrollToItem(filtered.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Verbose Logs (${filtered.size})",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Row {
                IconButton(
                    onClick = {
                        val text = filtered.joinToString("\n") { it.formatLine() }
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("DigitalPostcardLogs", text))
                        Toast.makeText(context, "Logs copied", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy logs")
                }
                IconButton(onClick = { AppLogger.clear() }) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear logs")
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AppLogger.AVAILABLE_TAGS.forEach { tag ->
                FilterChip(
                    selected = selectedTag == tag,
                    onClick = { selectedTag = tag },
                    label = { Text(tag, fontSize = 11.sp) }
                )
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF111827)
        ) {
            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No log entries yet",
                        color = Color(0xFF9CA3AF),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filtered) { entry ->
                        val color = when (entry.level) {
                            LogLevel.VERBOSE -> Color(0xFF9CA3AF)
                            LogLevel.INFO -> Color(0xFF6EE7B7)
                            LogLevel.WARN -> Color(0xFFFCD34D)
                            LogLevel.ERROR -> Color(0xFFFCA5A5)
                        }
                        Text(
                            text = entry.formatLine(),
                            color = color,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(settingsStore: com.digitalpostcard.data.SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved by settingsStore.settingsFlow.collectAsStateWithLifecycle(
        initialValue = com.digitalpostcard.data.AppSettings()
    )

    var deviceId by remember(saved.deviceId) { mutableStateOf(saved.deviceId) }
    var awsRegion by remember(saved.awsRegion) { mutableStateOf(saved.awsRegion) }
    var s3Bucket by remember(saved.s3Bucket) { mutableStateOf(saved.s3Bucket) }
    var cognitoPoolId by remember(saved.cognitoPoolId) { mutableStateOf(saved.cognitoPoolId) }
    var bleServiceUuid by remember(saved.bleServiceUuid) { mutableStateOf(saved.bleServiceUuid) }

    val draft = com.digitalpostcard.data.AppSettings(
        deviceId = deviceId,
        awsRegion = awsRegion,
        s3Bucket = s3Bucket,
        cognitoPoolId = cognitoPoolId,
        bleServiceUuid = bleServiceUuid
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "AWS & Device Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Surface(
            color = if (draft.isConfigured()) Color(0xFFD1FAE5) else Color(0xFFFEF3C7),
            shape = RoundedCornerShape(50)
        ) {
            Text(
                text = if (draft.isConfigured()) "Status: Configured" else "Status: Incomplete AWS Details",
                style = MaterialTheme.typography.labelSmall,
                color = if (draft.isConfigured()) Color(0xFF065F46) else Color(0xFF92400E),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        androidx.compose.material3.OutlinedTextField(
            value = deviceId,
            onValueChange = { deviceId = it },
            label = { Text("Device ID") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        androidx.compose.material3.OutlinedTextField(
            value = awsRegion,
            onValueChange = { awsRegion = it },
            label = { Text("AWS Region") },
            placeholder = { Text("ap-south-1") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        androidx.compose.material3.OutlinedTextField(
            value = s3Bucket,
            onValueChange = { s3Bucket = it },
            label = { Text("S3 Bucket Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        androidx.compose.material3.OutlinedTextField(
            value = cognitoPoolId,
            onValueChange = { cognitoPoolId = it },
            label = { Text("Cognito Identity Pool ID") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        androidx.compose.material3.OutlinedTextField(
            value = bleServiceUuid,
            onValueChange = { bleServiceUuid = it },
            label = { Text("BLE Service UUID (ESP32)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                scope.launch {
                    settingsStore.save(draft)
                    AppLogger.i("APP", "Saved settings (device=${draft.deviceId.trim()}, region=${draft.awsRegion.trim()}, bucket=${draft.s3Bucket.trim()})")
                    Toast.makeText(context, "Settings saved", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Save Settings")
        }
    }
}
