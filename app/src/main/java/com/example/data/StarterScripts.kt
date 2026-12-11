package com.example.data

import com.example.data.model.WidgetScript

data class ScriptTemplate(
    val id: String,
    val name: String,
    val description: String,
    val category: String,
    val accentHex: String,
    val defaultSize: String,
    val code: String
)

object StarterScripts {
    val templates: List<ScriptTemplate> = listOf(
        ScriptTemplate(
            id = "device_pulse",
            name = "пульс трубы",
            description = "живой процент заряда, статус розетки, моделька телефона и часики.",
            category = "система",
            accentHex = "#007AFF",
            defaultSize = "medium",
            code = """
// виджет совместимый со scriptable
const w = new ListWidget();
w.backgroundColor = new Color("#0F172A");
w.setPadding(14, 16, 14, 16);

const header = w.addStack();
header.layoutHorizontally();
header.centerAlignContent();

const title = header.addText("пульс трубы");
title.font = Font.boldSystemFont(11);
title.textColor = new Color("#38BDF8");

header.addSpacer();

header.addChip(
  Device.isCharging() ? "на проводе" : "на батарее",
  new Color("#1E293B"),
  Device.isCharging() ? new Color("#34D399") : new Color("#38BDF8")
);

w.addSpacer(8);

const pct = Math.round(Device.batteryLevel() * 100);
const row = w.addStack();
row.layoutHorizontally();
row.bottomAlignContent();

const pctText = row.addText(pct + "%");
pctText.font = Font.boldSystemFont(32);
pctText.textColor = new Color("#F8FAFC");

row.addSpacer(8);

const modelText = row.addText(Device.model());
modelText.font = Font.mediumSystemFont(13);
modelText.textColor = new Color("#94A3B8");

w.addSpacer(8);

const bar = w.addProgress(pct, 100);
bar.color = pct > 25 ? new Color("#34D399") : new Color("#FB7185");
bar.trackColor = new Color("#1E293B");
bar.height = 7;

w.addSpacer();

const footer = w.addStack();
footer.layoutHorizontally();
const os = footer.addText(Device.systemName() + " " + Device.systemVersion());
os.font = Font.systemFont(11);
os.textColor = new Color("#64748B");
footer.addSpacer();
const time = footer.addDate(new Date());
time.applyTimeStyle();
time.font = Font.systemFont(11);
time.textColor = new Color("#94A3B8");

console.log("отрендерили пульс трубы:", pct + "%", Device.model());
Script.setWidget(w);
            """.trimIndent()
        ),
        ScriptTemplate(
            id = "btc_ticker",
            name = "курс битка",
            description = "тянет живую цену биткоина с coinbase json api без лишней суеты.",
            category = "финансы",
            accentHex = "#D97706",
            defaultSize = "small",
            code = """
const w = new ListWidget();
w.backgroundColor = new Color("#111827");
w.setPadding(14, 16, 14, 16);

let priceStr = "офлайн";
let pair = "BTC / USD";
let isLive = false;

try {
  const req = new Request("https://api.coinbase.com/v2/prices/BTC-USD/spot");
  const json = await req.loadJSON();
  const amount = parseFloat(json.data.amount);
  priceStr = "$" + amount.toLocaleString("en-US", { maximumFractionDigits: 0 });
  isLive = true;
  console.log("забрали курс битка:", priceStr);
} catch (err) {
  console.warn("сеть отвалилась:", err.message);
}

const top = w.addStack();
top.addChip("₿ биток", new Color("#422006"), new Color("#FBBF24"));
top.addSpacer();
const statusDot = top.addText(isLive ? "● лайв" : "● кэш");
statusDot.font = Font.boldSystemFont(10);
statusDot.textColor = isLive ? new Color("#34D399") : new Color("#FBBF24");

w.addSpacer();

const priceText = w.addText(priceStr);
priceText.font = Font.boldSystemFont(28);
priceText.textColor = new Color("#F8FAFC");

const sub = w.addText(pair + " • coinbase");
sub.font = Font.mediumSystemFont(12);
sub.textColor = new Color("#94A3B8");

w.addSpacer(6);
const updated = w.addDate(new Date());
updated.applyTimeStyle();
updated.font = Font.systemFont(11);
updated.textColor = new Color("#64748B");

Script.setWidget(w);
            """.trimIndent()
        ),
        ScriptTemplate(
            id = "day_progress",
            name = "прогресс дня",
            description = "светлые часики с процентом того, сколько дня и года уже утекло.",
            category = "лайфхак",
            accentHex = "#059669",
            defaultSize = "medium",
            code = """
const now = new Date();
const startOfDay = new Date(now.getFullYear(), now.getMonth(), now.getDate());
const dayPct = Math.round(((now - startOfDay) / 86400000) * 100);

const startOfYear = new Date(now.getFullYear(), 0, 1);
const endOfYear = new Date(now.getFullYear() + 1, 0, 1);
const yearPct = Math.round(((now - startOfYear) / (endOfYear - startOfYear)) * 100);

const w = new ListWidget();
w.backgroundColor = new Color("#FFFFFF");
w.setPadding(14, 16, 14, 16);

const header = w.addStack();
header.layoutHorizontally();
const dateNode = header.addDate(now);
dateNode.applyDateStyle();
dateNode.font = Font.boldSystemFont(14);
dateNode.textColor = new Color("#0F172A");
header.addSpacer();
const clock = header.addDate(now);
clock.applyTimeStyle();
clock.font = Font.boldSystemFont(14);
clock.textColor = new Color("#059669");

w.addSpacer(10);

const row1 = w.addStack();
const l1 = row1.addText("сегодня");
l1.font = Font.mediumSystemFont(12);
l1.textColor = new Color("#475569");
row1.addSpacer();
const v1 = row1.addText(dayPct + "%");
v1.font = Font.boldSystemFont(12);
v1.textColor = new Color("#059669");

w.addSpacer(4);
const p1 = w.addProgress(dayPct, 100);
p1.color = new Color("#059669");
p1.trackColor = new Color("#E2E8F0");

w.addSpacer(10);

const row2 = w.addStack();
const l2 = row2.addText("год " + now.getFullYear());
l2.font = Font.mediumSystemFont(12);
l2.textColor = new Color("#475569");
row2.addSpacer();
const v2 = row2.addText(yearPct + "%");
v2.font = Font.boldSystemFont(12);
v2.textColor = new Color("#007AFF");

w.addSpacer(4);
const p2 = w.addProgress(yearPct, 100);
p2.color = new Color("#007AFF");
p2.trackColor = new Color("#E2E8F0");

Script.setWidget(w);
            """.trimIndent()
        ),
        ScriptTemplate(
            id = "weather_meteo",
            name = "погодка",
            description = "живая погода с бесплатного open-meteo json api (без ключей и смс).",
            category = "погода",
            accentHex = "#0284C7",
            defaultSize = "medium",
            code = """
const city = args.widgetParameter || "москва";
const url = "https://api.open-meteo.com/v1/forecast?latitude=55.7558&longitude=37.6173&current=temperature_2m,wind_speed_10m,weather_code";

const w = new ListWidget();
w.backgroundColor = new Color("#1D4ED8");
w.setPadding(14, 16, 14, 16);

let temp = "--°C";
let wind = "-- км/ч";
let status = "грузим...";

try {
  const data = await new Request(url).loadJSON();
  const cur = data.current;
  temp = Math.round(cur.temperature_2m) + "°C";
  wind = Math.round(cur.wind_speed_10m) + " км/ч";
  status = cur.weather_code <= 3 ? "ясно / облачно" : "осадки";
  console.log("погода загрузилась:", temp, wind);
} catch (e) {
  status = "нет инета";
  console.error(e.message);
}

const top = w.addStack();
const loc = top.addText(city.toLowerCase());
loc.font = Font.boldSystemFont(12);
loc.textColor = new Color("#DBEAFE");
top.addSpacer();
top.addChip("open-meteo", new Color("#1E3A8A"), new Color("#DBEAFE"));

w.addSpacer(8);

const big = w.addText(temp);
big.font = Font.boldSystemFont(34);
big.textColor = new Color("#FFFFFF");

w.addSpacer(4);

const bottom = w.addStack();
const st = bottom.addText(status);
st.font = Font.mediumSystemFont(13);
st.textColor = new Color("#E2E8F0");
bottom.addSpacer();
const wd = bottom.addText("ветер " + wind);
wd.font = Font.systemFont(12);
wd.textColor = new Color("#BFDBFE");

Script.setWidget(w);
            """.trimIndent()
        ),
        ScriptTemplate(
            id = "habit_counter",
            name = "счётчик воды",
            description = "запоминает выпитые стаканы через Storage. тапни по виджету чтобы прибавить.",
            category = "здоровье",
            accentHex = "#0891B2",
            defaultSize = "small",
            code = """
const goal = 8;
let count = parseInt(Storage.get("glasses") || "3", 10);
if (config.runsInWidget) {
  count = (count % goal) + 1;
  Storage.set("glasses", String(count));
}

const w = new ListWidget();
w.backgroundColor = new Color("#ECFEFF");
w.setPadding(14, 16, 14, 16);

const header = w.addStack();
const title = header.addText("водичка");
title.font = Font.boldSystemFont(11);
title.textColor = new Color("#0891B2");
header.addSpacer();
header.addChip(count + "/" + goal, new Color("#CFFAFE"), new Color("#0E7490"));

w.addSpacer();

const big = w.addText(count + " стак.");
big.font = Font.boldSystemFont(28);
big.textColor = new Color("#0F172A");

const sub = w.addText(Math.round((count / goal) * 100) + "% от дневной нормы");
sub.font = Font.mediumSystemFont(12);
sub.textColor = new Color("#475569");

w.addSpacer(8);

const p = w.addProgress(count, goal);
p.color = new Color("#0891B2");
p.trackColor = new Color("#CFFAFE");

Script.setWidget(w);
            """.trimIndent()
        ),
        ScriptTemplate(
            id = "github_repo",
            name = "стата гитхаба",
            description = "подтягивает звёзды и форки любого репозитория через rest api.",
            category = "код",
            accentHex = "#7C3AED",
            defaultSize = "medium",
            code = """
const repo = args.widgetParameter || "torvalds/linux";
const w = new ListWidget();
w.backgroundColor = new Color("#FFFFFF");
w.setPadding(14, 16, 14, 16);

let stars = "---";
let forks = "---";
let lang = "GitHub";

try {
  const req = new Request("https://api.github.com/repos/" + repo);
  req.headers = { "Accept": "application/vnd.github+json" };
  const data = await req.loadJSON();
  stars = Number(data.stargazers_count).toLocaleString();
  forks = Number(data.forks_count).toLocaleString();
  lang = data.language || "код";
  console.log("стата гитхаба:", repo, stars);
} catch (e) {
  console.warn("гитхаб не ответил:", e.message);
}

const top = w.addStack();
const nameText = top.addText(repo);
nameText.font = Font.boldSystemFont(13);
nameText.textColor = new Color("#0F172A");
top.addSpacer();
top.addChip(lang, new Color("#EDE9FE"), new Color("#6D28D9"));

w.addSpacer(10);

const stats = w.addStack();
stats.spacing = 12;

const sCard = stats.addStack();
sCard.layoutVertically();
sCard.backgroundColor = new Color("#F8FAFC");
sCard.cornerRadius = 10;
sCard.setPadding(8, 12, 8, 12);
const sVal = sCard.addText("★ " + stars);
sVal.font = Font.boldSystemFont(15);
sVal.textColor = new Color("#D97706");
const sLbl = sCard.addText("звёзд");
sLbl.font = Font.caption1();
sLbl.textColor = new Color("#64748B");

const fCard = stats.addStack();
fCard.layoutVertically();
fCard.backgroundColor = new Color("#F8FAFC");
fCard.cornerRadius = 10;
fCard.setPadding(8, 12, 8, 12);
const fVal = fCard.addText("⑂ " + forks);
fVal.font = Font.boldSystemFont(15);
fVal.textColor = new Color("#0284C7");
const fLbl = fCard.addText("форков");
fLbl.font = Font.caption1();
fLbl.textColor = new Color("#64748B");

Script.setWidget(w);
            """.trimIndent()
        ),
        ScriptTemplate(
            id = "schedule_pages",
            name = "расписание по страницам",
            description = "удобные вкладки на 4×2: переключай дни прямо на виджете без растягивания на пол-экрана.",
            category = "учёба",
            accentHex = "#2563EB",
            defaultSize = "medium",
            code = """
var w = new ListWidget();
w.backgroundColor = new Color("#FFFFFF");
w.setPadding(12, 14, 10, 14);
w.spacing = 4;

var header = w.addStack();
header.layoutHorizontally();
header.centerAlignContent();
var title = header.addText("расписание • 4×2");
title.font = Font.boldSystemFont(13);
title.textColor = new Color("#2563EB");
header.addSpacer();
header.addChip(Time.weekdayShort(), new Color("#EFF6FF"), new Color("#2563EB"));

var days = [
  {
    name: "пн",
    items: [
      ["08:50", "математика", "204"],
      ["10:30", "информатика", "312"],
      ["12:20", "история", "108"]
    ]
  },
  {
    name: "вт",
    items: [
      ["09:00", "физика", "301"],
      ["10:45", "английский", "215"],
      ["12:30", "литература", "110"]
    ]
  },
  {
    name: "ср",
    items: [
      ["08:50", "химия", "402"],
      ["10:30", "алгебра", "204"],
      ["12:20", "физкультура", "зал"]
    ]
  },
  {
    name: "чт",
    items: [
      ["09:40", "биология", "309"],
      ["11:25", "геометрия", "204"],
      ["13:10", "общество", "114"]
    ]
  }
];

for (var i = 0; i < days.length; i++) {
  var d = days[i];
  var page = w.addPage(d.name);
  page.spacing = 4;
  for (var j = 0; j < d.items.length; j++) {
    var row = page.addStack();
    row.layoutHorizontally();
    row.centerAlignContent();
    row.backgroundColor = new Color("#F8FAFC");
    row.cornerRadius = 8;
    row.setPadding(5, 8, 5, 8);

    var tm = row.addText(d.items[j][0]);
    tm.font = Font.boldMonospacedSystemFont(11);
    tm.textColor = new Color("#2563EB");

    row.addSpacer(8);

    var subj = row.addText(d.items[j][1]);
    subj.font = Font.mediumSystemFont(12);
    subj.textColor = new Color("#0F172A");

    row.addSpacer();

    var room = row.addText("каб. " + d.items[j][2]);
    room.font = Font.systemFont(11);
    room.textColor = new Color("#64748B");
  }
}

Script.setWidget(w);
            """.trimIndent()
        ),
        ScriptTemplate(
            id = "svg_dashboard",
            name = "цветные иконки и svg",
            description = "пример цветной векторной графики и встроенных иконок для размера 3×4 или 4×2.",
            category = "дизайн",
            accentHex = "#F59E0B",
            defaultSize = "3x4",
            code = """
var w = new ListWidget();
w.backgroundColor = new Color("#FFFFFF");
w.setPadding(14, 14, 14, 14);
w.spacing = 8;

var top = w.addStack();
top.layoutHorizontally();
top.centerAlignContent();
top.addIcon("sparkle", 24);
top.addSpacer(8);
var title = top.addText("моя сводка");
title.font = Font.boldSystemFont(15);
title.textColor = new Color("#0F172A");
top.addSpacer();
top.addChip("svg", new Color("#FEF3C7"), new Color("#D97706"));

var row1 = w.addStack();
row1.layoutHorizontally();
row1.centerAlignContent();
row1.backgroundColor = new Color("#F8FAFC");
row1.cornerRadius = 12;
row1.setPadding(8, 10, 8, 10);
row1.addIcon("sun", 26);
row1.addSpacer(8);
var r1 = row1.addText("погода: ясно +21°");
r1.font = Font.mediumSystemFont(13);
r1.textColor = new Color("#0F172A");

var row2 = w.addStack();
row2.layoutHorizontally();
row2.centerAlignContent();
row2.backgroundColor = new Color("#F8FAFC");
row2.cornerRadius = 12;
row2.setPadding(8, 10, 8, 10);
row2.addIcon("bolt", 26);
row2.addSpacer(8);
var pct = Math.round(Device.batteryLevel() * 100);
var r2 = row2.addText("заряд: " + pct + "%");
r2.font = Font.mediumSystemFont(13);
r2.textColor = new Color("#0F172A");

var row3 = w.addStack();
row3.layoutHorizontally();
row3.centerAlignContent();
row3.backgroundColor = new Color("#EEF2FF");
row3.cornerRadius = 12;
row3.setPadding(8, 10, 8, 10);
row3.addSvg('<svg viewBox="0 0 32 32"><circle cx="16" cy="16" r="13" fill="#6366F1"/><path d="M10 17l4 4 8-9" stroke="#FFFFFF" stroke-width="2.8" stroke-linecap="round" stroke-linejoin="round" fill="none"/></svg>', 26, 26);
row3.addSpacer(8);
var r3 = row3.addText("своя svg-картинка");
r3.font = Font.semiboldSystemFont(13);
r3.textColor = new Color("#312E81");

Script.setWidget(w);
            """.trimIndent()
        ),
        ScriptTemplate(
            id = "activity_steps",
            name = "шагомер и активность",
            description = "живые шаги за день, дистанция, калории, темп и текущее состояние (покой / ходьба / бег).",
            category = "здоровье",
            accentHex = "#10B981",
            defaultSize = "4x2",
            code = """
var w = new ListWidget();
w.backgroundColor = new Color("#FFFFFF");
w.setPadding(14, 14, 12, 14);
w.spacing = 6;

var act = Activity.summary();

var top = w.addStack();
top.layoutHorizontally();
top.centerAlignContent();
top.addIcon("fire", 20);
top.addSpacer(6);
var title = top.addText("активность");
title.font = Font.boldSystemFont(14);
title.textColor = new Color("#0F172A");
top.addSpacer();

var chipBg = act.isMoving ? new Color("#DCFCE7") : new Color("#F1F5F9");
var chipFg = act.isMoving ? new Color("#15803D") : new Color("#475569");
top.addChip(act.stateName, chipBg, chipFg);

var mid = w.addStack();
mid.layoutHorizontally();
mid.bottomAlignContent();
var big = mid.addText(String(act.today));
big.font = Font.boldSystemFont(28);
big.textColor = new Color("#0F172A");
mid.addSpacer(6);
var sub = mid.addText("/ " + act.goal + " шаг.");
sub.font = Font.mediumSystemFont(12);
sub.textColor = new Color("#64748B");
mid.addSpacer();
var pct = mid.addText(act.percent + "%");
pct.font = Font.boldSystemFont(14);
pct.textColor = new Color("#10B981");

var bar = w.addProgress(act.today, act.goal);
bar.color = new Color("#10B981");
bar.trackColor = new Color("#E2E8F0");
bar.height = 7;

var foot = w.addStack();
foot.layoutHorizontally();
foot.centerAlignContent();
var metrics = foot.addText(act.distanceKm + " км • " + act.calories + " ккал • " + act.cadence + " ш/мин");
metrics.font = Font.systemFont(11);
metrics.textColor = new Color("#64748B");
foot.addSpacer();
var boot = foot.addText("всего: " + act.sinceBoot);
boot.font = Font.systemFont(10.5);
boot.textColor = new Color("#94A3B8");

if (!act.permissionGranted) {
  var warn = w.addText("разреши доступ к физ. активности в редакторе");
  warn.font = Font.mediumSystemFont(11);
  warn.textColor = new Color("#EF4444");
}

Script.setWidget(w);
            """.trimIndent()
        )
    )

    fun initialStarterEntities(): List<WidgetScript> {
        val now = System.currentTimeMillis()
        return templates.take(4).mapIndexed { index, t ->
            WidgetScript(
                name = t.name,
                description = t.description,
                code = t.code,
                defaultSize = t.defaultSize,
                accentHex = t.accentHex,
                category = t.category,
                lastRunStatus = "ready",
                isStarter = true,
                createdAt = now - (index * 60_000L),
                updatedAt = now - (index * 60_000L)
            )
        }
    }

    val blankStarterCode = ""
}
