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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.example.ui.components.parseHexColor
import com.example.ui.theme.LocalScriptletColors
import com.example.ui.theme.SfProFontFamily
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
        summary = "если расписание или список не влезает в 2×2 или 4×2 — разбей его на страницы как вкладки или сделай вертикальный скролл. без правки кода режим можно переключать кнопкой над превью.",
        snippet = """
var w = new ListWidget();
var p1 = w.addPage("пн");
p1.addText("08:50 математика");
p1.addText("10:30 физика");

var p2 = w.addPage("вт");
p2.addText("09:00 история");

// или прокручиваемый блок:
// w.scrollable = true;
// var list = w.addScroll();
Script.setWidget(w);
        """.trimIndent()
    ),
    ApiDocEntry(
        title = "SVG и цветные иконки (addSvg / addIcon)",
        summary = "встраивай любые цветные SVG-картинки (path, circle, градиенты) и 50+ встроенных цветных иконок (sun, cloud, rain, bolt, fire, heart, chart, calendar и др.).",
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
    onUseTemplate: (ScriptTemplate) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val ext = LocalScriptletColors.current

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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "шаблоны и апи",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth()
            ) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("tab_templates")
                ) {
                    Text("шаблоны")
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("tab_api_docs")
                ) {
                    Text("апи-шпаргалка")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (selectedTab == 0) {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(StarterScripts.templates, key = { it.id }) { template ->
                        val accent = parseHexColor(template.accentHex, MaterialTheme.colorScheme.primary)
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            border = BorderStroke(1.dp, ext.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = template.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = template.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = accent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = template.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Button(
                                        onClick = { onUseTemplate(template) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("use_template_${template.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("взять шаблон")
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(template.code))
                                            scope.launch {
                                                snackbarHostState.showSnackbar("код «${template.name}» скопирован")
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "скопировать код"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(ScriptableApiDocs, key = { it.title }) { doc ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            border = BorderStroke(1.dp, ext.borderSubtle),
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
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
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
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = doc.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ext.codeGutter)
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = doc.snippet,
                                        fontFamily = SfProFontFamily,
                                        fontSize = 11.5.sp,
                                        lineHeight = 17.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
