package com.example.mcp

import com.example.ai.AiAttachment
import com.example.ai.AttachmentKind
import com.example.engine.ScriptExecutionResult
import com.example.engine.WidgetFamily
import com.example.engine.WidgetGridSize
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ScriptletSkillGuide {

    val SCRIPTLET_INSTRUCTION: String = """
# Scriptlet — создание и отладка Android-виджетов на JavaScript

Ты работаешь с приложением **Scriptlet** (аналог iOS Scriptable для Android) через MCP-сервер Scriptlet.
Все скрипты выполняются на движке **Mozilla Rhino (VERSION_ES6)** (без браузера и Node.js, лимит 4.5 секунды) и рендерятся шрифтом **SF Pro** на превью и на рабочем столе (Glance + Canvas).

## 1. Критичные правила синтаксиса (Rhino 1.7.15)
1. **ВСЕГДА используй `var`** (вместо `const` и `let`) и классические `function(...) {}`: в Rhino повторное объявление `const`/`let` в соседних ветках `if/else` или циклах `for` вызывает `TypeError: redeclaration of const`.
2. **Не используй** `?.`, `??`, `Object.entries`, `Array.prototype.at`, `String.prototype.replaceAll`. Пиши `a && a.b`, обычные циклы `for (var i = 0; i < arr.length; i++)`.
3. **Сеть**: препроцессор вырезает `async`/`await`, а `new Request(url).loadJSON()` и `loadString()` работают синхронно — оборачивай их в `try { ... } catch (e) { ... }`.
4. **Всегда завершай скрипт вызовом `Script.setWidget(w);`**.

## 2. Полный API виджетов Scriptlet

### `ListWidget` (`var w = new ListWidget();`)
- `w.backgroundColor = new Color("#FFFFFF");` (по умолчанию чистая светлая тема `#FFFFFF`)
- `w.setPadding(top, leading, bottom, trailing);`
- `w.spacing = 4;`
- `w.url = "https://...";` (ссылка по тапу на весь виджет)
- `w.refreshAfterDate = new Date(Date.now() + 15 * 60000);`
- **Страницы и скролл (обязательно для длинных расписаний и списков в `2×2` / `4×2`!)**:
  - `var page = w.addPage("пн");` — создаёт вкладку-страницу. Элементы, добавленные прямо в `w` до или вместо страниц, остаются фиксированной шапкой над страницами. У `page` доступны `addText`, `addDate`, `addSpacer`, `addStack`, `addProgress`, `addChip`, `addButton`, `addDivider`, `addScroll`, `spacing`, `backgroundColor`, `setPadding(...)`.
  - `var sc = w.addScroll();` (или `stack.addScroll()` / `page.addScroll()`) — прокручиваемый вертикальный блок (`sc.maxHeight`, `sc.spacing`, `sc.backgroundColor`, `sc.cornerRadius`, `sc.setPadding(...)`).
  - `w.paged = true;` (или `w.enablePaging()`) — автоматически режет длинный список в `w` на страницы с панелью `‹ 1 2 ›`.
  - `w.scrollable = true;` (или `w.enableScrolling()`) — делает весь виджет прокручиваемым вертикально.
  - `w.showPageBar = true;`
- Дочерние элементы `w`: `addText(str)`, `addDate(date)`, `addSpacer(len?)`, `addStack()`, `addProgress(val, max)`, `addChip(text, bgColor, textColor)`, `addButton(text, extra?)`, `addDivider(color?, thickness?)`, `addSvg(svg, w?, h?)`, `addIcon(name, colorOrSize?, sizeOpt?)`, `addPage(title?)`, `addScroll()`.

### `WidgetSvg` и цветные иконки (`addSvg` / `addIcon` / `Svg`)
- **Встроенные цветные иконки**: `var ic = row.addIcon("sun", 28);` (или `row.addIcon("heart", new Color("#EF4444"), 24);` чтобы перекрасить однотонным тинтом, а без цвета — полная многоцветная SVG-иконка).
  Доступные имена: `sun`, `moon`, `cloud`, `rain`, `storm`, `snow`, `wind`, `thermometer`, `water`, `leaf`, `fire`, `bolt`, `battery`, `wifi`, `signal`, `code`, `terminal`, `shield`, `lock`, `clock`, `timer`, `calendar`, `check`, `check-circle`, `alert`, `info`, `bell`, `bookmark`, `flag`, `target`, `chart`, `trending-up`, `trending-down`, `wallet`, `coin`, `compass`, `location`, `home`, `settings`, `refresh`, `play`, `pause`, `plus`, `minus`, `arrow-up`, `arrow-down`, `arrow-left`, `arrow-right`, `star`, `heart`, `sparkle`, `user`, `coffee`, `book`, `music`. Полный список можно получить в JS: `Svg.icons()`, а исходный код: `Svg.icon("sun")`.
- **Любой цветной SVG-код**: `var pic = row.addSvg('<svg viewBox="0 0 24 24">...</svg>', 36, 36);` (или без размеров, по умолчанию `28×28`). Поддерживаются `<path>`, `<rect>`, `<circle>`, `<ellipse>`, `<line>`, `<polyline>`, `<polygon>`, `<text>`, `<g>`, `linearGradient`, `radialGradient`, `transform`, `fill`, `stroke`, `opacity`.
- Свойства `WidgetSvg`: `.svg`, `.icon`, `.width`, `.height`, `.setSize(w, h)`, `.tintColor` (`null` = сохранить оригинальные цвета SVG), `.backgroundColor`, `.cornerRadius`, `.url`, `.action`, `.onTap(fn)`.

### `WidgetStack` (`parent.addStack()`)
- `s.layoutHorizontally()` (по умолчанию) / `s.layoutVertically()`
- `s.topAlignContent()` / `s.centerAlignContent()` / `s.bottomAlignContent()`
- `s.spacing = 6`, `s.backgroundColor`, `s.cornerRadius`, `s.borderWidth`, `s.borderColor`, `s.setPadding(t, l, b, r)`, `s.url`, `s.onTap(fn)` / `s.action`
- **ВАЖНОЕ ПРАВИЛО ВЁРСТКИ**: в вертикальном стеке `Text` занимает всю ширину (`fillMaxWidth()`). Для таблиц и расписаний всегда делай корневой `w` вертикальным и добавляй строки `var row = w.addStack(); row.layoutHorizontally();`, внутри которых клади левый текст / иконку, `row.addSpacer()`, и правый текст/чип/кнопку (а не два вертикальных стека рядом).

### `WidgetButton` (кликабельные кнопки в превью и на рабочем столе)
- `var btn = parent.addButton("+1", function() { Storage.set("n", count + 1); });`
- Или с опциями: `parent.addButton("далее", { bgColor: new Color("#007AFF"), textColor: Color.white(), cornerRadius: 10, fillWidth: false, onTap: function() { ... } });`
- Или ссылка: `parent.addButton("открыть", "https://...");`
- Свойства: `.text`, `.backgroundColor`, `.textColor`, `.borderColor`, `.borderWidth`, `.cornerRadius`, `.font`, `.setPadding(v, h)`, `.fullWidth()`, `.url`, `.action`, `.onTap(fn)`.

### `WidgetText`, `WidgetDate`, `WidgetProgress`, `WidgetChip`, `WidgetDivider`
- `WidgetText`: `.text`, `.font`, `.textColor`, `.textOpacity`, `.lineLimit`, `.url`, `.onTap(fn)`, `.leftAlignText()`, `.centerAlignText()`, `.rightAlignText()`.
- `WidgetDate`: `.applyTimeStyle()`, `.applyDateStyle()`, `.applyRelativeStyle()`, `.applyTimerStyle()`, `.applyOffsetStyle()`, `.font`, `.textColor`, alignment.
- `WidgetProgress`: `.color`, `.trackColor`, `.height` (4..16).
- `WidgetChip`: `.fontSize`, `.url`, `.onTap(fn)`.
- `WidgetDivider`: `addDivider(color, thickness)`.

### `Color` & `Font`
- `new Color("#RRGGBB", alpha?)`, `Color.black()`, `Color.white()`, `Color.red()`, `Color.green()`, `Color.blue()`, `Color.cyan()`, `Color.yellow()`, `Color.orange()`, `Color.purple()`, `Color.gray()`, `Color.lightGray()`, `Color.darkGray()`, `Color.clear()`, `Color.dynamic(light, dark)`.
- `Font.systemFont(sz)`, `Font.boldSystemFont(sz)`, `Font.semiboldSystemFont(sz)`, `Font.mediumSystemFont(sz)`, `Font.lightSystemFont(sz)`, `Font.monospacedSystemFont(sz)`, `Font.boldMonospacedSystemFont(sz)`, `Font.headline()`, `Font.subheadline()`, `Font.title()`, `Font.title2()`, `Font.title3()`, `Font.largeTitle()`, `Font.body()`, `Font.caption1()`, `Font.caption2()`, `Font.footnote()`.

### `Sensors`, `Activity`, `Time`, `Device`, `Request`, `Storage`, `config`, `args`
- `Sensors`: `accelerometer()`, `linearAcceleration()`, `gravity()`, `gyroscope()`, `magnetometer()`, `compass()`, `orientation()`, `light()`, `lux()`, `pressure()`, `proximity()`, `steps()`, `stepCounter()`, `stepDetector()`, `activity()`, `hasActivityPermission()`, `available()`.
- `Activity` (шагомер и физическая активность — требует системного разрешения `ACTIVITY_RECOGNITION`):
  - `summary()` / `current()` / `steps()` → `{ available, permissionGranted, sensorPresent, today, sinceBoot, steps, goal, progress, percent, distanceMeters, distanceKm, calories, activeMinutes, cadence, state, stateName, isMoving, motionIntensity }`
  - Быстрые методы: `todaySteps()`, `totalSteps()`, `sinceBoot()`, `distanceKm()`, `distanceMeters()`, `calories()`, `activeMinutes()`, `cadence()`, `state()` (`"still"` | `"walking"` | `"running"`), `stateName()` (`"покой"` | `"ходьба"` | `"бег"`), `isMoving()`, `motionIntensity()`, `goal(target?)`, `progress()`, `percent()`, `resetToday()`, `hasPermission()`.
- `Time`: `now()`, `unix()`, `date()`, `hours()`, `minutes()`, `seconds()`, `day()`, `month()`, `year()`, `weekday()`, `weekdayName()`, `weekdayShort()`, `monthName()`, `dayOfYear()`, `weekOfYear()`, `isWeekend()`, `todayProgress()`, `yearProgress()`, `format(pattern, dateOrMs?)`, `formatDuration(ms, isSeconds?)`, `until(target)`, `since(start)`, `diff(a, b?)`, `parseTimeToday("HH:mm")`, `timerStart(name?)`, `timerElapsed(name?)`, `timerStop(name?)`, `timerReset(name?)`, `isTimerRunning(name?)`, `timezone()`, `utcOffsetMinutes()`, `uptimeMs()`, `uptimeSeconds()`, `uptimeFormatted()`.
- `Device`: `batteryLevel()`, `isCharging()`, `batteryTemperature()`, `batteryVoltage()`, `batteryHealth()`, `chargePlug()`, `ramTotalMb()`, `ramAvailableMb()`, `ramUsedPercent()`, `storageTotalGb()`, `storageFreeGb()`, `storageUsedPercent()`, `screenWidth()`, `screenHeight()`, `screenBrightness()`, `networkType()`, `isOnline()`, `isMetered()`, `volume()`, `isMuted()`, `isPowerSaveMode()`, `model()`, `brand()`, `systemName()`, `systemVersion()`, `isDarkMode()`, `locale()`, `timezone()`, `uptimeFormatted()`, `vibrate(ms?)`.
- `Request`: `var r = new Request(url); r.method = "GET"; r.headers = {}; r.body = null; r.loadJSON(); r.loadString();`
- `Storage` (синоним `Keychain`): `get(k)`, `set(k, v)`, `contains(k)`, `remove(k)`.
- `config`: `runsInWidget`, `runsInApp`, `widgetSize` (`"1x1"`..`"5x5"`, напр. `"3x4"`, `"4x2"`), `widgetCols`, `widgetRows`, `widgetWidth`, `widgetHeight`, `widgetFamily` (`"small"` | `"medium"` | `"large"`). `args.widgetParameter`, `args.action`, `console.log(...)`.

## 3. Что СТРОГО ЗАПРЕЩЕНО (приложение не поддерживает)
- **Нет градиентов фона у ListWidget**: никаких `LinearGradient` / `w.backgroundGradient` — используй сплошной `w.backgroundColor = new Color("#...")` (при этом внутри `addSvg('<svg>...')` `<linearGradient>` и `<radialGradient>` работают!).
- **Нет растровых картинок из файлов/сети**: `addImage()`, `Image.fromData()`, `Image.fromFile()`, `DrawContext`, `Path`, `SFSymbol` (для векторной графики и иконок используй `addSvg()` и `addIcon()`), а также `WebView`, `UITable`, `QuickLook`, `Alert`, `Notification`, `Pasteboard`, `FileManager`, `Calendar`, `Reminders`, `Contacts`, `Location`, `Safari`, `Speech`, `Photos`.
- **Нет** `importModule`, `require`, `module.exports`, `fetch()`, `XMLHttpRequest`, `setTimeout`, `setInterval`, `Promise`, `window`, `document`, `localStorage`.

## 4. Как работать через MCP-инструменты
1. Если редактируешь текущий виджет — сначала вызови `get_script` (без `script_id`), чтобы увидеть текущий код и последнюю ошибку.
2. Перед сохранением проверяй свой JS через `test_script` — он выполнит код в реальном Rhino-движке и вернёт ошибки со строкой или структуру виджета.
3. Готовый код отправляй в `update_current_editor` (чтобы сразу появился в редакторе Scriptlet) или `save_script` (чтобы сохранить и обновить виджеты на рабочем столе).
    """.trimIndent()

    fun buildSkillMarkdown(): String = buildString {
        appendLine("---")
        appendLine("name: scriptlet-widgets")
        appendLine("description: Создаёт, проверяет и обновляет Android-виджеты на JavaScript (Rhino ES6) для приложения Scriptlet через MCP-инструменты, с поддержкой страниц (addPage), скролла (addScroll), кнопок (addButton), датчиков и времени.")
        appendLine("---")
        appendLine()
        appendLine(SCRIPTLET_INSTRUCTION)
    }

    fun buildSkillZipBytes(): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("scriptlet/SKILL.md"))
            zos.write(buildSkillMarkdown().toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }

    fun buildMargyCodePrompt(
        userPrompt: String,
        currentCode: String,
        widgetFamily: WidgetFamily = WidgetFamily.MEDIUM,
        gridSize: WidgetGridSize = WidgetGridSize.fromFamily(widgetFamily),
        lastExecution: ScriptExecutionResult?,
        attachments: List<AiAttachment>,
        hasCurrentScriptId: Long
    ): String = buildString {
        appendLine("Используй подключённый MCP-сервер `scriptlet` (вызови `get_scriptlet_guide` при необходимости, проверь код через `test_script` и примени его через `update_current_editor` или `save_script`).")
        appendLine()
        appendLine("Задача для виджета Scriptlet (сетка ${gridSize.displayLabel} / ${gridSize.storageKey}):")
        appendLine(userPrompt.ifBlank { "Сделай аккуратный и полезный виджет по прикреплённым данным." })

        if (hasCurrentScriptId > 0L) {
            appendLine()
            appendLine("Открытый ID скрипта в Scriptlet: $hasCurrentScriptId")
        }

        val err = lastExecution?.error
        if (err != null) {
            appendLine()
            appendLine("Ошибка последнего запуска в Scriptlet:")
            appendLine("Строка: ${err.lineNumber ?: "?"}, ошибка: ${err.message}")
            if (!err.lineSource.isNullOrBlank()) {
                appendLine("Фрагмент: ${err.lineSource}")
            }
        }

        if (currentCode.isNotBlank()) {
            appendLine()
            appendLine("Текущий код в редакторе (также доступен через MCP `get_script`):")
            appendLine("```javascript")
            appendLine(currentCode.take(4000))
            appendLine("```")
        }

        val textFiles = attachments.filter { !it.extractedText.isNullOrBlank() }
        if (textFiles.isNotEmpty()) {
            appendLine()
            appendLine("Данные из прикреплённых файлов:")
            textFiles.forEach { f ->
                appendLine("--- ${f.displayName} (${f.mimeType}) ---")
                appendLine(f.extractedText?.take(12_000))
                appendLine()
            }
        }

        val imageFiles = attachments.filter { it.kind == AttachmentKind.IMAGE }
        if (imageFiles.isNotEmpty()) {
            appendLine()
            appendLine("Примечание: пользователь также выбрал ${imageFiles.size} фото (${imageFiles.joinToString { it.displayName }}) — прикрепи их к сообщению в MargyCode, если нужно распознать картинку.")
        }
    }.trim()
}
