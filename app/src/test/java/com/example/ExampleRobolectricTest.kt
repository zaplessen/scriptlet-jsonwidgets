package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.StarterScripts
import com.example.engine.ScriptWidgetEngine
import com.example.engine.WidgetFamily
import com.example.engine.WidgetNode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches Scriptlet`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Scriptlet", appName)
    }

    @Test
    fun `engine executes Scriptable ListWidget with gradient, stack, progress and console`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ScriptWidgetEngine(context)

        val code = """
            const w = new ListWidget();
            const g = new LinearGradient();
            g.colors = [new Color("#0F172A"), new Color("#1E293B")];
            w.backgroundGradient = g;
            const row = w.addStack();
            row.layoutHorizontally();
            const title = row.addText("Hello Scriptlet");
            title.font = Font.boldSystemFont(18);
            title.textColor = Color.cyan();
            w.addProgress(45, 100);
            console.log("ok", 45);
            Script.setWidget(w);
        """.trimIndent()

        val result = engine.execute(code = code, scriptId = 1L, widgetFamily = WidgetFamily.MEDIUM)
        assertNull(result.error)
        val widget = result.widget!!
        assertEquals(2, widget.children.size)
        assertTrue(widget.children[0] is WidgetNode.StackNode)
        assertTrue(widget.children[1] is WidgetNode.ProgressNode)
        assertEquals(1, result.logs.size)
        assertEquals("ok 45", result.logs[0].message)
    }

    @Test
    fun `engine executes Device Pulse and Day Progress starter scripts cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ScriptWidgetEngine(context)

        val devicePulse = StarterScripts.templates.first { it.id == "device_pulse" }
        val res1 = engine.execute(devicePulse.code, scriptId = 10L)
        assertNull(res1.error)
        assertNotNull(res1.widget)
        assertTrue(res1.widget!!.children.isNotEmpty())

        val dayProgress = StarterScripts.templates.first { it.id == "day_progress" }
        val res2 = engine.execute(dayProgress.code, scriptId = 11L)
        assertNull(res2.error)
        assertNotNull(res2.widget)
        assertTrue(res2.widget!!.children.isNotEmpty())
    }

    @Test
    fun `engine strips async and await syntax for Scriptable compatibility`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ScriptWidgetEngine(context)

        val js = """
            async function buildWidget() {
                const val1 = await ("async await inside string");
                const w = new ListWidget();
                w.addText(val1);
                return w;
            }
            const widget = await buildWidget();
            Script.setWidget(widget);
        """.trimIndent()

        val result = engine.execute(js, scriptId = 20L)
        assertNull(result.error)
        assertNotNull(result.widget)
        val node = result.widget!!.children.first() as WidgetNode.TextNode
        assertEquals("async await inside string", node.text)
    }

    @Test
    fun `engine reports JS syntax and runtime errors with line numbers`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ScriptWidgetEngine(context)

        val badCode = """
            const w = new ListWidget();
            unknownFunctionCall();
            Script.setWidget(w);
        """.trimIndent()

        val result = engine.execute(badCode, scriptId = 30L)
        assertNotNull(result.error)
        assertEquals(2, result.error!!.lineNumber)
    }

    @Test
    fun `engine executes WidgetButton onTap handler and re-renders updated Storage state`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ScriptWidgetEngine(context)

        val counterCode = """
            var count = Number(Storage.get("tap_test_cnt") || 0);
            var w = new ListWidget();
            w.addText("count:" + count);
            var row = w.addStack();
            row.layoutHorizontally();
            var plus = row.addButton("+1", function() {
                Storage.set("tap_test_cnt", count + 1);
            });
            plus.action = "inc";
            Script.setWidget(w);
        """.trimIndent()

        val initial = engine.execute(counterCode, scriptId = 40L)
        assertNull(initial.error)
        val initialWidget = initial.widget!!
        val initialText = initialWidget.children[0] as WidgetNode.TextNode
        assertEquals("count:0", initialText.text)

        val row = initialWidget.children[1] as WidgetNode.StackNode
        val btn = row.children[0] as WidgetNode.ButtonNode
        assertEquals("inc", btn.actionId)

        val afterTap = engine.execute(counterCode, scriptId = 40L, widgetAction = "inc")
        assertNull(afterTap.error)
        val updatedText = afterTap.widget!!.children[0] as WidgetNode.TextNode
        assertEquals("count:1", updatedText.text)
    }

    @Test
    fun `engine supports Time counting, timers, Sensors and extended Device APIs`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ScriptWidgetEngine(context)

        val code = """
            var d = Time.diff("09:15:00", "11:45:30");
            Time.timerReset("work");
            Time.timerStart("work");
            var running = Time.isTimerRunning("work");
            var stopped = Time.timerStop("work");
            var acc = Sensors.accelerometer();
            var comp = Sensors.compass();
            var ram = Device.ramTotalMb();
            var w = new ListWidget();
            w.addText(d.hours + ":" + d.minutes + ":" + d.seconds + "|" + d.formatted);
            w.addText(String(running) + "|" + String(stopped.running));
            w.addText(String(typeof acc.x) + "|" + String(typeof comp.degrees) + "|" + String(typeof ram));
            w.addText(String(Time.todayProgress() >= 0 && Time.todayProgress() <= 1));
            Script.setWidget(w);
        """.trimIndent()

        val result = engine.execute(code, scriptId = 55L)
        assertNull(result.error)
        val widget = result.widget!!
        assertEquals("2:30:30|02:30:30", (widget.children[0] as WidgetNode.TextNode).text)
        assertEquals("true|false", (widget.children[1] as WidgetNode.TextNode).text)
        assertEquals("number|number|number", (widget.children[2] as WidgetNode.TextNode).text)
        assertEquals("true", (widget.children[3] as WidgetNode.TextNode).text)
    }

    @Test
    fun `engine supports addPage, addScroll, paged and scrollable properties`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ScriptWidgetEngine(context)

        val pagedCode = """
            var w = new ListWidget();
            w.addText("расписание");
            var p1 = w.addPage("пн");
            p1.addText("математика");
            var p2 = w.addPage("вт");
            var sc = p2.addScroll();
            sc.maxHeight = 90;
            sc.addText("физика");
            Script.setWidget(w);
        """.trimIndent()

        val res = engine.execute(pagedCode, scriptId = 66L)
        assertNull(res.error)
        val widget = res.widget!!
        assertEquals(1, widget.children.size)
        assertEquals(2, widget.pages.size)
        assertEquals("пн", widget.pages[0].title)
        assertTrue(widget.pages[1].children.first() is WidgetNode.ScrollNode)

        val scrollFlagCode = """
            var w = new ListWidget();
            w.scrollable = true;
            w.addText("строка 1");
            Script.setWidget(w);
        """.trimIndent()
        val scrollRes = engine.execute(scrollFlagCode, scriptId = 67L)
        assertNull(scrollRes.error)
        assertEquals(com.example.engine.WidgetOverflowMode.SCROLL, scrollRes.widget!!.overflowMode)

        val schedTemplate = StarterScripts.templates.first { it.id == "schedule_pages" }
        val tmplRes = engine.execute(schedTemplate.code, scriptId = 68L)
        assertNull(tmplRes.error)
        assertTrue(tmplRes.widget!!.pages.size >= 4)
    }

    @Test
    fun `engine supports addSvg, addIcon, Svg helper and 3x4 to 5x5 gridSize config`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ScriptWidgetEngine(context)

        val code = """
            var w = new ListWidget();
            var ic = w.addIcon("sun", 30);
            var tinted = w.addIcon("heart", new Color("#EF4444"), 24);
            var custom = w.addSvg('<svg viewBox="0 0 24 24"><rect x="2" y="2" width="20" height="20" fill="#2563EB"/></svg>', 32, 32);
            custom.cornerRadius = 6;
            w.addText(config.widgetSize + "|" + config.widgetCols + "x" + config.widgetRows + "|" + (Svg.icons().length > 20));
            w.addText(String(Svg.icon("sun").indexOf("<svg") >= 0));
            Script.setWidget(w);
        """.trimIndent()

        val grid = com.example.engine.WidgetGridSize(3, 4)
        val res = engine.execute(
            code = code,
            scriptId = 77L,
            widgetFamily = grid.toCompatFamily(),
            gridSize = grid
        )
        assertNull(res.error)
        val widget = res.widget!!
        assertEquals(5, widget.children.size)
        val n0 = widget.children[0] as WidgetNode.SvgNode
        val n1 = widget.children[1] as WidgetNode.SvgNode
        val n2 = widget.children[2] as WidgetNode.SvgNode
        assertEquals("sun", n0.iconName)
        assertNull(n0.tintColor)
        assertEquals("#EF4444", n1.tintColor)
        assertEquals(6f, n2.cornerRadius, 0.01f)
        assertEquals("3x4|3x4|true", (widget.children[3] as WidgetNode.TextNode).text)
        assertEquals("true", (widget.children[4] as WidgetNode.TextNode).text)
    }

    @Test
    fun `all starter templates execute in previewMode and render non-empty bitmaps`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ScriptWidgetEngine(context)

        for (tpl in StarterScripts.templates) {
            val grid = com.example.engine.WidgetGridSize.parse(tpl.defaultSize)
            val result = engine.execute(
                code = tpl.code,
                scriptId = 0L,
                widgetFamily = grid.toCompatFamily(),
                gridSize = grid,
                runsInWidget = false,
                previewMode = true
            )
            assertNull("Template ${tpl.id} returned error: ${result.error?.message}", result.error)
            val spec = result.widget
            assertNotNull("Template ${tpl.id} produced null widget", spec)
            val rendered = com.example.widget.WidgetBitmapRenderer.renderPageWithHitRegions(
                context = context,
                spec = spec!!,
                widthDp = grid.logicalWidthDp,
                heightDp = grid.logicalHeightDp,
                pageIndex = 0
            )
            assertTrue("Template ${tpl.id} bitmap width invalid", rendered.bitmap.width > 0)
            assertTrue("Template ${tpl.id} bitmap height invalid", rendered.bitmap.height > 0)
        }
    }
}


