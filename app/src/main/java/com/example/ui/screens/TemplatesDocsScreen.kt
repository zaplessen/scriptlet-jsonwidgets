package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.ScriptTemplate
import com.example.data.StarterScripts
import com.example.engine.WidgetGridSize
import com.example.engine.WidgetSpec
import com.example.ui.components.BackgroundSettingsDialog
import com.example.ui.components.LocalLiquidGlassBackdrop
import com.example.ui.components.MinimalistAppHeader
import com.example.ui.components.MinimalistShowcaseCard
import com.example.ui.components.MinimalistVerticalScrollbar
import com.example.ui.components.liquidGlassBackdropSource
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.theme.DEFAULT_CORNER_SMOOTHING
import com.example.ui.theme.SfProFontFamily
import com.example.ui.theme.SmoothRoundedCornerShape
import com.example.viewmodel.ScriptletViewModel
import kotlinx.coroutines.launch

private data class ApiDocEntry(
    val title: String,
    val summary: String,
    val snippet: String
)

private val ScriptableApiDocs = listOf(
    ApiDocEntry(
        title = "ListWidget",
        summary = "главный контейнер любого виджета. тут задаются цвет фона, отступы, интервалы и ссылка при тапе.",
        snippet = """
const w = new ListWidget();
w.backgroundColor = new Color("#FFFFFF");
w.setPadding(14, 16, 14, 16);
w.url = "https://news.ycombinator.com";
Script.setWidget(w);
        """.trimIndent()
    ),
    ApiDocEntry(
        title = "WidgetStack и разметка",
        summary = "вложенные горизонтальные и вертикальные стеки со скруглением, фоном, отступами и addSpacer().",
        snippet = """
const row = w.addStack();
row.layoutHorizontally();
row.centerAlignContent();
row.backgroundColor = new Color("#1E293B");
row.cornerRadius = 12;
row.setPadding(8, 12, 8, 12);
row.addText("слева");
row.addSpacer();
row.addText("справа");
        """.trimIndent()
    ),
    ApiDocEntry(
        title = "WidgetText, Font и Color",
        summary = "настройка текста: Font.boldSystemFont(size), моноширинный шрифт, Color('#hex', alpha) и Color.dynamic(light, dark).",
        snippet = """
const t = w.addText("статус: норм");
t.font = Font.boldMonospacedSystemFont(15);
t.textColor = new Color("#34D399");
t.centerAlignText();
        """.trimIndent()
    ),
    ApiDocEntry(
        title = "Request (HTTP и JSON)",
        summary = "ходит в любые rest api через new Request(url). умеет headers, method, body, loadJSON() и loadString().",
        snippet = """
const req = new Request("https://api.coinbase.com/v2/prices/BTC-USD/spot");
const json = await req.loadJSON();
w.addText("$" + json.data.amount);
        """.trimIndent()
    ),
    ApiDocEntry(
        title = "ProgressBar и Chip (Android)",
        summary = "встроенные штуки для прогресс-баров, батареи, счётчиков воды и статусных чипсов.",
        snippet = """
w.addChip("лайв", new Color("#064E3B"), new Color("#34D399"));
const bar = w.addProgress(72, 100);
bar.color = new Color("#38BDF8");
bar.trackColor = new Color("#1E293B");
        """.trimIndent()
    ),
    ApiDocEntry(
        title = "WidgetButton (кнопки)",
        summary = "кликабельные кнопки на превью и на рабочем столе. умеют менять данные в Storage, считать нажатия или открывать ссылки.",
        snippet = """
var count = Number(Storage.get("cnt") || 0);
var btn = row.addButton("+1", function() {
  Storage.set("cnt", count + 1);
});
btn.backgroundColor = new Color("#007AFF");
btn.textColor = Color.white();
btn.cornerRadius = 10;
        """.trimIndent()
    ),
    ApiDocEntry(
        title = "Sensors (датчики)",
        summary = "акселерометр, гироскоп, компас, свет, давление, приближение, шагомер и наклон телефона.",
        snippet = """
var acc = Sensors.accelerometer();
var comp = Sensors.compass();
var lux = Sensors.lux();
var st = Sensors.steps();
w.addText("X: " + acc.x + " Y: " + acc.y + " Z: " + acc.z);
w.addText("шаги: " + st.today + " • компас: " + comp.degrees + "°");
        """.trimIndent()
    ),
    ApiDocEntry(
        title = "Activity (шаги и активность)",
        summary = "шагомер за сегодня и с загрузки, дистанция, калории, активные минуты, темп (шаг/мин) и статус: покой, ходьба или бег.",
        snippet = """
var a = Activity.summary();
w.addText("шагов сегодня: " + a.today + " / " + a.goal);
w.addText(a.stateName + " • " + a.distanceKm + " км • " + a.calories + " ккал");
w.addText("темп: " + a.cadence + " ш/мин • с загрузки: " + a.sinceBoot);
        """.trimIndent()
    ),
    ApiDocEntry(
        title = "Time (время и таймеры)",
        summary = "подсчёт времени до или после даты, секундомер с кнопками, день недели, прогресс дня и форматирование.",
        snippet = """
var left = Time.until("18:00");
var t = Time.timerElapsed("work");
w.addText(Time.weekdayName() + " • " + Time.format("HH:mm:ss"));
w.addText("до 18:00: " + left.formatted + " • таймер: " + t.formatted);
w.addButton("старт", function() { Time.timerStart("work"); });
        """.trimIndent()
    ),
    ApiDocEntry(
        title = "Device, память и сеть",
        summary = "заряд и температура батареи, оперативка, свободная память, тип сети, яркость, звук и вибрация.",
        snippet = """
var pct = Math.round(Device.batteryLevel() * 100);
var ram = Device.ramUsedPercent();
var net = Device.networkType();
w.addText(pct + "% • RAM " + ram + "% • " + net);
        """.trimIndent()
    ),
    ApiDocEntry(
        title = "Страницы и скролл (addPage / addScroll)",
        summary = "если расписание или список не влезает в 2×2 или 4×2 — разбей его на страницы как вкладки или сделай вертикальный скролл.",
        snippet = """
var w = new ListWidget();
var p1 = w.addPage("пн");
p1.addText("08:50 математика");
p1.addText("10:30 физика");

var p2 = w.addPage("вт");
p2.addText("09:00 история");
Script.setWidget(w);
        """.trimIndent()
    ),
    ApiDocEntry(
        title = "SVG и цветные иконки (addSvg / addIcon)",
        summary = "встраивай любые цветные SVG-картинки и 50+ встроенных цветных иконок (sun, cloud, rain, bolt, fire, heart, chart, calendar и др.).",
        snippet = """
var row = w.addStack();
row.layoutHorizontally();
row.centerAlignContent();
row.addIcon("sun", 28);
row.addIcon("heart", new Color("#EF4444"), 24);
row.addSvg('<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9" fill="#38BDF8"/></svg>', 26, 26);
        """.trimIndent()
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatesDocsScreen(
    cardPreviews: Map<String, WidgetSpec?>,
    loadingPreviewKeys: Set<String> = emptySet(),
    onUseTemplate: (ScriptTemplate) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var showApiSheet by remember { mutableStateOf(false) }
    var showBackgroundDialog by remember { mutableStateOf(false) }

    var hasActivityPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACTIVITY_RECOGNITION
                ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val activityPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasActivityPerm = granted
        scope.launch {
            snackbarHostState.showSnackbar(
                if (granted) "доступ к шагам и физ. активности разрешён" else "доступ к физ. активности отклонён"
            )
        }
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasActivityPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACTIVITY_RECOGNITION
                    ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val listBackdropState = rememberLiquidGlassBackdropState()
    val shellBackdrop = LocalLiquidGlassBackdrop.current

    LaunchedEffect(listState, listBackdropState, shellBackdrop) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect {
                listBackdropState.notifyScrolled()
                shellBackdrop?.notifyScrolled()
            }
    }

    LaunchedEffect(cardPreviews.size, listBackdropState, shellBackdrop) {
        listBackdropState.notifyScrolled()
        shellBackdrop?.notifyScrolled()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
            .statusBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropSource(listBackdropState),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 76.dp,
                    bottom = 124.dp
                ),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                items(StarterScripts.templates, key = { it.id }) { template ->
                    val previewKey = ScriptletViewModel.templatePreviewKey(template.id)
                    val previewSpec = cardPreviews[previewKey]
                    val gridSize = WidgetGridSize.parse(template.defaultSize)

                    MinimalistShowcaseCard(
                        title = template.name,
                        description = template.description,
                        previewSpec = previewSpec,
                        gridSize = gridSize,
                        fallbackPreviewLabel = "предпросмотр\nшаблона",
                        isPreviewLoading = previewSpec == null && previewKey in loadingPreviewKeys,
                        onClick = { onUseTemplate(template) },
                        modifier = Modifier.testTag("use_template_${template.id}"),
                        topTrailingSlot = {
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(template.code))
                                    scope.launch {
                                        snackbarHostState.showSnackbar("код «${template.name}» скопирован")
                                    }
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "скопировать код",
                                    tint = Color(0xFFB4B4BA),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    )
                }
            }

            MinimalistVerticalScrollbar(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(end = 6.dp, top = 74.dp, bottom = 108.dp)
            )
        }

        MinimalistAppHeader(
            title = "скриптлет",
            headerBackdrop = listBackdropState,
            leadingAction = {
                IconButton(onClick = { showBackgroundDialog = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "фоновая работа и разрешения",
                        tint = Color(0xFF52525B),
                        modifier = Modifier.size(20.dp)
                    )
                }
            },
            trailingAction = {
                IconButton(
                    onClick = { showApiSheet = true },
                    modifier = Modifier.testTag("tab_api_docs")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = "апи-шпаргалка",
                        tint = Color(0xFF111111),
                        modifier = Modifier.size(21.dp)
                    )
                }
            },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 90.dp)
        )
    }

    if (showApiSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        val docCardShape = remember { SmoothRoundedCornerShape(20.dp, DEFAULT_CORNER_SMOOTHING) }
        val snippetShape = remember { SmoothRoundedCornerShape(14.dp, DEFAULT_CORNER_SMOOTHING) }

        ModalBottomSheet(
            onDismissRequest = { showApiSheet = false },
            sheetState = sheetState,
            containerColor = Color.White,
            shape = SmoothRoundedCornerShape(
                topStart = 28.dp,
                topEnd = 28.dp,
                cornerSmoothing = DEFAULT_CORNER_SMOOTHING
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
            ) {
                Text(
                    text = "апи-шпаргалка",
                    fontFamily = SfProFontFamily,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF111111),
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 28.dp)
                ) {
                    items(ScriptableApiDocs, key = { it.title }) { doc ->
                        Surface(
                            shape = docCardShape,
                            color = Color(0xFFFAFAFA),
                            border = BorderStroke(1.dp, Color(0xFFE5E5E5)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = doc.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF111111),
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(doc.snippet))
                                            scope.launch {
                                                snackbarHostState.showSnackbar("сниппет ${doc.title} скопирован")
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "скопировать сниппет ${doc.title}",
                                            tint = Color(0xFF71717A),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = doc.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF6B7280)
                                )
                                if (doc.title.startsWith("Activity")) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    FilterChip(
                                        selected = hasActivityPerm,
                                        onClick = {
                                            if (!hasActivityPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                                activityPermLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                            }
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (hasActivityPerm) {
                                                    Icons.Rounded.CheckCircle
                                                } else {
                                                    Icons.Rounded.DirectionsWalk
                                                },
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = if (hasActivityPerm) {
                                                    "доступ к физ. активности разрешён"
                                                } else {
                                                    "разрешить доступ к физ. активности"
                                                },
                                                fontSize = 12.sp
                                            )
                                        },
                                        modifier = Modifier.testTag("docs_activity_permission_chip")
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(snippetShape)
                                        .background(Color(0xFFF1F1F3))
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = doc.snippet,
                                        fontFamily = SfProFontFamily,
                                        fontSize = 11.5.sp,
                                        lineHeight = 17.sp,
                                        color = Color(0xFF111111)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBackgroundDialog) {
        BackgroundSettingsDialog(
            onDismiss = { showBackgroundDialog = false }
        )
    }
}
