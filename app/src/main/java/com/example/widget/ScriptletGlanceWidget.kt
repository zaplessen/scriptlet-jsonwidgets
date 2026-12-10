package com.example.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.MainActivity
import com.example.data.local.ScriptletDatabase
import com.example.data.repository.ScriptRepository
import com.example.engine.DateStyleMode
import com.example.engine.ScriptWidgetEngine
import com.example.engine.StackAlignMode
import com.example.engine.StackAxis
import com.example.engine.SvgRasterizer
import com.example.engine.TextAlignMode
import com.example.engine.WidgetFamily
import com.example.engine.WidgetGridSize
import com.example.engine.WidgetLayoutPrefs
import com.example.engine.WidgetNode
import com.example.engine.WidgetOverflowMode
import com.example.engine.WidgetSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

class ScriptletGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val db = ScriptletDatabase.getInstance(context)
        val dao = db.scriptDao()
        val repo = ScriptRepository(dao, context.applicationContext)
        withContext(Dispatchers.IO) {
            repo.ensureSeeded()
        }

        val appWidgetId = try {
            GlanceAppWidgetManager(context).getAppWidgetId(id)
        } catch (_: Exception) {
            -1
        }

        val binding = if (appWidgetId != -1) dao.getPinnedWidget(appWidgetId) else null
        val script = binding?.let { dao.getScriptById(it.scriptId) } ?: dao.getLatestScript()

        val gridSize = WidgetGridSize.parse(binding?.widgetFamily)
        val family = gridSize.toCompatFamily()

        val pendingSpec = if (appWidgetId != -1) pendingTapSpecs.remove(appWidgetId) else null
        val isPageFlip = if (appWidgetId != -1) pendingPageFlips.remove(appWidgetId) == true else false
        val cachedSpec = if (pendingSpec == null && isPageFlip && appWidgetId != -1) {
            WidgetLayoutPrefs.getCachedSpecJson(context, appWidgetId)?.let { raw ->
                runCatching { specJson.decodeFromString(WidgetSpec.serializer(), raw) }.getOrNull()
            }
        } else {
            null
        }

        val spec: WidgetSpec?
        val errorMsg: String?

        if (pendingSpec != null) {
            spec = pendingSpec
            errorMsg = null
            if (appWidgetId != -1) {
                WidgetLayoutPrefs.setCachedSpecJson(
                    context,
                    appWidgetId,
                    specJson.encodeToString(WidgetSpec.serializer(), pendingSpec)
                )
            }
        } else if (cachedSpec != null) {
            spec = cachedSpec
            errorMsg = null
        } else if (script == null) {
            spec = null
            errorMsg = "открой скриптлет и создай виджет."
        } else {
            val engine = ScriptWidgetEngine(context.applicationContext)
            val result = engine.execute(
                code = script.code,
                scriptId = script.id,
                widgetFamily = family,
                gridSize = gridSize,
                runsInWidget = true,
                widgetParameter = binding?.parameter ?: ""
            )
            spec = result.widget
            errorMsg = result.error?.message
            if (appWidgetId != -1 && spec != null) {
                WidgetLayoutPrefs.setCachedSpecJson(
                    context,
                    appWidgetId,
                    specJson.encodeToString(WidgetSpec.serializer(), spec)
                )
            }
        }

        val overflowOverride = script?.id?.let {
            WidgetLayoutPrefs.getScriptOverflowMode(context, it)
        }?.takeIf { it != WidgetOverflowMode.AUTO }

        val storedPageIndex = if (appWidgetId != -1) {
            WidgetLayoutPrefs.getWidgetPage(context, appWidgetId)
        } else {
            0
        }

        provideContent {
            val widgetSize = LocalSize.current
            val widthDp = if (widgetSize.width.value.isFinite() && widgetSize.width.value >= 40f) {
                widgetSize.width.value
            } else {
                gridSize.logicalWidthDp
            }
            val heightDp = if (widgetSize.height.value.isFinite() && widgetSize.height.value >= 40f) {
                widgetSize.height.value
            } else {
                gridSize.logicalHeightDp
            }

            if (spec != null) {
                val layoutInfo = WidgetBitmapRenderer.resolvePages(
                    context = context,
                    spec = spec,
                    widthDp = widthDp,
                    heightDp = heightDp,
                    overflowOverride = overflowOverride
                )
                val maxIdx = (layoutInfo.pages.size - 1).coerceAtLeast(0)
                val clampedPage = storedPageIndex.coerceIn(0, maxIdx)
                if (appWidgetId != -1 && clampedPage != storedPageIndex) {
                    WidgetLayoutPrefs.setWidgetPage(context, appWidgetId, clampedPage)
                }

                RenderGlanceWidget(
                    context = context,
                    spec = spec,
                    layoutInfo = layoutInfo,
                    pageIndex = clampedPage,
                    overflowOverride = overflowOverride,
                    title = script?.name ?: "скриптлет",
                    widthDp = widthDp,
                    heightDp = heightDp
                )
            } else {
                RenderFallbackWidget(
                    context = context,
                    title = script?.name ?: "скриптлет",
                    message = errorMsg ?: "вызови Script.setWidget(widget) в конце скрипта.",
                    widthDp = widthDp,
                    heightDp = heightDp
                )
            }
        }
    }

    @Composable
    private fun RenderGlanceWidget(
        context: Context,
        spec: WidgetSpec,
        layoutInfo: WidgetBitmapRenderer.PaginatedWidgetLayout,
        pageIndex: Int,
        overflowOverride: WidgetOverflowMode?,
        title: String,
        widthDp: Float,
        heightDp: Float
    ) {
        val solidHex = spec.backgroundGradient?.colors?.firstOrNull() ?: spec.backgroundColor
        val bgColor = parseComposeColor(solidHex, Color.White)
        val cornerMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            GlanceModifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)
        } else {
            GlanceModifier.cornerRadius(20.dp)
        }

        val rootAction: Action = resolveTapAction(spec.url, null) ?: actionRunCallback<RefreshWidgetAction>()

        if (layoutInfo.effectiveOverflow == WidgetOverflowMode.SCROLL) {
            RenderScrollableGlanceWidget(
                context = context,
                spec = spec,
                solidHex = solidHex,
                bgColor = bgColor,
                cornerMod = cornerMod,
                rootAction = rootAction,
                widthDp = widthDp
            )
            return
        }

        val rendered = runCatching {
            WidgetBitmapRenderer.renderPageWithHitRegions(
                context = context,
                spec = spec,
                widthDp = widthDp,
                heightDp = heightDp,
                pageIndex = pageIndex,
                overflowOverride = overflowOverride
            )
        }.getOrNull()

        if (rendered != null) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .then(cornerMod)
                    .background(ColorProvider(bgColor))
                    .clickable(rootAction)
            ) {
                Image(
                    provider = ImageProvider(rendered.bitmap),
                    contentDescription = title,
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxSize()
                )
                val regionGroups = rendered.hitRegions.chunked(8)
                regionGroups.forEach { group ->
                    Box(modifier = GlanceModifier.fillMaxSize()) {
                        group.forEach { region ->
                            val regionAction = resolveTapAction(region.url, region.actionId)
                            if (regionAction != null) {
                                Box(
                                    modifier = GlanceModifier
                                        .fillMaxSize()
                                        .padding(
                                            start = region.leftDp.coerceIn(0f, widthDp - 1f).dp,
                                            top = region.topDp.coerceIn(0f, heightDp - 1f).dp
                                        ),
                                    contentAlignment = Alignment.TopStart
                                ) {
                                    Box(
                                        modifier = GlanceModifier
                                            .width(region.widthDp.coerceAtLeast(1f).dp)
                                            .height(region.heightDp.coerceAtLeast(1f).dp)
                                            .clickable(regionAction)
                                    ) {}
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val activeChildren = layoutInfo.pages.getOrNull(pageIndex)?.children ?: spec.children
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .then(cornerMod)
                    .background(ColorProvider(bgColor))
                    .clickable(rootAction)
                    .padding(
                        top = spec.padding.top.dp,
                        start = spec.padding.leading.dp,
                        bottom = spec.padding.bottom.dp,
                        end = spec.padding.trailing.dp
                    ),
                verticalAlignment = Alignment.Top,
                horizontalAlignment = Alignment.Start
            ) {
                activeChildren.forEachIndexed { index, node ->
                    if (index > 0 && spec.spacing > 0f && node !is WidgetNode.SpacerNode) {
                        Spacer(modifier = GlanceModifier.height(spec.spacing.dp))
                    }
                    RenderGlanceNode(node = node, inRow = false)
                }
            }
        }
    }

    @Composable
    private fun RenderScrollableGlanceWidget(
        context: Context,
        spec: WidgetSpec,
        solidHex: String?,
        bgColor: Color,
        cornerMod: GlanceModifier,
        rootAction: Action,
        widthDp: Float
    ) {
        val innerW = (widthDp - spec.padding.leading - spec.padding.trailing).coerceAtLeast(60f)
        val scrollIdx = spec.children.indexOfFirst { it is WidgetNode.ScrollNode }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .then(cornerMod)
                .background(ColorProvider(bgColor))
                .clickable(rootAction)
                .padding(
                    top = spec.padding.top.dp,
                    start = spec.padding.leading.dp,
                    bottom = spec.padding.bottom.dp,
                    end = spec.padding.trailing.dp
                ),
            verticalAlignment = Alignment.Top,
            horizontalAlignment = Alignment.Start
        ) {
            if (scrollIdx >= 0) {
                val beforeNodes = spec.children.subList(0, scrollIdx)
                val scrollNode = spec.children[scrollIdx] as WidgetNode.ScrollNode
                val afterNodes = if (scrollIdx + 1 < spec.children.size) {
                    spec.children.subList(scrollIdx + 1, spec.children.size)
                } else {
                    emptyList()
                }

                if (beforeNodes.isNotEmpty()) {
                    val headerSlices = WidgetBitmapRenderer.renderScrollSlices(
                        context = context,
                        children = beforeNodes,
                        availWidthDp = innerW,
                        bgColorHex = solidHex,
                        spacingDp = spec.spacing
                    )
                    headerSlices.forEach { slice ->
                        RenderSliceBitmap(slice = slice, fallbackAction = rootAction)
                    }
                }

                val scrollBgHex = scrollNode.backgroundColor ?: solidHex
                val scrollBg = parseComposeColor(scrollBgHex, bgColor)
                val scrollInnerW = (innerW - scrollNode.padding.leading - scrollNode.padding.trailing).coerceAtLeast(48f)
                val bodySlices = WidgetBitmapRenderer.renderScrollSlices(
                    context = context,
                    children = scrollNode.children,
                    availWidthDp = scrollInnerW,
                    bgColorHex = scrollBgHex,
                    spacingDp = scrollNode.spacing
                )
                var listMod = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
                    .background(ColorProvider(scrollBg))
                if (scrollNode.cornerRadius > 0f) {
                    listMod = listMod.cornerRadius(scrollNode.cornerRadius.dp)
                }
                listMod = listMod.padding(
                    top = scrollNode.padding.top.dp,
                    start = scrollNode.padding.leading.dp,
                    bottom = scrollNode.padding.bottom.dp,
                    end = scrollNode.padding.trailing.dp
                )

                LazyColumn(modifier = listMod) {
                    itemsIndexed(bodySlices) { _, slice ->
                        RenderSliceBitmap(slice = slice, fallbackAction = rootAction)
                    }
                }

                if (afterNodes.isNotEmpty()) {
                    val footerSlices = WidgetBitmapRenderer.renderScrollSlices(
                        context = context,
                        children = afterNodes,
                        availWidthDp = innerW,
                        bgColorHex = solidHex,
                        spacingDp = spec.spacing
                    )
                    footerSlices.forEach { slice ->
                        RenderSliceBitmap(slice = slice, fallbackAction = rootAction)
                    }
                }
            } else {
                val slices = WidgetBitmapRenderer.renderScrollSlices(
                    context = context,
                    children = spec.children,
                    availWidthDp = innerW,
                    bgColorHex = solidHex,
                    spacingDp = spec.spacing
                )
                LazyColumn(
                    modifier = GlanceModifier.fillMaxSize()
                ) {
                    itemsIndexed(slices) { _, slice ->
                        RenderSliceBitmap(slice = slice, fallbackAction = rootAction)
                    }
                }
            }
        }
    }

    @Composable
    private fun RenderSliceBitmap(
        slice: WidgetBitmapRenderer.RenderedSlice,
        fallbackAction: Action
    ) {
        val primaryHit = slice.hitRegions.firstOrNull { !it.actionId.isNullOrBlank() || !it.url.isNullOrBlank() }
        val action = primaryHit?.let { resolveTapAction(it.url, it.actionId) } ?: fallbackAction
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(action)
        ) {
            Image(
                provider = ImageProvider(slice.bitmap),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(slice.heightDp.coerceAtLeast(6f).dp)
            )
        }
    }

    @Composable
    private fun RenderGlanceNode(
        node: WidgetNode,
        inRow: Boolean,
        extraModifier: GlanceModifier = GlanceModifier
    ) {
        when (node) {
            is WidgetNode.TextNode -> {
                val color = parseComposeColor(node.textColor, Color(0xFF0F172A)).copy(
                    alpha = node.textOpacity.coerceIn(0f, 1f)
                )
                val align = when (node.align) {
                    TextAlignMode.LEFT -> TextAlign.Start
                    TextAlignMode.CENTER -> TextAlign.Center
                    TextAlignMode.RIGHT -> TextAlign.End
                }
                Text(
                    text = node.text,
                    maxLines = if (node.lineLimit > 0) node.lineLimit else Int.MAX_VALUE,
                    style = TextStyle(
                        color = ColorProvider(color),
                        fontSize = node.fontSize.sp,
                        fontWeight = mapFontWeight(node.fontWeight),
                        fontFamily = FontFamily.SansSerif,
                        textAlign = align
                    ),
                    modifier = if (!inRow) extraModifier.fillMaxWidth() else extraModifier
                )
            }

            is WidgetNode.DateNode -> {
                val color = parseComposeColor(node.textColor, Color(0xFF0F172A)).copy(
                    alpha = node.textOpacity.coerceIn(0f, 1f)
                )
                val formatted = formatDateNode(node)
                val align = when (node.align) {
                    TextAlignMode.LEFT -> TextAlign.Start
                    TextAlignMode.CENTER -> TextAlign.Center
                    TextAlignMode.RIGHT -> TextAlign.End
                }
                Text(
                    text = formatted,
                    style = TextStyle(
                        color = ColorProvider(color),
                        fontSize = node.fontSize.sp,
                        fontWeight = mapFontWeight(node.fontWeight),
                        fontFamily = FontFamily.SansSerif,
                        textAlign = align
                    ),
                    modifier = extraModifier
                )
            }

            is WidgetNode.SpacerNode -> {
                if (node.length != null) {
                    if (inRow) {
                        Spacer(modifier = GlanceModifier.width(node.length.dp))
                    } else {
                        Spacer(modifier = GlanceModifier.height(node.length.dp))
                    }
                } else {
                    if (inRow) {
                        Row(modifier = GlanceModifier.fillMaxWidth().padding(0.dp)) {}
                    } else {
                        Spacer(modifier = GlanceModifier.height(6.dp))
                    }
                }
            }

            is WidgetNode.ProgressNode -> {
                val ratio = if (node.max > 0f) (node.value / node.max).coerceIn(0f, 1f) else 0f
                val fill = parseComposeColor(node.color, Color(0xFF007AFF))
                val track = parseComposeColor(node.trackColor, Color(0xFFE2E8F0))
                LinearProgressIndicator(
                    progress = ratio,
                    color = ColorProvider(fill),
                    backgroundColor = ColorProvider(track),
                    modifier = extraModifier
                        .fillMaxWidth()
                        .height(node.height.coerceIn(4f, 16f).dp)
                        .cornerRadius(4.dp)
                )
            }

            is WidgetNode.ChipNode -> {
                val bg = parseComposeColor(node.backgroundColor, Color(0xFFE2E8F0))
                val fg = parseComposeColor(node.textColor, Color(0xFF007AFF))
                val tap = resolveTapAction(node.url, node.actionId)
                var mod = extraModifier
                    .background(ColorProvider(bg))
                    .cornerRadius(99.dp)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                if (tap != null) mod = mod.clickable(tap)
                Box(modifier = mod) {
                    Text(
                        text = node.text,
                        maxLines = 1,
                        style = TextStyle(
                            color = ColorProvider(fg),
                            fontSize = node.fontSize.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif
                        )
                    )
                }
            }

            is WidgetNode.ButtonNode -> {
                val bg = parseComposeColor(node.backgroundColor, Color(0xFF007AFF))
                val fg = parseComposeColor(node.textColor, Color.White)
                val tap = resolveTapAction(node.url, node.actionId)
                var mod = extraModifier
                    .background(ColorProvider(bg))
                    .cornerRadius(node.cornerRadius.coerceAtLeast(0f).dp)
                    .padding(
                        horizontal = node.paddingHorizontal.coerceAtLeast(6f).dp,
                        vertical = node.paddingVertical.coerceAtLeast(4f).dp
                    )
                if (node.fillWidth && !inRow) mod = mod.fillMaxWidth()
                if (tap != null) mod = mod.clickable(tap)
                Box(modifier = mod, contentAlignment = Alignment.Center) {
                    Text(
                        text = node.text,
                        maxLines = 1,
                        style = TextStyle(
                            color = ColorProvider(fg),
                            fontSize = node.fontSize.sp,
                            fontWeight = mapFontWeight(node.fontWeight),
                            fontFamily = FontFamily.SansSerif
                        )
                    )
                }
            }

            is WidgetNode.DividerNode -> {
                val col = parseComposeColor(node.color, Color(0xFFE2E8F0))
                Box(
                    modifier = extraModifier
                        .fillMaxWidth()
                        .height(node.thickness.coerceAtLeast(1f).dp)
                        .background(ColorProvider(col))
                ) {}
            }

            is WidgetNode.SvgNode -> {
                val wPx = (node.width * 2.5f).toInt().coerceIn(20, 720)
                val hPx = (node.height * 2.5f).toInt().coerceIn(20, 720)
                val tint = node.tintColor?.let {
                    runCatching { android.graphics.Color.parseColor(it.trim()) }.getOrNull()
                }
                val bmp = SvgRasterizer.renderToBitmap(
                    rawSvg = node.svg,
                    iconName = node.iconName,
                    widthPx = wPx,
                    heightPx = hPx,
                    tintColor = tint
                )
                val tap = resolveTapAction(node.url, node.actionId)
                var mod = extraModifier
                    .width(node.width.coerceIn(8f, 360f).dp)
                    .height(node.height.coerceIn(8f, 360f).dp)
                if (node.cornerRadius > 0f) {
                    mod = mod.cornerRadius(node.cornerRadius.dp)
                }
                if (node.backgroundColor != null) {
                    mod = mod.background(ColorProvider(parseComposeColor(node.backgroundColor, Color.Transparent)))
                }
                if (tap != null) {
                    mod = mod.clickable(tap)
                }
                Image(
                    provider = ImageProvider(bmp),
                    contentDescription = node.iconName ?: "svg",
                    contentScale = ContentScale.Fit,
                    modifier = mod
                )
            }

            is WidgetNode.StackNode -> {
                var mod: GlanceModifier = extraModifier
                if (node.backgroundColor != null) {
                    mod = mod.background(ColorProvider(parseComposeColor(node.backgroundColor, Color(0xFFF1F5F9))))
                }
                if (node.cornerRadius > 0f) {
                    mod = mod.cornerRadius(node.cornerRadius.dp)
                }
                mod = mod.padding(
                    top = node.padding.top.dp,
                    start = node.padding.leading.dp,
                    bottom = node.padding.bottom.dp,
                    end = node.padding.trailing.dp
                )

                if (node.axis == StackAxis.HORIZONTAL) {
                    val vAlign = when (node.alignContent) {
                        StackAlignMode.TOP -> Alignment.Top
                        StackAlignMode.CENTER -> Alignment.CenterVertically
                        StackAlignMode.BOTTOM -> Alignment.Bottom
                    }
                    Row(
                        modifier = if (!inRow || node.weight > 0f) mod.fillMaxWidth() else mod,
                        verticalAlignment = vAlign
                    ) {
                        node.children.forEachIndexed { idx, child ->
                            if (idx > 0 && node.spacing > 0f && child !is WidgetNode.SpacerNode) {
                                Spacer(modifier = GlanceModifier.width(node.spacing.dp))
                            }
                            if (child is WidgetNode.SpacerNode && child.length == null) {
                                Spacer(modifier = GlanceModifier.defaultWeight())
                            } else if (child is WidgetNode.StackNode && child.weight > 0f) {
                                RenderGlanceNode(
                                    node = child,
                                    inRow = true,
                                    extraModifier = GlanceModifier.defaultWeight()
                                )
                            } else {
                                RenderGlanceNode(node = child, inRow = true)
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = mod,
                        horizontalAlignment = Alignment.Start
                    ) {
                        node.children.forEachIndexed { idx, child ->
                            if (idx > 0 && node.spacing > 0f && child !is WidgetNode.SpacerNode) {
                                Spacer(modifier = GlanceModifier.height(node.spacing.dp))
                            }
                            if (child is WidgetNode.SpacerNode && child.length == null) {
                                Spacer(modifier = GlanceModifier.defaultWeight())
                            } else if (child is WidgetNode.ScrollNode && child.maxHeight == null) {
                                RenderGlanceNode(
                                    node = child,
                                    inRow = false,
                                    extraModifier = GlanceModifier.defaultWeight()
                                )
                            } else {
                                RenderGlanceNode(node = child, inRow = false)
                            }
                        }
                    }
                }
            }

            is WidgetNode.ScrollNode -> {
                var mod: GlanceModifier = extraModifier.fillMaxWidth()
                if (node.maxHeight != null) {
                    mod = mod.height(node.maxHeight.coerceAtLeast(24f).dp)
                }
                if (node.backgroundColor != null) {
                    mod = mod.background(ColorProvider(parseComposeColor(node.backgroundColor, Color(0xFFF1F5F9))))
                }
                if (node.cornerRadius > 0f) {
                    mod = mod.cornerRadius(node.cornerRadius.dp)
                }
                mod = mod.padding(
                    top = node.padding.top.dp,
                    start = node.padding.leading.dp,
                    bottom = node.padding.bottom.dp,
                    end = node.padding.trailing.dp
                )
                LazyColumn(modifier = mod) {
                    itemsIndexed(node.children) { idx, child ->
                        Column(modifier = GlanceModifier.fillMaxWidth()) {
                            if (idx > 0 && node.spacing > 0f) {
                                Spacer(modifier = GlanceModifier.height(node.spacing.dp))
                            }
                            RenderGlanceNode(node = child, inRow = false)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun RenderFallbackWidget(
        context: Context,
        title: String,
        message: String,
        widthDp: Float,
        heightDp: Float
    ) {
        val cornerMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            GlanceModifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)
        } else {
            GlanceModifier.cornerRadius(20.dp)
        }
        val fallbackBitmap = runCatching {
            WidgetBitmapRenderer.renderFallback(
                context = context,
                title = title,
                message = message,
                widthDp = widthDp,
                heightDp = heightDp
            )
        }.getOrNull()

        if (fallbackBitmap != null) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .then(cornerMod)
                    .background(ColorProvider(Color.White))
                    .clickable(actionStartActivity<MainActivity>())
            ) {
                Image(
                    provider = ImageProvider(fallbackBitmap),
                    contentDescription = title,
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxSize()
                )
            }
        } else {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .then(cornerMod)
                    .background(ColorProvider(Color.White))
                    .clickable(actionStartActivity<MainActivity>())
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = TextStyle(
                        color = ColorProvider(Color(0xFF007AFF)),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
                Text(
                    text = message,
                    maxLines = 4,
                    style = TextStyle(
                        color = ColorProvider(Color(0xFF475569)),
                        fontSize = 12.sp
                    )
                )
            }
        }
    }

    private fun defaultWidthDp(family: WidgetFamily): Float = when (family) {
        WidgetFamily.SMALL -> 168f
        WidgetFamily.MEDIUM, WidgetFamily.LARGE -> 336f
    }

    private fun defaultHeightDp(family: WidgetFamily): Float = when (family) {
        WidgetFamily.SMALL, WidgetFamily.MEDIUM -> 168f
        WidgetFamily.LARGE -> 270f
    }

    private fun mapFontWeight(weight: String): FontWeight = when (weight.lowercase()) {
        "bold" -> FontWeight.Bold
        "semibold", "medium" -> FontWeight.Medium
        else -> FontWeight.Normal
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

    private fun resolveTapAction(url: String?, actionId: String?): Action? {
        if (!actionId.isNullOrBlank()) {
            return actionRunCallback<RunWidgetTapAction>(
                actionParametersOf(WidgetTapKeys.ACTION_ID to actionId)
            )
        }
        if (!url.isNullOrBlank()) {
            return if (url.trim().equals("scriptlet://refresh", ignoreCase = true)) {
                actionRunCallback<RefreshWidgetAction>()
            } else {
                actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())))
            }
        }
        return null
    }

    companion object {
        val pendingTapSpecs = ConcurrentHashMap<Int, WidgetSpec>()
        val pendingPageFlips = ConcurrentHashMap<Int, Boolean>()

        private val specJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        fun parseComposeColor(hex: String?, fallback: Color): Color {
            if (hex.isNullOrBlank()) return fallback
            return try {
                Color(android.graphics.Color.parseColor(hex.trim()))
            } catch (_: Exception) {
                fallback
            }
        }
    }
}

object WidgetTapKeys {
    val ACTION_ID = ActionParameters.Key<String>("widget_tap_action_id")
}

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val appWidgetId = try {
            GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        } catch (_: Exception) {
            -1
        }
        if (appWidgetId != -1) {
            WidgetLayoutPrefs.clearCachedSpec(context, appWidgetId)
        }
        ScriptletGlanceWidget().update(context, glanceId)
    }
}

class RunWidgetTapAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val actionId = parameters[WidgetTapKeys.ACTION_ID].orEmpty()
        if (actionId.isBlank()) {
            ScriptletGlanceWidget().update(context, glanceId)
            return
        }

        val appWidgetId = try {
            GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        } catch (_: Exception) {
            -1
        }

        if (appWidgetId != -1) {
            when {
                actionId == WidgetBitmapRenderer.ACTION_PAGE_PREV -> {
                    val cur = WidgetLayoutPrefs.getWidgetPage(context, appWidgetId)
                    WidgetLayoutPrefs.setWidgetPage(context, appWidgetId, (cur - 1).coerceAtLeast(0))
                    ScriptletGlanceWidget.pendingPageFlips[appWidgetId] = true
                    ScriptletGlanceWidget().update(context, glanceId)
                    return
                }
                actionId == WidgetBitmapRenderer.ACTION_PAGE_NEXT -> {
                    val cur = WidgetLayoutPrefs.getWidgetPage(context, appWidgetId)
                    WidgetLayoutPrefs.setWidgetPage(context, appWidgetId, cur + 1)
                    ScriptletGlanceWidget.pendingPageFlips[appWidgetId] = true
                    ScriptletGlanceWidget().update(context, glanceId)
                    return
                }
                actionId.startsWith(WidgetBitmapRenderer.ACTION_PAGE_GOTO_PREFIX) -> {
                    val target = actionId.removePrefix(WidgetBitmapRenderer.ACTION_PAGE_GOTO_PREFIX).toIntOrNull()
                    if (target != null) {
                        WidgetLayoutPrefs.setWidgetPage(context, appWidgetId, target.coerceAtLeast(0))
                        ScriptletGlanceWidget.pendingPageFlips[appWidgetId] = true
                        ScriptletGlanceWidget().update(context, glanceId)
                        return
                    }
                }
            }
        }

        val dao = ScriptletDatabase.getInstance(context).scriptDao()
        val binding = if (appWidgetId != -1) dao.getPinnedWidget(appWidgetId) else null
        val script = binding?.let { dao.getScriptById(it.scriptId) } ?: dao.getLatestScript()

        if (script != null) {
            val gridSize = WidgetGridSize.parse(binding?.widgetFamily)
            val family = gridSize.toCompatFamily()
            val engine = ScriptWidgetEngine(context.applicationContext)
            val result = engine.execute(
                code = script.code,
                scriptId = script.id,
                widgetFamily = family,
                gridSize = gridSize,
                runsInWidget = true,
                widgetParameter = binding?.parameter ?: "",
                widgetAction = actionId
            )
            if (appWidgetId != -1 && result.widget != null) {
                ScriptletGlanceWidget.pendingTapSpecs[appWidgetId] = result.widget
            }
        }

        ScriptletGlanceWidget().update(context, glanceId)
    }
}
