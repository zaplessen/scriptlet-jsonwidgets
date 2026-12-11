package com.example.ui.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.SensorSnapshotReader
import com.example.mcp.BackgroundHelper
import com.example.mcp.ScriptletMcpService
import com.example.ui.theme.DEFAULT_CORNER_SMOOTHING
import com.example.ui.theme.SmoothRoundedCornerShape
import kotlinx.coroutines.delay

@Composable
fun BackgroundSettingsDialog(
    onDismiss: () -> Unit,
    onStateChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val serviceRunning by ScriptletMcpService.isServiceRunning.collectAsStateWithLifecycle()

    var bgEnabled by remember { mutableStateOf(BackgroundHelper.isBackgroundEnabled(context)) }
    var batteryIgnored by remember { mutableStateOf(BackgroundHelper.isIgnoringBatteryOptimizations(context)) }
    var activityGranted by remember { mutableStateOf(BackgroundHelper.hasActivityPermission(context)) }
    var notificationsGranted by remember { mutableStateOf(BackgroundHelper.hasNotificationPermission(context)) }
    var todaySteps by remember { mutableIntStateOf(SensorSnapshotReader.getCachedTodaySteps(context)) }

    val refreshStatuses: () -> Unit = {
        bgEnabled = BackgroundHelper.isBackgroundEnabled(context)
        batteryIgnored = BackgroundHelper.isIgnoringBatteryOptimizations(context)
        activityGranted = BackgroundHelper.hasActivityPermission(context)
        notificationsGranted = BackgroundHelper.hasNotificationPermission(context)
        todaySteps = SensorSnapshotReader.getCachedTodaySteps(context)
    }

    LaunchedEffect(activityGranted, serviceRunning) {
        while (true) {
            todaySteps = SensorSnapshotReader.getCachedTodaySteps(context)
            delay(1_200L)
        }
    }

    val activityLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        activityGranted = granted
        if (granted) {
            SensorSnapshotReader.ensureContinuousTracking(context)
            if (BackgroundHelper.isBackgroundEnabled(context)) {
                ScriptletMcpService.startForegroundMcp(context)
            }
        }
        refreshStatuses()
        onStateChanged()
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted
        if (granted && BackgroundHelper.isBackgroundEnabled(context)) {
            ScriptletMcpService.startForegroundMcp(context)
        }
        refreshStatuses()
        onStateChanged()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshStatuses()
                onStateChanged()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val dialogShape = remember { SmoothRoundedCornerShape(26.dp, DEFAULT_CORNER_SMOOTHING) }
    val cardShape = remember { SmoothRoundedCornerShape(18.dp, DEFAULT_CORNER_SMOOTHING) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        shape = dialogShape,
        title = {
            Text(
                text = "фоновая работа и доступ",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = cardShape,
                    color = Color(0xFFFAFAFA),
                    border = BorderStroke(1.dp, Color(0xFFE5E5E5))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "работа в фоне",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (serviceRunning) {
                                    "активна • считает шаги и обновляет виджеты"
                                } else {
                                    "выключена • виджеты обновляются реже"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = bgEnabled,
                            onCheckedChange = { checked ->
                                bgEnabled = checked
                                if (checked) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsGranted) {
                                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        ScriptletMcpService.startForegroundMcp(context)
                                    }
                                } else {
                                    ScriptletMcpService.stopForegroundMcp(context)
                                }
                                onStateChanged()
                            },
                            modifier = Modifier.testTag("background_mode_switch")
                        )
                    }
                }

                PermissionActionCard(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "энергосбережение",
                    subtitle = if (batteryIgnored) {
                        "без ограничений • система не выгружает"
                    } else {
                        "ограничено • отключи оптимизацию батареи"
                    },
                    isDone = batteryIgnored,
                    doneLabel = "готово",
                    actionLabel = "отключить",
                    testTag = "battery_optimization_button",
                    onAction = {
                        runCatching {
                            context.startActivity(BackgroundHelper.buildBatteryOptimizationIntent(context))
                        }
                    }
                )

                PermissionActionCard(
                    icon = Icons.Rounded.DirectionsWalk,
                    title = "физическая активность",
                    subtitle = if (activityGranted) {
                        "разрешено • шагов сегодня: $todaySteps"
                    } else {
                        "нужен доступ для подсчёта шагов"
                    },
                    isDone = activityGranted,
                    doneLabel = "разрешено",
                    actionLabel = "разрешить",
                    testTag = "activity_permission_button",
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            activityLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                        }
                    }
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    PermissionActionCard(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "уведомления",
                        subtitle = if (notificationsGranted) {
                            "разрешены • виден статус фона и шагов"
                        } else {
                            "нужны для стабильной фоновой службы"
                        },
                        isDone = notificationsGranted,
                        doneLabel = "включены",
                        actionLabel = "разрешить",
                        testTag = "notification_permission_button",
                        onAction = {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    )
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
private fun PermissionActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isDone: Boolean,
    doneLabel: String,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit
) {
    val cardShape = remember { SmoothRoundedCornerShape(18.dp, DEFAULT_CORNER_SMOOTHING) }
    Surface(
        shape = cardShape,
        color = Color(0xFFFAFAFA),
        border = BorderStroke(1.dp, Color(0xFFE5E5E5))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isDone) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isDone) {
                Text(
                    text = doneLabel,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary
                )
            } else {
                FilledTonalButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag(testTag)
                ) {
                    Text(
                        text = actionLabel,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
