package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.Uri
import androidx.compose.material.icons.rounded.Hub
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.ConsoleLevel
import com.example.engine.SensorSnapshotReader
import com.example.engine.WidgetGridSize
import com.example.engine.WidgetOverflowMode
import com.example.mcp.BackgroundHelper
import com.example.mcp.ScriptletMcpService
import com.example.ui.components.CodeEditorField
import com.example.ui.components.MargyCodeSheet
import com.example.ui.components.WidgetPreviewStage
import com.example.ui.theme.LocalScriptletColors
import com.example.ui.theme.SfProFontFamily
import com.example.viewmodel.EditorUiState
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    state: EditorUiState,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onInsertSnippet: (String) -> Unit,
    onSelectGridSize: (WidgetGridSize) -> Unit,
    onParameterChange: (String) -> Unit,
    onRun: () -> Unit,
    onSave: () -> Unit,
    onToggleConsole: () -> Unit,
    onToggleWallpaper: () -> Unit,
    onPinWidget: () -> Unit,
    onDismissBanner: () -> Unit,
    onOpenAiSheet: (String?) -> Unit,
    onCloseAiSheet: () -> Unit,
    onAiPromptChange: (String) -> Unit,
    onAddAiUris: (List<Uri>) -> Unit,
    onRemoveAiAttachment: (String) -> Unit,
    onTriggerWidgetAction: (String) -> Unit,
    onToggleLivePreview: () -> Unit,
    onRefreshLivePreview: () -> Unit,
    onCycleOverflowMode: () -> Unit,
    onSyncOverflowMode: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val ext = LocalScriptletColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    var showPreview by remember { mutableStateOf(true) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showParamDialog by remember { mutableStateOf(false) }
    var showGridPicker by remember { mutableStateOf(false) }

    var hasActivityPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACTIVITY_RECOGNITION
                ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var isIgnoringBattery by remember {
        mutableStateOf(BackgroundHelper.isIgnoringBatteryOptimizations(context))
    }
    val isServiceRunning by ScriptletMcpService.isServiceRunning.collectAsStateWithLifecycle()

    val activityPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasActivityPermission = granted
        if (granted) {
            SensorSnapshotReader.ensureContinuousTracking(context)
            if (BackgroundHelper.isBackgroundEnabled(context)) {
                ScriptletMcpService.startForegroundMcp(context)
            }
            onRun()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isIgnoringBattery = BackgroundHelper.isIgnoringBatteryOptimizations(context)
                val nowGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACTIVITY_RECOGNITION
                    ) == PackageManager.PERMISSION_GRANTED
                if (nowGranted != hasActivityPermission) {
                    hasActivityPermission = nowGranted
                    if (nowGranted) {
                        SensorSnapshotReader.ensureContinuousTracking(context)
                        if (BackgroundHelper.isBackgroundEnabled(context)) {
                            ScriptletMcpService.startForegroundMcp(context)
                        }
                        onRun()
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val usesActivityApi = remember(state.code) {
        state.code.contains("Activity.") ||
            state.code.contains("Sensors.steps") ||
            state.code.contains("Sensors.stepCounter") ||
            state.code.contains("Sensors.stepDetector") ||
            state.code.contains("Sensors.activity")
    }

    LaunchedEffect(state.scriptId) {
        if (state.scriptId > 0L) {
            onSyncOverflowMode(state.scriptId)
        }
    }

    LaunchedEffect(
        state.isLivePreview,
        state.scriptId,
        state.code.isNotBlank()
    ) {
        if (state.isLivePreview && state.code.isNotBlank()) {
            while (true) {
                delay(750L)
                onRefreshLivePreview()
            }
        }
    }

    LaunchedEffect(state.statusBanner) {
        val msg = state.statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onDismissBanner()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "назад"
                        )
                    }
                },
                title = {
                    Column(
                        modifier = Modifier
                            .clickable { showRenameDialog = true }
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = state.name.ifBlank { "безымянный виджет" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (state.hasUnsavedChanges) "не сохранено" else "сохранено",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onOpenAiSheet(null) },
                        modifier = Modifier.testTag("editor_ai_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = "margycode mcp",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = {
                            val pasted = clipboard.getText()?.text
                            if (!pasted.isNullOrBlank()) {
                                onCodeChange(pasted)
                                onRun()
                            }
                        },
                        modifier = Modifier.testTag("editor_paste_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = "вставить код из буфера"
                        )
                    }
                    IconButton(
                        onClick = onSave,
                        modifier = Modifier.testTag("editor_save_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "сохранить скрипт"
                        )
                    }
                    Button(
                        onClick = {
                            if (usesActivityApi && !hasActivityPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                            }
                            onRun()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .testTag("run_script_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("пуск", maxLines = 1, softWrap = false)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            val isWide = maxWidth >= 760.dp

            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.56f)
                            .fillMaxHeight()
                    ) {
                        CodeEditorField(
                            code = state.code,
                            onCodeChange = onCodeChange,
                            onInsertSnippet = onInsertSnippet,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        ConsolePanel(
                            state = state,
                            maxLogHeight = if (isImeVisible) 76.dp else 150.dp,
                            onToggle = onToggleConsole,
                            onFixWithAi = {
                                onOpenAiSheet("почини ошибку в этом коде и объясни кратко что было не так")
                            }
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(0.44f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PreviewControlRow(
                            selectedGridSize = state.selectedGridSize,
                            overflowMode = state.overflowMode,
                            lightWallpaper = state.lightWallpaper,
                            isLivePreview = state.isLivePreview,
                            onOpenGridPicker = { showGridPicker = true },
                            onSelectGridSize = onSelectGridSize,
                            onCycleOverflowMode = onCycleOverflowMode,
                            onToggleWallpaper = onToggleWallpaper,
                            onToggleLivePreview = onToggleLivePreview,
                            onOpenParam = { showParamDialog = true },
                            onPinWidget = onPinWidget
                        )
                        if (usesActivityApi) {
                            when {
                                !hasActivityPermission -> {
                                    EditorActionBanner(
                                        icon = Icons.Rounded.DirectionsWalk,
                                        text = "нужен доступ к физической активности для шагомера",
                                        actionLabel = "разрешить",
                                        testTag = "grant_activity_permission_button",
                                        onActionClick = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                                activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                            }
                                        }
                                    )
                                }
                                !isIgnoringBattery -> {
                                    EditorActionBanner(
                                        icon = Icons.Rounded.BatteryChargingFull,
                                        text = "отключи экономию батареи, чтобы шаги считались в фоне",
                                        actionLabel = "отключить",
                                        testTag = "editor_battery_optimization_button",
                                        onActionClick = {
                                            runCatching {
                                                context.startActivity(BackgroundHelper.buildBatteryOptimizationIntent(context))
                                            }
                                        }
                                    )
                                }
                                !isServiceRunning -> {
                                    EditorActionBanner(
                                        icon = Icons.Rounded.Sync,
                                        text = "включи фон, чтобы шаги считались непрерывно",
                                        actionLabel = "включить",
                                        testTag = "editor_start_background_button",
                                        onActionClick = {
                                            ScriptletMcpService.startForegroundMcp(context)
                                        }
                                    )
                                }
                            }
                        }
                        WidgetPreviewStage(
                            spec = state.executionResult?.widget,
                            gridSize = state.selectedGridSize,
                            isRunning = state.isRunning,
                            error = state.executionResult?.error,
                            lightWallpaper = state.lightWallpaper,
                            overflowOverride = state.overflowMode.takeIf { it != WidgetOverflowMode.AUTO },
                            onTriggerAction = onTriggerWidgetAction,
                            onRefreshRequested = onRun,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    // Preview toggle + 1x1..5x5 Size picker + Pin button bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val previewShownNow = showPreview && !isImeVisible
                        IconButton(
                            onClick = {
                                if (isImeVisible) {
                                    focusManager.clearFocus()
                                    showPreview = true
                                } else {
                                    showPreview = !showPreview
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (previewShownNow) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (previewShownNow) "скрыть превью" else "показать превью",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        FilterChip(
                            selected = true,
                            onClick = { showGridPicker = true },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.GridView,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = "сетка ${state.selectedGridSize.displayLabel}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            modifier = Modifier.testTag("grid_size_picker_button")
                        )

                        QuickGridPresets.forEach { preset ->
                            if (preset != state.selectedGridSize) {
                                FilterChip(
                                    selected = false,
                                    onClick = { onSelectGridSize(preset) },
                                    label = {
                                        Text(
                                            text = preset.displayLabel,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                )
                            }
                        }

                        FilterChip(
                            selected = state.overflowMode != WidgetOverflowMode.AUTO,
                            onClick = onCycleOverflowMode,
                            leadingIcon = {
                                Icon(
                                    imageVector = if (state.overflowMode == WidgetOverflowMode.SCROLL) {
                                        Icons.Rounded.SwapVert
                                    } else {
                                        Icons.Rounded.ViewCarousel
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = state.overflowMode.label,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            modifier = Modifier.testTag("overflow_mode_button")
                        )

                        IconButton(
                            onClick = onToggleLivePreview,
                            modifier = Modifier.testTag("live_preview_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Autorenew,
                                contentDescription = "живое обновление датчиков и времени",
                                tint = if (state.isLivePreview) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        IconButton(
                            onClick = { showParamDialog = true }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "параметр виджета",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = onToggleWallpaper
                        ) {
                            Icon(
                                imageVector = if (state.lightWallpaper) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                                contentDescription = "переключить фон превью",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        FilledTonalButton(
                            onClick = onPinWidget,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .widthIn(min = 104.dp)
                                .testTag("pin_widget_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "на экран",
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (usesActivityApi) {
                        when {
                            !hasActivityPermission -> {
                                EditorActionBanner(
                                    icon = Icons.Rounded.DirectionsWalk,
                                    text = "нужен доступ к физической активности для шагомера",
                                    actionLabel = "разрешить",
                                    testTag = "grant_activity_permission_button",
                                    onActionClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                            activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                        }
                                    },
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            !isIgnoringBattery -> {
                                EditorActionBanner(
                                    icon = Icons.Rounded.BatteryChargingFull,
                                    text = "отключи экономию батареи, чтобы шаги считались в фоне",
                                    actionLabel = "отключить",
                                    testTag = "editor_battery_optimization_button",
                                    onActionClick = {
                                        runCatching {
                                            context.startActivity(BackgroundHelper.buildBatteryOptimizationIntent(context))
                                        }
                                    },
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            !isServiceRunning -> {
                                EditorActionBanner(
                                    icon = Icons.Rounded.Sync,
                                    text = "включи фон, чтобы шаги считались непрерывно",
                                    actionLabel = "включить",
                                    testTag = "editor_start_background_button",
                                    onActionClick = {
                                        ScriptletMcpService.startForegroundMcp(context)
                                    },
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = showPreview && !isImeVisible) {
                        WidgetPreviewStage(
                            spec = state.executionResult?.widget,
                            gridSize = state.selectedGridSize,
                            isRunning = state.isRunning,
                            error = state.executionResult?.error,
                            lightWallpaper = state.lightWallpaper,
                            overflowOverride = state.overflowMode.takeIf { it != WidgetOverflowMode.AUTO },
                            onTriggerAction = onTriggerWidgetAction,
                            onRefreshRequested = onRun,
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                        )
                    }

                    CodeEditorField(
                        code = state.code,
                        onCodeChange = onCodeChange,
                        onInsertSnippet = onInsertSnippet,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    ConsolePanel(
                        state = state,
                        maxLogHeight = if (isImeVisible) 84.dp else 150.dp,
                        onToggle = onToggleConsole,
                        onFixWithAi = {
                            onOpenAiSheet("почини ошибку в этом коде и объясни кратко что было не так")
                        }
                    )
                }
            }
        }
    }

    if (showRenameDialog) {
        var draftName by remember(state.name) { mutableStateOf(state.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("переименовать скрипт") },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    label = { Text("название скрипта") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onNameChange(draftName)
                        showRenameDialog = false
                    }
                ) {
                    Text("окей")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("отмена")
                }
            }
        )
    }

    if (showParamDialog) {
        var draftParam by remember(state.widgetParameter) { mutableStateOf(state.widgetParameter) }
        AlertDialog(
            onDismissRequest = { showParamDialog = false },
            title = { Text("параметр виджета") },
            text = {
                Column {
                    Text(
                        text = "дополнительное значение для виджета",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = draftParam,
                        onValueChange = { draftParam = it },
                        singleLine = true,
                        placeholder = { Text("например, москва или torvalds/linux") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onParameterChange(draftParam)
                        showParamDialog = false
                        onRun()
                    }
                ) {
                    Text("применить и пуск")
                }
            },
            dismissButton = {
                TextButton(onClick = { showParamDialog = false }) {
                    Text("отмена")
                }
            }
        )
    }

    if (showGridPicker) {
        GridSizePickerDialog(
            currentSize = state.selectedGridSize,
            onSelect = { size ->
                onSelectGridSize(size)
                showGridPicker = false
            },
            onDismiss = { showGridPicker = false }
        )
    }

    if (state.isAiSheetOpen) {
        MargyCodeSheet(
            prompt = state.aiPrompt,
            attachments = state.aiAttachments,
            isParsingAttachment = state.aiIsParsingAttachment,
            currentCode = state.code,
            scriptId = state.scriptId,
            selectedFamily = state.selectedFamily,
            selectedGridSize = state.selectedGridSize,
            lastExecution = state.executionResult,
            onDismiss = onCloseAiSheet,
            onPromptChange = onAiPromptChange,
            onAddUris = onAddAiUris,
            onRemoveAttachment = onRemoveAiAttachment
        )
    }
}

private val QuickGridPresets = listOf(
    WidgetGridSize(2, 2),
    WidgetGridSize(4, 2),
    WidgetGridSize(3, 4),
    WidgetGridSize(4, 3),
    WidgetGridSize(4, 4)
)

@Composable
private fun GridSizePickerDialog(
    currentSize: WidgetGridSize,
    onSelect: (WidgetGridSize) -> Unit,
    onDismiss: () -> Unit
) {
    val active = currentSize.coerced
    val allPresets = listOf(
        WidgetGridSize(1, 1),
        WidgetGridSize(2, 2),
        WidgetGridSize(3, 2),
        WidgetGridSize(3, 4),
        WidgetGridSize(4, 2),
        WidgetGridSize(4, 3),
        WidgetGridSize(4, 4),
        WidgetGridSize(5, 2),
        WidgetGridSize(5, 5)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "размер сетки",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "${active.cols} × ${active.rows}",
                        color = MaterialTheme.colorScheme.primary,
                        fontFamily = SfProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "нажми на нужную ячейку от 1×1 до 5×5 (ширина × высота):",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    for (r in 1..5) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            for (c in 1..5) {
                                val highlighted = c <= active.cols && r <= active.rows
                                val isCorner = c == active.cols && r == active.rows
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            when {
                                                isCorner -> MaterialTheme.colorScheme.primary
                                                highlighted -> MaterialTheme.colorScheme.primaryContainer
                                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                            }
                                        )
                                        .border(
                                            width = if (highlighted) 1.5.dp else 1.dp,
                                            color = if (highlighted) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                            },
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable { onSelect(WidgetGridSize(c, r)) }
                                        .testTag("grid_cell_${c}x${r}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${c}×${r}",
                                        fontSize = 10.5.sp,
                                        fontFamily = SfProFontFamily,
                                        fontWeight = if (isCorner) FontWeight.Bold else FontWeight.Medium,
                                        color = when {
                                            isCorner -> MaterialTheme.colorScheme.onPrimary
                                            highlighted -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    allPresets.forEach { preset ->
                        FilterChip(
                            selected = active == preset,
                            onClick = { onSelect(preset) },
                            label = {
                                Text(
                                    text = preset.displayLabel,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("готово")
            }
        }
    )
}

@Composable
private fun PreviewControlRow(
    selectedGridSize: WidgetGridSize,
    overflowMode: WidgetOverflowMode,
    lightWallpaper: Boolean,
    isLivePreview: Boolean,
    onOpenGridPicker: () -> Unit,
    onSelectGridSize: (WidgetGridSize) -> Unit,
    onCycleOverflowMode: () -> Unit,
    onToggleWallpaper: () -> Unit,
    onToggleLivePreview: () -> Unit,
    onOpenParam: () -> Unit,
    onPinWidget: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = true,
            onClick = onOpenGridPicker,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.GridView,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
            },
            label = {
                Text(
                    text = "сетка ${selectedGridSize.displayLabel}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        )
        QuickGridPresets.forEach { preset ->
            if (preset != selectedGridSize) {
                FilterChip(
                    selected = false,
                    onClick = { onSelectGridSize(preset) },
                    label = {
                        Text(
                            text = preset.displayLabel,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                )
            }
        }
        FilterChip(
            selected = overflowMode != WidgetOverflowMode.AUTO,
            onClick = onCycleOverflowMode,
            leadingIcon = {
                Icon(
                    imageVector = if (overflowMode == WidgetOverflowMode.SCROLL) {
                        Icons.Rounded.SwapVert
                    } else {
                        Icons.Rounded.ViewCarousel
                    },
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
            },
            label = { Text(overflowMode.label, fontSize = 12.sp, maxLines = 1, softWrap = false) }
        )
        IconButton(onClick = onToggleLivePreview) {
            Icon(
                imageVector = Icons.Rounded.Autorenew,
                contentDescription = "живое обновление датчиков и времени",
                tint = if (isLivePreview) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        IconButton(onClick = onOpenParam) {
            Icon(Icons.Rounded.Tune, contentDescription = "параметр виджета")
        }
        IconButton(onClick = onToggleWallpaper) {
            Icon(
                imageVector = if (lightWallpaper) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                contentDescription = "переключить фон превью"
            )
        }
        Button(
            onClick = onPinWidget,
            modifier = Modifier
                .widthIn(min = 108.dp)
                .testTag("pin_widget_button")
        ) {
            Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("на экран", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun ConsolePanel(
    state: EditorUiState,
    maxLogHeight: Dp = 150.dp,
    onToggle: () -> Unit,
    onFixWithAi: () -> Unit
) {
    val ext = LocalScriptletColors.current
    val result = state.executionResult
    val logCount = result?.logs?.size ?: 0
    val hasError = result?.error != null

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ext.codeBackground,
        border = BorderStroke(
            1.dp,
            if (hasError) MaterialTheme.colorScheme.error.copy(alpha = 0.7f) else ext.borderSubtle
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        hasError -> "консоль • ошибка на строке ${result?.error?.lineNumber ?: "?"}"
                        result != null -> "консоль • сообщений: $logCount"
                        else -> "консоль"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (hasError) {
                    TextButton(
                        onClick = onFixWithAi,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.heightIn(min = 28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("в margycode", fontSize = 11.sp)
                    }
                }
                Icon(
                    imageVector = if (state.isConsoleExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                    contentDescription = "свернуть или раскрыть консоль",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = state.isConsoleExpanded) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp, max = maxLogHeight)
                        .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                        .background(ext.consoleDrawerBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (result?.error != null) {
                        item(key = "err") {
                            Text(
                                text = "✖ ${result.error.message}" +
                                    (result.error.lineSource?.let { "\n  ↳ $it" } ?: ""),
                                fontFamily = SfProFontFamily,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (result == null || (result.logs.isEmpty() && result.error == null)) {
                        item(key = "empty_logs") {
                            Text(
                                text = "здесь появятся сообщения из console.log(...)",
                                fontFamily = SfProFontFamily,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(result.logs) { entry ->
                            val color = when (entry.level) {
                                ConsoleLevel.INFO -> MaterialTheme.colorScheme.onSurface
                                ConsoleLevel.WARN -> ext.warning
                                ConsoleLevel.ERROR -> MaterialTheme.colorScheme.error
                            }
                            Text(
                                text = "> ${entry.message}",
                                fontFamily = SfProFontFamily,
                                fontSize = 11.5.sp,
                                color = color
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorActionBanner(
    icon: ImageVector,
    text: String,
    actionLabel: String,
    testTag: String,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onActionClick,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.testTag(testTag)
            ) {
                Text(
                    text = actionLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

