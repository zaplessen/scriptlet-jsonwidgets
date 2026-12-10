package com.example.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateUtils
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.engine.DateStyleMode
import com.example.engine.StackAlignMode
import com.example.engine.StackAxis
import com.example.engine.SvgRasterizer
import com.example.engine.TextAlignMode
import com.example.engine.WidgetNode
import com.example.engine.WidgetOverflowMode
import com.example.engine.WidgetPadding
import com.example.engine.WidgetSpec
import java.io.File
import java.io.FileOutputStream
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object WidgetBitmapRenderer {

    private const val MAX_BITMAP_PIXELS = 650_000f
    private const val MAX_BITMAP_SIDE_PX = 1440

    private val cachedTypefaces = ConcurrentHashMap<Int, Typeface>()
    private val fontFileLock = Any()

    data class WidgetHitRegion(
        val leftDp: Float,
        val topDp: Float,
        val widthDp: Float,
        val heightDp: Float,
        val url: String? = null,
        val actionId: String? = null
    )

    data class RenderedWidgetBitmap(
        val bitmap: Bitmap,
        val hitRegions: List<WidgetHitRegion>
    )

    const val ACTION_PAGE_PREV = "__page_prev"
    const val ACTION_PAGE_NEXT = "__page_next"
    const val ACTION_PAGE_GOTO_PREFIX = "__page_goto_"
    private const val PAGE_BAR_HEIGHT_DP = 24f
    private const val PAGE_BAR_GAP_DP = 4f

    data class ResolvedWidgetPage(
        val title: String,
        val backgroundColor: String?,
        val padding: WidgetPadding,
        val spacing: Float,
        val children: List<WidgetNode>
    )

    data class PaginatedWidgetLayout(
        val effectiveOverflow: WidgetOverflowMode,
        val fixedHeaderChildren: List<WidgetNode>,
        val pages: List<ResolvedWidgetPage>,
        val showPageBar: Boolean
    )

    data class RenderedSlice(
        val bitmap: Bitmap,
        val widthDp: Float,
        val heightDp: Float,
        val hitRegions: List<WidgetHitRegion>
    )

    fun containsScrollNode(node: WidgetNode): Boolean = when (node) {
        is WidgetNode.ScrollNode -> true
        is WidgetNode.StackNode -> node.children.any { containsScrollNode(it) }
        else -> false
    }

    fun unpackFlowChildren(children: List<WidgetNode>): List<WidgetNode> {
        val out = mutableListOf<WidgetNode>()
        for (child in children) {
            if (child is WidgetNode.StackNode &&
                child.axis == StackAxis.VERTICAL &&
                child.backgroundColor == null &&
                child.borderWidth <= 0f &&
                child.children.size > 1
            ) {
                out.addAll(unpackFlowChildren(child.children))
            } else {
                out.add(child)
            }
        }
        return out
    }

    fun resolvePages(
        context: Context,
        spec: WidgetSpec,
        widthDp: Float,
        heightDp: Float,
        overflowOverride: WidgetOverflowMode? = null
    ): PaginatedWidgetLayout {
        val safeW = widthDp.coerceAtLeast(100f)
        val safeH = heightDp.coerceAtLeast(60f)
        val hasScrollNode = spec.children.any { containsScrollNode(it) }

        if (spec.pages.isNotEmpty()) {
            val resolved = spec.pages.map { p ->
                ResolvedWidgetPage(
                    title = p.title,
                    backgroundColor = p.backgroundColor ?: spec.backgroundColor,
                    padding = p.padding ?: spec.padding,
                    spacing = p.spacing ?: spec.spacing,
                    children = p.children
                )
            }
            return PaginatedWidgetLayout(
                effectiveOverflow = WidgetOverflowMode.PAGES,
                fixedHeaderChildren = spec.children,
                pages = resolved,
                showPageBar = spec.showPageBar && resolved.size > 1
            )
        }

        val requestedMode = when {
            hasScrollNode -> WidgetOverflowMode.SCROLL
            overflowOverride != null -> overflowOverride
            else -> spec.overflowMode
        }

        if (requestedMode == WidgetOverflowMode.SCROLL) {
            return PaginatedWidgetLayout(
                effectiveOverflow = WidgetOverflowMode.SCROLL,
                fixedHeaderChildren = emptyList(),
                pages = listOf(
                    ResolvedWidgetPage(
                        title = "",
                        backgroundColor = spec.backgroundColor,
                        padding = spec.padding,
                        spacing = spec.spacing,
                        children = spec.children
                    )
                ),
                showPageBar = false
            )
        }

        val measureScale = 2f
        val fontScale = context.resources.configuration.fontScale.coerceIn(0.9f, 1.15f)
        val env = RenderEnv(context = context, scale = measureScale, fontScale = fontScale)
        val availW = env.dp((safeW - spec.padding.leading - spec.padding.trailing).coerceAtLeast(24f))
        val availH = env.dp((safeH - spec.padding.top - spec.padding.bottom).coerceAtLeast(20f))
        val spacingPx = env.dp(spec.spacing.coerceAtLeast(0f))

        val naturalHeightPx = measureNaturalColumnHeightPx(
            env = env,
            children = spec.children,
            availW = availW,
            availH = availH,
            spacingPx = spacingPx
        )

        if (requestedMode == WidgetOverflowMode.AUTO && naturalHeightPx <= availH + env.dp(2f)) {
            return PaginatedWidgetLayout(
                effectiveOverflow = WidgetOverflowMode.AUTO,
                fixedHeaderChildren = emptyList(),
                pages = listOf(
                    ResolvedWidgetPage(
                        title = "",
                        backgroundColor = spec.backgroundColor,
                        padding = spec.padding,
                        spacing = spec.spacing,
                        children = spec.children
                    )
                ),
                showPageBar = false
            )
        }

        val barReservePx = env.dp(PAGE_BAR_HEIGHT_DP + PAGE_BAR_GAP_DP)
        val pageMaxH = (availH - barReservePx).coerceAtLeast(env.dp(36f))

        val atomicItems = preparePaginatableItems(
            env = env,
            children = spec.children,
            availW = availW,
            pageMaxH = pageMaxH,
            rootSpacingPx = spacingPx
        )

        val buckets = mutableListOf<MutableList<WidgetNode>>()
        var currentBucket = mutableListOf<WidgetNode>()
        var currentHeightPx = 0f

        for (item in atomicItems) {
            if (item is WidgetNode.SpacerNode && item.length == null) continue
            val itemHeightPx = measureNode(
                env = env,
                node = item,
                availW = availW,
                availH = pageMaxH,
                fillWidth = true,
                shrinkToFit = false
            ).height

            val needsGap = currentBucket.isNotEmpty() &&
                item !is WidgetNode.SpacerNode &&
                currentBucket.last() !is WidgetNode.SpacerNode
            val nextHeight = currentHeightPx + (if (needsGap) spacingPx else 0f) + itemHeightPx

            if (currentBucket.isNotEmpty() && nextHeight > pageMaxH + env.dp(1f)) {
                buckets.add(currentBucket)
                currentBucket = mutableListOf()
                currentHeightPx = 0f
                if (item !is WidgetNode.SpacerNode) {
                    currentBucket.add(item)
                    currentHeightPx = itemHeightPx
                }
            } else {
                if (currentBucket.isEmpty() && item is WidgetNode.SpacerNode) {
                    continue
                }
                currentBucket.add(item)
                currentHeightPx = nextHeight
            }
        }
        if (currentBucket.isNotEmpty()) {
            buckets.add(currentBucket)
        }
        if (buckets.isEmpty()) {
            buckets.add(spec.children.toMutableList())
        }

        val resolvedPages = buckets.mapIndexed { index, list ->
            ResolvedWidgetPage(
                title = "${index + 1}",
                backgroundColor = spec.backgroundColor,
                padding = spec.padding,
                spacing = spec.spacing,
                children = list
            )
        }

        val showBar = spec.showPageBar && resolvedPages.size > 1
        return PaginatedWidgetLayout(
            effectiveOverflow = if (resolvedPages.size > 1 || requestedMode == WidgetOverflowMode.PAGES) {
                WidgetOverflowMode.PAGES
            } else {
                WidgetOverflowMode.AUTO
            },
            fixedHeaderChildren = emptyList(),
            pages = resolvedPages,
            showPageBar = showBar
        )
    }

    private fun measureNaturalColumnHeightPx(
        env: RenderEnv,
        children: List<WidgetNode>,
        availW: Float,
        availH: Float,
        spacingPx: Float
    ): Float {
        var total = 0f
        children.forEachIndexed { idx, child ->
            if (idx > 0 && child !is WidgetNode.SpacerNode && children[idx - 1] !is WidgetNode.SpacerNode) {
                total += spacingPx
            }
            if (child is WidgetNode.SpacerNode) {
                if (child.length != null) {
                    total += env.dp(child.length.coerceAtLeast(0f))
                }
            } else {
                total += measureNode(
                    env = env,
                    node = child,
                    availW = availW,
                    availH = availH,
                    fillWidth = true,
                    shrinkToFit = false
                ).height
            }
        }
        return total
    }

    private fun preparePaginatableItems(
        env: RenderEnv,
        children: List<WidgetNode>,
        availW: Float,
        pageMaxH: Float,
        rootSpacingPx: Float
    ): List<WidgetNode> {
        val result = mutableListOf<WidgetNode>()
        for (child in children) {
            if (child is WidgetNode.StackNode &&
                child.axis == StackAxis.VERTICAL &&
                child.children.size > 1
            ) {
                val stackHeight = measureNode(
                    env = env,
                    node = child,
                    availW = availW,
                    availH = pageMaxH,
                    fillWidth = true,
                    shrinkToFit = false
                ).height
                if (stackHeight > pageMaxH * 0.45f) {
                    if (child.backgroundColor == null && child.borderWidth <= 0f) {
                        result.addAll(
                            preparePaginatableItems(env, child.children, availW, pageMaxH, env.dp(child.spacing))
                        )
                    } else {
                        result.addAll(splitStyledVerticalStack(env, child, availW, pageMaxH))
                    }
                    continue
                }
            }
            result.add(child)
        }
        return result
    }

    private fun splitStyledVerticalStack(
        env: RenderEnv,
        stack: WidgetNode.StackNode,
        availW: Float,
        pageMaxH: Float
    ): List<WidgetNode.StackNode> {
        val innerW = (availW - env.dp(stack.padding.leading) - env.dp(stack.padding.trailing)).coerceAtLeast(10f)
        val innerMaxH = (pageMaxH - env.dp(stack.padding.top) - env.dp(stack.padding.bottom)).coerceAtLeast(24f)
        val stackSpacing = env.dp(stack.spacing.coerceAtLeast(0f))

        val chunks = mutableListOf<List<WidgetNode>>()
        var cur = mutableListOf<WidgetNode>()
        var curH = 0f

        for (child in stack.children) {
            if (child is WidgetNode.SpacerNode && child.length == null) continue
            val h = measureNode(env, child, innerW, innerMaxH, fillWidth = true, shrinkToFit = false).height
            val gap = if (cur.isNotEmpty() && child !is WidgetNode.SpacerNode && cur.last() !is WidgetNode.SpacerNode) stackSpacing else 0f
            if (cur.isNotEmpty() && curH + gap + h > innerMaxH) {
                chunks.add(cur)
                cur = mutableListOf(child)
                curH = h
            } else {
                cur.add(child)
                curH += gap + h
            }
        }
        if (cur.isNotEmpty()) chunks.add(cur)
        return chunks.map { chunk -> stack.copy(children = chunk) }
    }

    fun render(
        context: Context,
        spec: WidgetSpec,
        widthDp: Float,
        heightDp: Float
    ): Bitmap = renderWithHitRegions(context, spec, widthDp, heightDp).bitmap

    fun renderWithHitRegions(
        context: Context,
        spec: WidgetSpec,
        widthDp: Float,
        heightDp: Float
    ): RenderedWidgetBitmap = renderPageWithHitRegions(
        context = context,
        spec = spec,
        widthDp = widthDp,
        heightDp = heightDp,
        pageIndex = 0,
        overflowOverride = null
    )

    fun renderPageWithHitRegions(
        context: Context,
        spec: WidgetSpec,
        widthDp: Float,
        heightDp: Float,
        pageIndex: Int = 0,
        overflowOverride: WidgetOverflowMode? = null
    ): RenderedWidgetBitmap {
        val layoutInfo = resolvePages(
            context = context,
            spec = spec,
            widthDp = widthDp,
            heightDp = heightDp,
            overflowOverride = overflowOverride
        )
        val totalPages = layoutInfo.pages.size.coerceAtLeast(1)
        val safePageIndex = pageIndex.coerceIn(0, totalPages - 1)
        val activePage = layoutInfo.pages[safePageIndex]

        val metrics = context.resources.displayMetrics
        val baseDensity = metrics.density.coerceIn(1.5f, 3.0f)
        val safeW = widthDp.coerceAtLeast(100f)
        val safeH = heightDp.coerceAtLeast(60f)

        val rawPixels = (safeW * baseDensity) * (safeH * baseDensity)
        val pixelScale = if (rawPixels > MAX_BITMAP_PIXELS) {
            sqrt(MAX_BITMAP_PIXELS / rawPixels)
        } else {
            1f
        }
        var scale = baseDensity * pixelScale

        val maxSideScale = min(
            MAX_BITMAP_SIDE_PX / (safeW * scale),
            MAX_BITMAP_SIDE_PX / (safeH * scale)
        )
        if (maxSideScale < 1f) {
            scale *= maxSideScale
        }

        val widthPx = (safeW * scale).toInt().coerceAtLeast(120)
        val heightPx = (safeH * scale).toInt().coerceAtLeast(80)
        val fontScale = context.resources.configuration.fontScale.coerceIn(0.9f, 1.15f)

        val env = RenderEnv(
            context = context,
            scale = scale,
            fontScale = fontScale
        )

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val solidHex = activePage.backgroundColor
            ?: spec.backgroundGradient?.colors?.firstOrNull()
            ?: spec.backgroundColor
        val bgColor = parseAndroidColor(solidHex, Color.WHITE)
        canvas.drawColor(bgColor)

        val pad = activePage.padding
        val pTop = env.dp(pad.top)
        val pLead = env.dp(pad.leading)
        val pBot = env.dp(pad.bottom)
        val pTrail = env.dp(pad.trailing)

        val barReservePx = if (layoutInfo.showPageBar) env.dp(PAGE_BAR_HEIGHT_DP + PAGE_BAR_GAP_DP) else 0f
        val availW = (widthPx - pLead - pTrail).coerceAtLeast(1f)
        val availH = (heightPx - pTop - pBot - barReservePx).coerceAtLeast(0f)
        val spacing = env.dp(activePage.spacing.coerceAtLeast(0f))

        val combinedChildren = if (layoutInfo.fixedHeaderChildren.isNotEmpty()) {
            layoutInfo.fixedHeaderChildren + activePage.children
        } else {
            activePage.children
        }

        val columnLayout = measureColumnItems(
            env = env,
            children = combinedChildren,
            availW = availW,
            availH = availH,
            spacing = spacing,
            fillWidth = true
        )

        val hitRegions = mutableListOf<WidgetHitRegion>()
        val contentClipSaved = canvas.save()
        canvas.clipRect(0f, 0f, widthPx.toFloat(), (heightPx - pBot - barReservePx).coerceAtLeast(0f))
        drawVerticalItems(
            canvas = canvas,
            items = columnLayout.items,
            startX = pLead,
            startY = pTop,
            spacing = spacing,
            scale = scale,
            hitRegions = hitRegions
        )
        canvas.restoreToCount(contentClipSaved)

        if (layoutInfo.showPageBar) {
            val barH = env.dp(PAGE_BAR_HEIGHT_DP)
            val barTop = (heightPx - pBot - barH).coerceAtLeast(pTop)
            drawPageBar(
                env = env,
                canvas = canvas,
                bgColor = bgColor,
                left = pLead,
                top = barTop,
                width = availW,
                height = barH,
                pages = layoutInfo.pages,
                activeIndex = safePageIndex,
                scale = scale,
                hitRegions = hitRegions
            )
        }

        return RenderedWidgetBitmap(
            bitmap = bitmap,
            hitRegions = hitRegions
        )
    }

    fun renderScrollSlices(
        context: Context,
        children: List<WidgetNode>,
        availWidthDp: Float,
        bgColorHex: String?,
        spacingDp: Float = 4f
    ): List<RenderedSlice> {
        if (children.isEmpty()) return emptyList()
        val unpacked = unpackFlowChildren(children)
        val safeW = availWidthDp.coerceAtLeast(60f)
        val density = context.resources.displayMetrics.density.coerceIn(1.25f, 2.25f)
        val itemScale = if (unpacked.size > 12) min(density, 1.65f) else density
        val fontScale = context.resources.configuration.fontScale.coerceIn(0.9f, 1.15f)
        val env = RenderEnv(context = context, scale = itemScale, fontScale = fontScale)
        val availW = env.dp(safeW)
        val bgColor = parseAndroidColor(bgColorHex, Color.WHITE)
        val maxSliceH = env.dp(180f)
        val bottomPadPx = env.dp(spacingDp.coerceAtLeast(0f))

        return unpacked.mapNotNull { node ->
            if (node is WidgetNode.SpacerNode && node.length == null) return@mapNotNull null
            val measured = measureNode(
                env = env,
                node = node,
                availW = availW,
                availH = maxSliceH,
                fillWidth = true,
                shrinkToFit = false
            )
            val bmpW = ceil(availW).toInt().coerceAtLeast(16)
            val bmpH = ceil(measured.height + bottomPadPx).toInt().coerceAtLeast(6)
            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(bgColor)
            val hitRegions = mutableListOf<WidgetHitRegion>()
            drawNode(canvas, measured, 0f, 0f, itemScale, hitRegions)
            RenderedSlice(
                bitmap = bmp,
                widthDp = safeW,
                heightDp = bmpH / itemScale,
                hitRegions = hitRegions
            )
        }
    }

    private fun drawPageBar(
        env: RenderEnv,
        canvas: Canvas,
        bgColor: Int,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        pages: List<ResolvedWidgetPage>,
        activeIndex: Int,
        scale: Float,
        hitRegions: MutableList<WidgetHitRegion>
    ) {
        val isDarkBg = isColorDark(bgColor)
        val pillBg = if (isDarkBg) Color.argb(38, 255, 255, 255) else Color.argb(18, 15, 23, 42)
        val activePillBg = Color.parseColor("#007AFF")
        val textMain = if (isDarkBg) Color.parseColor("#F8FAFC") else Color.parseColor("#0F172A")
        val textMuted = if (isDarkBg) Color.parseColor("#94A3B8") else Color.parseColor("#64748B")

        val arrowW = min(env.dp(32f), width * 0.22f)
        val arrowR = height / 2f

        // Prev arrow
        val prevRect = RectF(left, top, left + arrowW, top + height)
        val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = pillBg
        }
        canvas.drawRoundRect(prevRect, arrowR, arrowR, arrowPaint)
        drawCenteredText(
            env = env,
            canvas = canvas,
            text = "‹",
            rect = prevRect,
            textSizeSp = 14f,
            color = if (activeIndex > 0) textMain else textMuted,
            weight = "bold"
        )
        recordHitRegionIfInteractive(
            x = prevRect.left,
            y = prevRect.top,
            w = prevRect.width(),
            h = prevRect.height(),
            scale = scale,
            url = null,
            actionId = ACTION_PAGE_PREV,
            hitRegions = hitRegions
        )

        // Next arrow
        val nextRect = RectF(left + width - arrowW, top, left + width, top + height)
        canvas.drawRoundRect(nextRect, arrowR, arrowR, arrowPaint)
        drawCenteredText(
            env = env,
            canvas = canvas,
            text = "›",
            rect = nextRect,
            textSizeSp = 14f,
            color = if (activeIndex < pages.lastIndex) textMain else textMuted,
            weight = "bold"
        )
        recordHitRegionIfInteractive(
            x = nextRect.left,
            y = nextRect.top,
            w = nextRect.width(),
            h = nextRect.height(),
            scale = scale,
            url = null,
            actionId = ACTION_PAGE_NEXT,
            hitRegions = hitRegions
        )

        // Center clickable page tabs or page counter
        val centerLeft = prevRect.right + env.dp(6f)
        val centerRight = nextRect.left - env.dp(6f)
        val centerW = (centerRight - centerLeft).coerceAtLeast(0f)
        if (centerW <= env.dp(20f)) return

        val showTabs = pages.size in 2..5
        if (showTabs) {
            val gap = env.dp(4f)
            val tabCount = pages.size
            val tabW = ((centerW - gap * (tabCount - 1)) / tabCount).coerceAtLeast(env.dp(18f))
            pages.forEachIndexed { idx, page ->
                val tLeft = centerLeft + idx * (tabW + gap)
                val tRect = RectF(tLeft, top + env.dp(1f), tLeft + tabW, top + height - env.dp(1f))
                val isActive = idx == activeIndex
                val tabPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = if (isActive) activePillBg else pillBg
                }
                canvas.drawRoundRect(tRect, tRect.height() / 2f, tRect.height() / 2f, tabPaint)
                val label = page.title.trim().takeIf { it.isNotEmpty() } ?: "${idx + 1}"
                drawCenteredText(
                    env = env,
                    canvas = canvas,
                    text = label,
                    rect = tRect,
                    textSizeSp = 10f,
                    color = if (isActive) Color.WHITE else textMain,
                    weight = if (isActive) "bold" else "medium"
                )
                recordHitRegionIfInteractive(
                    x = tRect.left,
                    y = tRect.top,
                    w = tRect.width(),
                    h = tRect.height(),
                    scale = scale,
                    url = null,
                    actionId = "$ACTION_PAGE_GOTO_PREFIX$idx",
                    hitRegions = hitRegions
                )
            }
        } else {
            val badgeRect = RectF(centerLeft, top + env.dp(1f), centerRight, top + height - env.dp(1f))
            val activeTitle = pages[activeIndex].title.trim()
            val badgeText = if (activeTitle.isNotEmpty() && activeTitle != "${activeIndex + 1}") {
                "$activeTitle • ${activeIndex + 1}/${pages.size}"
            } else {
                "${activeIndex + 1} / ${pages.size}"
            }
            drawCenteredText(
                env = env,
                canvas = canvas,
                text = badgeText,
                rect = badgeRect,
                textSizeSp = 10.5f,
                color = textMain,
                weight = "semibold"
            )
            recordHitRegionIfInteractive(
                x = badgeRect.left,
                y = badgeRect.top,
                w = badgeRect.width(),
                h = badgeRect.height(),
                scale = scale,
                url = null,
                actionId = ACTION_PAGE_NEXT,
                hitRegions = hitRegions
            )
        }
    }

    private fun drawCenteredText(
        env: RenderEnv,
        canvas: Canvas,
        text: String,
        rect: RectF,
        textSizeSp: Float,
        color: Int,
        weight: String
    ) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = env.typeface(weight)
            textSize = env.sp(textSizeSp)
            this.color = color
        }
        val maxW = (rect.width() - env.dp(6f)).toInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, maxW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(1)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(true)
            .build()
        canvas.save()
        val drawX = rect.left + (rect.width() - layout.width) / 2f
        val drawY = rect.top + (rect.height() - layout.height) / 2f
        canvas.translate(drawX, drawY)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun isColorDark(color: Int): Boolean {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        val luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
        return luminance < 0.5
    }

    fun renderFallback(
        context: Context,
        title: String,
        message: String,
        widthDp: Float,
        heightDp: Float
    ): Bitmap {
        val fallbackSpec = WidgetSpec(
            backgroundColor = "#FFFFFF",
            padding = com.example.engine.WidgetPadding(14f, 14f, 14f, 14f),
            spacing = 6f,
            children = listOf(
                WidgetNode.SpacerNode(length = null),
                WidgetNode.TextNode(
                    text = title,
                    fontSize = 14f,
                    fontWeight = "bold",
                    textColor = "#007AFF",
                    lineLimit = 1
                ),
                WidgetNode.TextNode(
                    text = message,
                    fontSize = 12f,
                    fontWeight = "regular",
                    textColor = "#475569",
                    lineLimit = 4
                ),
                WidgetNode.SpacerNode(length = null)
            )
        )
        return render(context, fallbackSpec, widthDp, heightDp)
    }

    private class RenderEnv(
        val context: Context,
        val scale: Float,
        val fontScale: Float
    ) {
        fun dp(value: Float): Float = value * scale
        fun sp(value: Float): Float = value * scale * fontScale
        fun typeface(weight: String): Typeface = getSfProTypeface(context, mapWeightToAxis(weight))
    }

    private sealed interface MeasuredNode {
        val width: Float
        val height: Float
    }

    private data class MeasuredSpacer(
        override val width: Float,
        override val height: Float,
        val isFlexible: Boolean
    ) : MeasuredNode

    private data class MeasuredText(
        val layout: StaticLayout,
        val url: String?,
        val actionId: String?,
        override val width: Float,
        override val height: Float
    ) : MeasuredNode

    private data class MeasuredChip(
        val layout: StaticLayout,
        val bgColor: Int,
        val padH: Float,
        val padV: Float,
        val url: String?,
        val actionId: String?,
        override val width: Float,
        override val height: Float
    ) : MeasuredNode

    private data class MeasuredButton(
        val layout: StaticLayout,
        val bgColor: Int,
        val borderColor: Int?,
        val borderWidth: Float,
        val cornerRadius: Float,
        val padH: Float,
        val padV: Float,
        val url: String?,
        val actionId: String?,
        override val width: Float,
        override val height: Float
    ) : MeasuredNode

    private data class MeasuredProgress(
        val ratio: Float,
        val fillColor: Int,
        val trackColor: Int,
        override val width: Float,
        override val height: Float
    ) : MeasuredNode

    private data class MeasuredDivider(
        val color: Int,
        override val width: Float,
        override val height: Float
    ) : MeasuredNode

    private data class MeasuredSvg(
        val svg: String,
        val iconName: String?,
        val tintColor: Int?,
        val cornerRadius: Float,
        val bgColor: Int?,
        val url: String?,
        val actionId: String?,
        override val width: Float,
        override val height: Float
    ) : MeasuredNode

    private data class MeasuredStack(
        val axis: StackAxis,
        val alignContent: StackAlignMode,
        val spacing: Float,
        val bgColor: Int?,
        val borderColor: Int?,
        val borderWidth: Float,
        val cornerRadius: Float,
        val padTop: Float,
        val padLead: Float,
        val padBot: Float,
        val padTrail: Float,
        val url: String?,
        val actionId: String?,
        val items: List<MeasuredNode>,
        override val width: Float,
        override val height: Float
    ) : MeasuredNode

    private data class MeasuredContainerLayout(
        val items: List<MeasuredNode>,
        val maxChildWidth: Float,
        val totalHeight: Float
    )

    private fun measureColumnItems(
        env: RenderEnv,
        children: List<WidgetNode>,
        availW: Float,
        availH: Float,
        spacing: Float,
        fillWidth: Boolean
    ): MeasuredContainerLayout {
        if (children.isEmpty()) {
            return MeasuredContainerLayout(emptyList(), 0f, 0f)
        }

        val measured = arrayOfNulls<MeasuredNode>(children.size)
        var flexCount = 0
        var fixedHeight = 0f

        children.forEachIndexed { idx, child ->
            if (child is WidgetNode.SpacerNode) {
                if (child.length != null) {
                    val h = env.dp(child.length.coerceAtLeast(0f))
                    measured[idx] = MeasuredSpacer(width = 0f, height = h, isFlexible = false)
                    fixedHeight += h
                } else {
                    flexCount++
                }
            } else {
                val node = measureNode(
                    env = env,
                    node = child,
                    availW = availW,
                    availH = availH,
                    fillWidth = fillWidth,
                    shrinkToFit = !fillWidth
                )
                measured[idx] = node
                fixedHeight += node.height
            }
        }

        var spacingTotal = 0f
        for (i in 1 until children.size) {
            if (children[i] !is WidgetNode.SpacerNode && children[i - 1] !is WidgetNode.SpacerNode) {
                spacingTotal += spacing
            }
        }

        val remainingH = (availH - fixedHeight - spacingTotal).coerceAtLeast(0f)
        val flexEach = if (flexCount > 0) remainingH / flexCount else 0f

        val finalItems = ArrayList<MeasuredNode>(children.size)
        var maxW = 0f
        var totalH = spacingTotal
        children.forEachIndexed { idx, child ->
            val item = measured[idx] ?: MeasuredSpacer(width = 0f, height = flexEach, isFlexible = true)
            finalItems.add(item)
            maxW = max(maxW, item.width)
            totalH += item.height
        }

        return MeasuredContainerLayout(
            items = finalItems,
            maxChildWidth = maxW,
            totalHeight = totalH
        )
    }

    private fun measureNode(
        env: RenderEnv,
        node: WidgetNode,
        availW: Float,
        availH: Float,
        fillWidth: Boolean,
        shrinkToFit: Boolean
    ): MeasuredNode = when (node) {
        is WidgetNode.TextNode -> {
            val color = applyOpacity(parseAndroidColor(node.textColor, Color.parseColor("#0F172A")), node.textOpacity)
            measureTextBlock(
                env = env,
                text = node.text,
                fontSize = node.fontSize,
                fontWeight = node.fontWeight,
                color = color,
                align = node.align,
                lineLimit = node.lineLimit,
                availW = availW,
                fillWidth = fillWidth,
                shrinkToFit = shrinkToFit,
                url = node.url,
                actionId = node.actionId
            )
        }

        is WidgetNode.DateNode -> {
            val color = applyOpacity(parseAndroidColor(node.textColor, Color.parseColor("#0F172A")), node.textOpacity)
            measureTextBlock(
                env = env,
                text = formatDateNode(node),
                fontSize = node.fontSize,
                fontWeight = node.fontWeight,
                color = color,
                align = node.align,
                lineLimit = 1,
                availW = availW,
                fillWidth = fillWidth,
                shrinkToFit = shrinkToFit,
                url = null,
                actionId = null
            )
        }

        is WidgetNode.SpacerNode -> {
            val len = env.dp((node.length ?: 6f).coerceAtLeast(0f))
            MeasuredSpacer(width = len, height = len, isFlexible = node.length == null)
        }

        is WidgetNode.ProgressNode -> {
            val ratio = if (node.max > 0f) (node.value / node.max).coerceIn(0f, 1f) else 0f
            val fill = parseAndroidColor(node.color, Color.parseColor("#007AFF"))
            val track = parseAndroidColor(node.trackColor, Color.parseColor("#E2E8F0"))
            val h = env.dp(node.height.coerceIn(4f, 16f))
            MeasuredProgress(
                ratio = ratio,
                fillColor = fill,
                trackColor = track,
                width = availW,
                height = h
            )
        }

        is WidgetNode.ChipNode -> {
            val bg = parseAndroidColor(node.backgroundColor, Color.parseColor("#E2E8F0"))
            val fg = parseAndroidColor(node.textColor, Color.parseColor("#007AFF"))
            val padH = env.dp(8f)
            val padV = env.dp(3f)
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                typeface = env.typeface("bold")
                textSize = env.sp(node.fontSize.coerceAtLeast(8f))
                color = fg
            }
            val maxTextW = (availW - padH * 2f).coerceAtLeast(1f)
            val desired = ceil(Layout.getDesiredWidth(node.text, paint)).coerceAtLeast(1f)
            val layoutW = min(desired, maxTextW).toInt().coerceAtLeast(1)
            val layout = StaticLayout.Builder
                .obtain(node.text, 0, node.text.length, paint, layoutW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(1)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setIncludePad(true)
                .build()
            val textW = if (layout.lineCount > 0) ceil(layout.getLineWidth(0)) else layout.width.toFloat()
            MeasuredChip(
                layout = layout,
                bgColor = bg,
                padH = padH,
                padV = padV,
                url = node.url,
                actionId = node.actionId,
                width = min(textW + padH * 2f, availW),
                height = layout.height.toFloat() + padV * 2f
            )
        }

        is WidgetNode.ButtonNode -> {
            val bg = parseAndroidColor(node.backgroundColor, Color.parseColor("#007AFF"))
            val fg = parseAndroidColor(node.textColor, Color.parseColor("#FFFFFF"))
            val borderCol = node.borderColor?.let { parseAndroidColor(it, Color.parseColor("#CBD5E1")) }
            val borderW = env.dp(node.borderWidth.coerceAtLeast(0f))
            val corner = env.dp(node.cornerRadius.coerceAtLeast(0f))
            val padH = env.dp(node.paddingHorizontal.coerceAtLeast(6f))
            val padV = env.dp(node.paddingVertical.coerceAtLeast(4f))
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                typeface = env.typeface(node.fontWeight)
                textSize = env.sp(node.fontSize.coerceAtLeast(8f))
                color = fg
            }
            val maxTextW = (availW - padH * 2f).coerceAtLeast(1f)
            val desired = ceil(Layout.getDesiredWidth(node.text, paint)).coerceAtLeast(1f)
            val layoutW = min(desired, maxTextW).toInt().coerceAtLeast(1)
            val layout = StaticLayout.Builder
                .obtain(node.text, 0, node.text.length, paint, layoutW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(1)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setIncludePad(true)
                .build()
            val textW = if (layout.lineCount > 0) ceil(layout.getLineWidth(0)) else layout.width.toFloat()
            val naturalW = min(textW + padH * 2f, availW)
            val finalW = if (node.fillWidth && fillWidth) availW else naturalW
            MeasuredButton(
                layout = layout,
                bgColor = bg,
                borderColor = borderCol,
                borderWidth = borderW,
                cornerRadius = corner,
                padH = padH,
                padV = padV,
                url = node.url,
                actionId = node.actionId,
                width = finalW,
                height = layout.height.toFloat() + padV * 2f
            )
        }

        is WidgetNode.DividerNode -> {
            val color = parseAndroidColor(node.color, Color.parseColor("#E2E8F0"))
            val h = env.dp(node.thickness.coerceAtLeast(1f))
            MeasuredDivider(color = color, width = availW, height = h)
        }

        is WidgetNode.SvgNode -> {
            val rawW = env.dp(node.width.coerceIn(8f, 360f))
            val rawH = env.dp(node.height.coerceIn(8f, 360f))
            val maxW = availW.coerceAtLeast(1f)
            val maxH = if (availH > 1f) availH else rawH
            val ratio = min(1f, min(maxW / rawW, maxH / rawH))
            val w = (rawW * ratio).coerceAtLeast(1f)
            val h = (rawH * ratio).coerceAtLeast(1f)
            val tint = node.tintColor?.let { parseAndroidColor(it, Color.BLACK) }
            val bg = node.backgroundColor?.let { parseAndroidColor(it, Color.TRANSPARENT) }
            MeasuredSvg(
                svg = node.svg,
                iconName = node.iconName,
                tintColor = tint,
                cornerRadius = env.dp(node.cornerRadius.coerceAtLeast(0f)),
                bgColor = bg,
                url = node.url,
                actionId = node.actionId,
                width = w,
                height = h
            )
        }

        is WidgetNode.StackNode -> measureStack(
            env = env,
            node = node,
            availW = availW,
            availH = availH,
            fillWidth = fillWidth
        )

        is WidgetNode.ScrollNode -> {
            val asStack = WidgetNode.StackNode(
                axis = StackAxis.VERTICAL,
                spacing = node.spacing,
                backgroundColor = node.backgroundColor,
                cornerRadius = node.cornerRadius,
                borderWidth = node.borderWidth,
                borderColor = node.borderColor,
                padding = node.padding,
                children = node.children
            )
            val maxBoxH = node.maxHeight?.let { env.dp(it.coerceAtLeast(24f)) } ?: availH
            val measured = measureStack(
                env = env,
                node = asStack,
                availW = availW,
                availH = maxBoxH,
                fillWidth = fillWidth
            )
            measured.copy(height = min(measured.height, maxBoxH))
        }
    }

    private fun measureTextBlock(
        env: RenderEnv,
        text: String,
        fontSize: Float,
        fontWeight: String,
        color: Int,
        align: TextAlignMode,
        lineLimit: Int,
        availW: Float,
        fillWidth: Boolean,
        shrinkToFit: Boolean,
        url: String?,
        actionId: String?
    ): MeasuredText {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = env.typeface(fontWeight)
            textSize = env.sp(fontSize.coerceAtLeast(6f))
            this.color = color
        }

        val maxWInt = availW.toInt().coerceAtLeast(1)
        val layoutW = if (shrinkToFit || !fillWidth) {
            val desired = ceil(Layout.getDesiredWidth(text, paint)).toInt().coerceAtLeast(1)
            min(desired, maxWInt).coerceAtLeast(1)
        } else {
            maxWInt
        }

        val layoutAlign = when (align) {
            TextAlignMode.LEFT -> Layout.Alignment.ALIGN_NORMAL
            TextAlignMode.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlignMode.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }

        val builder = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, layoutW)
            .setAlignment(layoutAlign)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(true)
        if (lineLimit > 0) {
            builder.setMaxLines(lineLimit)
        }
        val staticLayout = builder.build()

        val actualWidth = if (shrinkToFit || !fillWidth) {
            var widestLine = 0f
            for (i in 0 until staticLayout.lineCount) {
                widestLine = max(widestLine, staticLayout.getLineWidth(i))
            }
            min(ceil(widestLine + 1f), availW)
        } else {
            availW
        }

        return MeasuredText(
            layout = staticLayout,
            url = url,
            actionId = actionId,
            width = actualWidth,
            height = staticLayout.height.toFloat()
        )
    }

    private fun measureStack(
        env: RenderEnv,
        node: WidgetNode.StackNode,
        availW: Float,
        availH: Float,
        fillWidth: Boolean
    ): MeasuredStack {
        val pTop = env.dp(node.padding.top)
        val pLead = env.dp(node.padding.leading)
        val pBot = env.dp(node.padding.bottom)
        val pTrail = env.dp(node.padding.trailing)
        val spacing = env.dp(node.spacing.coerceAtLeast(0f))
        val corner = env.dp(node.cornerRadius.coerceAtLeast(0f))
        val borderW = env.dp(node.borderWidth.coerceAtLeast(0f))
        val bgColor = node.backgroundColor?.let { parseAndroidColor(it, Color.parseColor("#F1F5F9")) }
        val borderColor = node.borderColor?.let { parseAndroidColor(it, Color.parseColor("#CBD5E1")) }

        val innerW = (availW - pLead - pTrail).coerceAtLeast(1f)
        val innerH = (availH - pTop - pBot).coerceAtLeast(0f)

        if (node.axis == StackAxis.VERTICAL) {
            val colLayout = measureColumnItems(
                env = env,
                children = node.children,
                availW = innerW,
                availH = innerH,
                spacing = spacing,
                fillWidth = fillWidth
            )
            val totalW = if (fillWidth) availW else min(availW, colLayout.maxChildWidth + pLead + pTrail)
            val totalH = colLayout.totalHeight + pTop + pBot
            return MeasuredStack(
                axis = StackAxis.VERTICAL,
                alignContent = node.alignContent,
                spacing = spacing,
                bgColor = bgColor,
                borderColor = borderColor,
                borderWidth = borderW,
                cornerRadius = corner,
                padTop = pTop,
                padLead = pLead,
                padBot = pBot,
                padTrail = pTrail,
                url = node.url,
                actionId = node.actionId,
                items = colLayout.items,
                width = totalW,
                height = totalH
            )
        }

        // Horizontal Row layout
        val children = node.children
        var rowSpacingTotal = 0f
        for (i in 1 until children.size) {
            if (children[i] !is WidgetNode.SpacerNode && children[i - 1] !is WidgetNode.SpacerNode) {
                rowSpacingTotal += spacing
            }
        }

        val measured = arrayOfNulls<MeasuredNode>(children.size)
        val flexWeights = FloatArray(children.size)
        var totalFlexWeight = 0f
        var fixedW = 0f

        children.forEachIndexed { idx, child ->
            when {
                child is WidgetNode.SpacerNode && child.length == null -> {
                    flexWeights[idx] = 1f
                    totalFlexWeight += 1f
                }
                child is WidgetNode.SpacerNode && child.length != null -> {
                    val w = env.dp(child.length.coerceAtLeast(0f))
                    measured[idx] = MeasuredSpacer(width = w, height = 0f, isFlexible = false)
                    fixedW += w
                }
                child is WidgetNode.StackNode && child.weight > 0f -> {
                    flexWeights[idx] = child.weight
                    totalFlexWeight += child.weight
                }
                child is WidgetNode.ProgressNode || child is WidgetNode.DividerNode -> {
                    flexWeights[idx] = 1f
                    totalFlexWeight += 1f
                }
                else -> {
                    val item = measureNode(
                        env = env,
                        node = child,
                        availW = innerW,
                        availH = innerH,
                        fillWidth = false,
                        shrinkToFit = true
                    )
                    measured[idx] = item
                    fixedW += item.width
                }
            }
        }

        // If fixed/intrinsic items overflow row width, shrink widest text/stack/button items gracefully
        val maxAllowedFixed = (innerW - rowSpacingTotal).coerceAtLeast(1f)
        if (fixedW > maxAllowedFixed) {
            val shrinkableIndices = children.indices.filter { idx ->
                val c = children[idx]
                measured[idx] != null && (c is WidgetNode.TextNode || c is WidgetNode.DateNode || c is WidgetNode.StackNode || c is WidgetNode.ButtonNode)
            }
            val totalShrinkableW = shrinkableIndices.sumOf { (measured[it]?.width ?: 0f).toDouble() }.toFloat()
            val nonShrinkableW = fixedW - totalShrinkableW
            val targetShrinkableBudget = (maxAllowedFixed - nonShrinkableW).coerceAtLeast(shrinkableIndices.size * 12f)
            if (totalShrinkableW > 0f && targetShrinkableBudget > 0f) {
                val ratio = (targetShrinkableBudget / totalShrinkableW).coerceIn(0.15f, 1f)
                fixedW = nonShrinkableW
                shrinkableIndices.forEach { idx ->
                    val prev = measured[idx] ?: return@forEach
                    val newAvail = (prev.width * ratio).coerceAtLeast(12f)
                    val remeasured = measureNode(
                        env = env,
                        node = children[idx],
                        availW = newAvail,
                        availH = innerH,
                        fillWidth = false,
                        shrinkToFit = true
                    )
                    measured[idx] = remeasured
                    fixedW += remeasured.width
                }
            }
        }

        val remainingW = (innerW - fixedW - rowSpacingTotal).coerceAtLeast(0f)
        val finalItems = ArrayList<MeasuredNode>(children.size)
        var maxChildH = 0f
        var usedW = rowSpacingTotal

        children.forEachIndexed { idx, child ->
            val wWeight = flexWeights[idx]
            val item: MeasuredNode = if (wWeight > 0f) {
                val allocW = if (totalFlexWeight > 0f) remainingW * (wWeight / totalFlexWeight) else 0f
                when (child) {
                    is WidgetNode.SpacerNode -> MeasuredSpacer(width = allocW, height = 0f, isFlexible = true)
                    is WidgetNode.StackNode -> measureStack(
                        env = env,
                        node = child,
                        availW = allocW.coerceAtLeast(1f),
                        availH = innerH,
                        fillWidth = true
                    )
                    else -> measureNode(
                        env = env,
                        node = child,
                        availW = allocW.coerceAtLeast(1f),
                        availH = innerH,
                        fillWidth = true,
                        shrinkToFit = false
                    )
                }
            } else {
                measured[idx] ?: MeasuredSpacer(0f, 0f, false)
            }
            finalItems.add(item)
            maxChildH = max(maxChildH, item.height)
            usedW += item.width
        }

        val totalW = if (fillWidth) availW else min(availW, usedW + pLead + pTrail)
        val totalH = maxChildH + pTop + pBot

        return MeasuredStack(
            axis = StackAxis.HORIZONTAL,
            alignContent = node.alignContent,
            spacing = spacing,
            bgColor = bgColor,
            borderColor = borderColor,
            borderWidth = borderW,
            cornerRadius = corner,
            padTop = pTop,
            padLead = pLead,
            padBot = pBot,
            padTrail = pTrail,
            url = node.url,
            actionId = node.actionId,
            items = finalItems,
            width = totalW,
            height = totalH
        )
    }

    private fun drawVerticalItems(
        canvas: Canvas,
        items: List<MeasuredNode>,
        startX: Float,
        startY: Float,
        spacing: Float,
        scale: Float,
        hitRegions: MutableList<WidgetHitRegion>
    ) {
        var curY = startY
        items.forEachIndexed { idx, item ->
            if (idx > 0 && item !is MeasuredSpacer && items[idx - 1] !is MeasuredSpacer) {
                curY += spacing
            }
            drawNode(canvas, item, startX, curY, scale, hitRegions)
            curY += item.height
        }
    }

    private fun recordHitRegionIfInteractive(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        scale: Float,
        url: String?,
        actionId: String?,
        hitRegions: MutableList<WidgetHitRegion>
    ) {
        if (!url.isNullOrBlank() || !actionId.isNullOrBlank()) {
            hitRegions.add(
                WidgetHitRegion(
                    leftDp = (x / scale).coerceAtLeast(0f),
                    topDp = (y / scale).coerceAtLeast(0f),
                    widthDp = (w / scale).coerceAtLeast(1f),
                    heightDp = (h / scale).coerceAtLeast(1f),
                    url = url?.takeIf { it.isNotBlank() },
                    actionId = actionId?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    private fun drawNode(
        canvas: Canvas,
        node: MeasuredNode,
        x: Float,
        y: Float,
        scale: Float,
        hitRegions: MutableList<WidgetHitRegion>
    ) {
        when (node) {
            is MeasuredSpacer -> Unit

            is MeasuredText -> {
                canvas.save()
                canvas.translate(x, y)
                node.layout.draw(canvas)
                canvas.restore()
                recordHitRegionIfInteractive(x, y, node.width, node.height, scale, node.url, node.actionId, hitRegions)
            }

            is MeasuredChip -> {
                val rect = RectF(x, y, x + node.width, y + node.height)
                val radius = node.height / 2f
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = node.bgColor
                }
                canvas.drawRoundRect(rect, radius, radius, bgPaint)
                canvas.save()
                val textDrawX = x + (node.width - node.layout.width) / 2f
                val textDrawY = y + node.padV
                canvas.translate(textDrawX, textDrawY)
                node.layout.draw(canvas)
                canvas.restore()
                recordHitRegionIfInteractive(x, y, node.width, node.height, scale, node.url, node.actionId, hitRegions)
            }

            is MeasuredButton -> {
                val rect = RectF(x, y, x + node.width, y + node.height)
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = node.bgColor
                }
                if (node.cornerRadius > 0f) {
                    canvas.drawRoundRect(rect, node.cornerRadius, node.cornerRadius, bgPaint)
                } else {
                    canvas.drawRect(rect, bgPaint)
                }
                if (node.borderWidth > 0f && node.borderColor != null) {
                    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = node.borderWidth
                        color = node.borderColor
                    }
                    val inset = node.borderWidth / 2f
                    val bRect = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
                    if (node.cornerRadius > 0f) {
                        canvas.drawRoundRect(bRect, node.cornerRadius, node.cornerRadius, strokePaint)
                    } else {
                        canvas.drawRect(bRect, strokePaint)
                    }
                }
                canvas.save()
                val textDrawX = x + (node.width - node.layout.width) / 2f
                val textDrawY = y + node.padV
                canvas.translate(textDrawX, textDrawY)
                node.layout.draw(canvas)
                canvas.restore()
                recordHitRegionIfInteractive(x, y, node.width, node.height, scale, node.url, node.actionId, hitRegions)
            }

            is MeasuredProgress -> {
                val radius = node.height / 2f
                val trackRect = RectF(x, y, x + node.width, y + node.height)
                val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = node.trackColor
                }
                canvas.drawRoundRect(trackRect, radius, radius, trackPaint)

                val fillW = (node.width * node.ratio).coerceIn(0f, node.width)
                if (fillW > 0.5f) {
                    val fillRect = RectF(x, y, x + fillW, y + node.height)
                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        color = node.fillColor
                    }
                    canvas.drawRoundRect(fillRect, radius, radius, fillPaint)
                }
            }

            is MeasuredDivider -> {
                val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = node.color
                }
                canvas.drawRect(x, y, x + node.width, y + node.height, divPaint)
            }

            is MeasuredSvg -> {
                val rect = RectF(x, y, x + node.width, y + node.height)
                if (node.bgColor != null) {
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        color = node.bgColor
                    }
                    if (node.cornerRadius > 0f) {
                        canvas.drawRoundRect(rect, node.cornerRadius, node.cornerRadius, bgPaint)
                    } else {
                        canvas.drawRect(rect, bgPaint)
                    }
                }
                val saved = canvas.save()
                if (node.cornerRadius > 0f) {
                    val clipPath = Path().apply {
                        addRoundRect(rect, node.cornerRadius, node.cornerRadius, Path.Direction.CW)
                    }
                    canvas.clipPath(clipPath)
                }
                SvgRasterizer.drawSvg(
                    canvas = canvas,
                    rawSvg = node.svg,
                    iconName = node.iconName,
                    target = rect,
                    tintColor = node.tintColor
                )
                canvas.restoreToCount(saved)
                recordHitRegionIfInteractive(x, y, node.width, node.height, scale, node.url, node.actionId, hitRegions)
            }

            is MeasuredStack -> {
                val rect = RectF(x, y, x + node.width, y + node.height)
                if (node.bgColor != null) {
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        color = node.bgColor
                    }
                    if (node.cornerRadius > 0f) {
                        canvas.drawRoundRect(rect, node.cornerRadius, node.cornerRadius, bgPaint)
                    } else {
                        canvas.drawRect(rect, bgPaint)
                    }
                }
                if (node.borderWidth > 0f && node.borderColor != null) {
                    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = node.borderWidth
                        color = node.borderColor
                    }
                    val inset = node.borderWidth / 2f
                    val borderRect = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
                    if (node.cornerRadius > 0f) {
                        canvas.drawRoundRect(borderRect, node.cornerRadius, node.cornerRadius, strokePaint)
                    } else {
                        canvas.drawRect(borderRect, strokePaint)
                    }
                }

                recordHitRegionIfInteractive(x, y, node.width, node.height, scale, node.url, node.actionId, hitRegions)

                val saved = canvas.save()
                if (node.cornerRadius > 0f) {
                    val clipPath = Path().apply {
                        addRoundRect(rect, node.cornerRadius, node.cornerRadius, Path.Direction.CW)
                    }
                    canvas.clipPath(clipPath)
                }

                val contentX = x + node.padLead
                val contentY = y + node.padTop
                val contentH = (node.height - node.padTop - node.padBot).coerceAtLeast(0f)

                if (node.axis == StackAxis.VERTICAL) {
                    drawVerticalItems(canvas, node.items, contentX, contentY, node.spacing, scale, hitRegions)
                } else {
                    var curX = contentX
                    node.items.forEachIndexed { idx, child ->
                        if (idx > 0 && child !is MeasuredSpacer && node.items[idx - 1] !is MeasuredSpacer) {
                            curX += node.spacing
                        }
                        val childY = when (node.alignContent) {
                            StackAlignMode.TOP -> contentY
                            StackAlignMode.CENTER -> contentY + ((contentH - child.height) / 2f).coerceAtLeast(0f)
                            StackAlignMode.BOTTOM -> contentY + (contentH - child.height).coerceAtLeast(0f)
                        }
                        drawNode(canvas, child, curX, childY, scale, hitRegions)
                        curX += child.width
                    }
                }

                canvas.restoreToCount(saved)
            }
        }
    }

    private fun getSfProTypeface(context: Context, weightValue: Int): Typeface {
        val clamped = weightValue.coerceIn(100, 900)
        cachedTypefaces[clamped]?.let { return it }

        val built = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val fontFile = ensureCachedFontFile(context)
                Typeface.Builder(fontFile)
                    .setFontVariationSettings("'wdth' 107, 'wght' $clamped")
                    .build()
            } else {
                ResourcesCompat.getFont(context, R.font.sf_pro) ?: Typeface.SANS_SERIF
            }
        } catch (_: Exception) {
            try {
                ResourcesCompat.getFont(context, R.font.sf_pro) ?: Typeface.SANS_SERIF
            } catch (_: Exception) {
                Typeface.SANS_SERIF
            }
        }

        cachedTypefaces[clamped] = built
        return built
    }

    private fun ensureCachedFontFile(context: Context): File {
        val target = File(context.cacheDir, "sf_pro_widget.ttf")
        if (!target.exists() || target.length() == 0L) {
            synchronized(fontFileLock) {
                if (!target.exists() || target.length() == 0L) {
                    val tmp = File(context.cacheDir, "sf_pro_widget.ttf.tmp")
                    context.resources.openRawResource(R.font.sf_pro).use { input ->
                        FileOutputStream(tmp).use { output ->
                            input.copyTo(output)
                        }
                    }
                    tmp.renameTo(target)
                }
            }
        }
        return target
    }

    private fun mapWeightToAxis(weight: String): Int = when (weight.lowercase()) {
        "light", "ultralight" -> 300
        "medium" -> 510
        "semibold" -> 600
        "bold" -> 700
        else -> 400
    }

    private fun formatDateNode(node: WidgetNode.DateNode): String {
        val date = Date(node.epochMillis)
        return when (node.style) {
            DateStyleMode.TIME -> DateFormat.getTimeInstance(DateFormat.SHORT).format(date)
            DateStyleMode.DATE -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(date)
            DateStyleMode.RELATIVE, DateStyleMode.OFFSET -> DateUtils.getRelativeTimeSpanString(
                node.epochMillis,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS
            ).toString()
            DateStyleMode.TIMER -> {
                val diffSec = kotlin.math.abs((node.epochMillis - System.currentTimeMillis()) / 1000)
                val mins = diffSec / 60
                val secs = diffSec % 60
                String.format("%02d:%02d", mins, secs)
            }
        }
    }

    private fun parseAndroidColor(hex: String?, fallback: Int): Int {
        if (hex.isNullOrBlank()) return fallback
        return try {
            Color.parseColor(hex.trim())
        } catch (_: Exception) {
            fallback
        }
    }

    private fun applyOpacity(color: Int, opacity: Float): Int {
        val baseAlpha = Color.alpha(color)
        val finalAlpha = (baseAlpha * opacity.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return Color.argb(finalAlpha, Color.red(color), Color.green(color), Color.blue(color))
    }
}
