package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.StackAlignMode
import com.example.engine.StackAxis
import com.example.engine.TextAlignMode
import com.example.engine.WidgetNode
import com.example.engine.WidgetPadding
import com.example.engine.WidgetSpec
import com.example.widget.WidgetBitmapRenderer
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WidgetBitmapRendererTest {

    @Test
    fun `renders complex schedule widget spec into crisp bounded bitmap with SF Pro`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val spec = WidgetSpec(
            backgroundColor = "#FFFFFF",
            padding = WidgetPadding(14f, 14f, 14f, 14f),
            spacing = 6f,
            children = listOf(
                WidgetNode.StackNode(
                    axis = StackAxis.HORIZONTAL,
                    alignContent = StackAlignMode.CENTER,
                    children = listOf(
                        WidgetNode.TextNode(
                            text = "среда → чт",
                            fontSize = 14f,
                            fontWeight = "bold",
                            textColor = "#2563EB"
                        ),
                        WidgetNode.SpacerNode(length = null),
                        WidgetNode.ChipNode(
                            text = "13:08",
                            backgroundColor = "#F1F5F9",
                            textColor = "#0F172A",
                            fontSize = 11f
                        )
                    )
                ),
                WidgetNode.StackNode(
                    axis = StackAxis.VERTICAL,
                    backgroundColor = "#F8FAFC",
                    cornerRadius = 10f,
                    borderColor = "#E2E8F0",
                    borderWidth = 1f,
                    padding = WidgetPadding(8f, 10f, 8f, 10f),
                    spacing = 4f,
                    children = listOf(
                        WidgetNode.StackNode(
                            axis = StackAxis.HORIZONTAL,
                            children = listOf(
                                WidgetNode.ChipNode("уроки всё", "#EDE9FE", "#7C3AED", 10f),
                                WidgetNode.SpacerNode(length = null),
                                WidgetNode.TextNode(
                                    text = "дальше: четверг",
                                    fontSize = 11f,
                                    fontWeight = "regular",
                                    textColor = "#64748B",
                                    align = TextAlignMode.RIGHT
                                )
                            )
                        ),
                        WidgetNode.TextNode(
                            text = "первый в 08:50: история (306.1)",
                            fontSize = 13f,
                            fontWeight = "semibold",
                            textColor = "#0F172A"
                        )
                    )
                ),
                WidgetNode.DividerNode("#E2E8F0", 1f),
                WidgetNode.ProgressNode(value = 3f, max = 6f, color = "#2563EB", trackColor = "#E2E8F0", height = 6f)
            )
        )

        val bitmap = WidgetBitmapRenderer.render(context, spec, widthDp = 336f, heightDp = 168f)
        assertTrue(bitmap.width > 0)
        assertTrue(bitmap.height > 0)
        assertTrue(bitmap.width * bitmap.height <= 650_000)
    }

    @Test
    fun `renders fallback widget cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bitmap = WidgetBitmapRenderer.renderFallback(
            context = context,
            title = "скриптлет",
            message = "вызови Script.setWidget(w) в конце скрипта.",
            widthDp = 336f,
            heightDp = 168f
        )
        assertTrue(bitmap.width > 0)
        assertTrue(bitmap.height > 0)
    }

    @Test
    fun `renderWithHitRegions produces hit region for ButtonNode`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val spec = WidgetSpec(
            backgroundColor = "#FFFFFF",
            padding = WidgetPadding(12f, 12f, 12f, 12f),
            spacing = 8f,
            children = listOf(
                WidgetNode.TextNode(text = "счётчик: 3", fontSize = 15f),
                WidgetNode.ButtonNode(
                    text = "+1",
                    backgroundColor = "#007AFF",
                    textColor = "#FFFFFF",
                    actionId = "inc_btn"
                )
            )
        )

        val rendered = WidgetBitmapRenderer.renderWithHitRegions(
            context = context,
            spec = spec,
            widthDp = 336f,
            heightDp = 168f
        )
        assertTrue(rendered.bitmap.width > 0)
        assertTrue(rendered.hitRegions.any { it.actionId == "inc_btn" && it.widthDp > 0f && it.heightDp > 0f })
    }

    @Test
    fun `resolvePages auto-paginates overflowing 4x2 schedule and renders page bar hit regions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rows = (1..12).map { i ->
            WidgetNode.TextNode(text = "0${i}:00 предмет номер $i в кабинете 30$i", fontSize = 14f)
        }
        val spec = WidgetSpec(
            backgroundColor = "#FFFFFF",
            padding = WidgetPadding(12f, 12f, 12f, 12f),
            spacing = 6f,
            children = rows
        )

        val layout = WidgetBitmapRenderer.resolvePages(context, spec, widthDp = 336f, heightDp = 168f)
        assertTrue(layout.pages.size > 1)

        val rendered = WidgetBitmapRenderer.renderPageWithHitRegions(
            context = context,
            spec = spec,
            widthDp = 336f,
            heightDp = 168f,
            pageIndex = 0
        )
        assertTrue(rendered.bitmap.width > 0)
        assertTrue(rendered.hitRegions.any { it.actionId == WidgetBitmapRenderer.ACTION_PAGE_NEXT })

        val slices = WidgetBitmapRenderer.renderScrollSlices(
            context = context,
            children = spec.children,
            availWidthDp = 312f,
            bgColorHex = spec.backgroundColor,
            spacingDp = spec.spacing
        )
        assertTrue(slices.size >= 12)
    }

    @Test
    fun `renders colored inline SVG with gradient and built-in icons with hit regions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val svgMarkup = """
            <svg viewBox="0 0 40 40" xmlns="http://www.w3.org/2000/svg">
                <defs>
                    <linearGradient id="g1" x1="0" y1="0" x2="1" y2="1">
                        <stop offset="0%" stop-color="#38BDF8"/>
                        <stop offset="100%" stop-color="#6366F1"/>
                    </linearGradient>
                </defs>
                <rect x="2" y="2" width="36" height="36" rx="10" fill="url(#g1)"/>
                <circle cx="20" cy="20" r="8" fill="#FDE047"/>
            </svg>
        """.trimIndent()
        val spec = WidgetSpec(
            backgroundColor = "#FFFFFF",
            padding = WidgetPadding(12f, 12f, 12f, 12f),
            children = listOf(
                WidgetNode.StackNode(
                    axis = StackAxis.HORIZONTAL,
                    spacing = 8f,
                    children = listOf(
                        WidgetNode.SvgNode(svg = svgMarkup, width = 36f, height = 36f, actionId = "tap_svg"),
                        WidgetNode.SvgNode(iconName = "sun", width = 28f, height = 28f),
                        WidgetNode.SvgNode(iconName = "heart", width = 24f, height = 24f, tintColor = "#EF4444")
                    )
                )
            )
        )

        val rendered = WidgetBitmapRenderer.renderWithHitRegions(context, spec, widthDp = 255f, heightDp = 384f)
        assertTrue(rendered.bitmap.width > 0)
        assertTrue(rendered.hitRegions.any { it.actionId == "tap_svg" && it.widthDp > 0f && it.heightDp > 0f })
    }
}


