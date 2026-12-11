package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CodeOff
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.ScriptError
import com.example.engine.WidgetGridSize
import com.example.engine.WidgetNode
import com.example.engine.WidgetOverflowMode
import com.example.engine.WidgetSpec
import com.example.ui.theme.DEFAULT_CORNER_SMOOTHING
import com.example.ui.theme.SfProFontFamily
import com.example.ui.theme.SmoothRoundedCornerShape
import com.example.widget.WidgetBitmapRenderer
import kotlinx.coroutines.launch
import kotlin.math.min

@Composable
fun WidgetPreviewStage(
    spec: WidgetSpec?,
    gridSize: WidgetGridSize,
    isRunning: Boolean,
    error: ScriptError?,
    lightWallpaper: Boolean,
    modifier: Modifier = Modifier,
    overflowOverride: WidgetOverflowMode? = null,
    onTriggerAction: (String) -> Unit = {},
    onRefreshRequested: () -> Unit = {}
) {
    val stageBg = if (lightWallpaper) Color(0xFFE9EEF5) else Color(0xFF111827)

    val stageShape = remember { SmoothRoundedCornerShape(22.dp, DEFAULT_CORNER_SMOOTHING) }
    val cardPreviewShape = remember { SmoothRoundedCornerShape(24.dp, DEFAULT_CORNER_SMOOTHING) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(stageShape)
            .background(stageBg)
            .border(1.dp, MaterialTheme.colorScheme.outline, stageShape)
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val step = 22.dp.toPx()
            val dotColor = if (lightWallpaper) Color(0x160F172A) else Color(0x16FFFFFF)
            var x = step
            while (x < size.width) {
                var y = step
                while (y < size.height) {
                    drawCircle(dotColor, radius = 1.2.dp.toPx(), center = Offset(x, y))
                    y += step
                }
                x += step
            }
        }

        val logicalW = gridSize.logicalWidthDp
        val logicalH = gridSize.logicalHeightDp
        val maxAvailW = maxWidth.value.coerceAtLeast(100f)
        val maxAvailH = if (constraints.hasBoundedHeight) {
            maxHeight.value.coerceAtLeast(100f)
        } else {
            280f
        }
        val fitScale = min(1f, min(maxAvailW / logicalW, maxAvailH / logicalH))
        val displayW = (logicalW * fitScale).dp
        val displayH = (logicalH * fitScale).dp

        Box(
            modifier = Modifier
                .width(displayW)
                .height(displayH)
                .animateContentSize()
                .shadow(12.dp, cardPreviewShape, clip = false)
                .clip(cardPreviewShape)
                .background(Color.White)
                .border(1.dp, Color(0x1A0F172A), cardPreviewShape),
            contentAlignment = Alignment.Center
        ) {
            when {
                isRunning -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "крутим js…",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF64748B)
                        )
                    }
                }

                error != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFFFFF1F2))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.CodeOff,
                                contentDescription = null,
                                tint = Color(0xFFE11D48),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = error.lineNumber?.let { "ошибка синтаксиса / запуска (строка $it)" }
                                    ?: "скрипт упал",
                                color = Color(0xFFE11D48),
                                fontFamily = SfProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = error.message,
                            color = Color(0xFF9F1239),
                            fontFamily = SfProFontFamily,
                            fontSize = 11.sp,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                spec != null -> {
                    RenderedWidgetContent(
                        spec = spec,
                        widthDp = logicalW,
                        heightDp = logicalH,
                        overflowOverride = overflowOverride,
                        onTriggerAction = onTriggerAction,
                        onRefreshRequested = onRefreshRequested,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                else -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Widgets,
                            contentDescription = null,
                            tint = Color(0xFF64748B),
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "нажми пуск для предпросмотра",
                            color = Color(0xFF64748B),
                            fontFamily = SfProFontFamily,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RenderedWidgetContent(
    spec: WidgetSpec,
    modifier: Modifier = Modifier,
    widthDp: Float = 340f,
    heightDp: Float = 192f,
    overflowOverride: WidgetOverflowMode? = null,
    interactive: Boolean = true,
    onTriggerAction: (String) -> Unit = {},
    onRefreshRequested: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val solidHex = spec.backgroundGradient?.colors?.firstOrNull() ?: spec.backgroundColor
    val baseBgColor = parseHexColor(solidHex, Color.White)

    val layoutInfo = remember(spec, widthDp, heightDp, overflowOverride) {
        WidgetBitmapRenderer.resolvePages(
            context = context,
            spec = spec,
            widthDp = widthDp,
            heightDp = heightDp,
            overflowOverride = overflowOverride
        )
    }

    val handleTap: (String?, String?, ((Int) -> Unit)?) -> Unit = { url, actionId, onSelectPage ->
        when {
            actionId == WidgetBitmapRenderer.ACTION_PAGE_PREV -> {
                onSelectPage?.invoke(-1)
            }
            actionId == WidgetBitmapRenderer.ACTION_PAGE_NEXT -> {
                onSelectPage?.invoke(-2)
            }
            actionId != null && actionId.startsWith(WidgetBitmapRenderer.ACTION_PAGE_GOTO_PREFIX) -> {
                val target = actionId.removePrefix(WidgetBitmapRenderer.ACTION_PAGE_GOTO_PREFIX).toIntOrNull()
                if (target != null) {
                    onSelectPage?.invoke(target)
                }
            }
            !actionId.isNullOrBlank() -> onTriggerAction(actionId)
            !url.isNullOrBlank() -> {
                if (url.trim().equals("scriptlet://refresh", ignoreCase = true)) {
                    onRefreshRequested()
                } else {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())))
                    }
                }
            }
        }
    }

    val rootTapModifier = if (interactive && !spec.url.isNullOrBlank()) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) { handleTap(spec.url, null, null) }
    } else {
        Modifier
    }

    if (interactive && layoutInfo.effectiveOverflow == WidgetOverflowMode.SCROLL) {
        PreviewScrollableWidget(
            spec = spec,
            solidHex = solidHex,
            baseBgColor = baseBgColor,
            logicalWidthDp = widthDp,
            onTap = { u, a -> handleTap(u, a, null) },
            modifier = modifier.then(rootTapModifier)
        )
        return
    }

    val pageCount = layoutInfo.pages.size.coerceAtLeast(1)
    if (interactive && pageCount > 1) {
        val pagerState = rememberPagerState(pageCount = { pageCount })
        LaunchedEffect(pageCount) {
            if (pagerState.currentPage >= pageCount) {
                pagerState.scrollToPage((pageCount - 1).coerceAtLeast(0))
            }
        }

        val selectPageDeltaOrTarget: (Int) -> Unit = { code ->
            val target = when (code) {
                -1 -> (pagerState.currentPage - 1).coerceAtLeast(0)
                -2 -> (pagerState.currentPage + 1).coerceAtMost(pageCount - 1)
                else -> code.coerceIn(0, pageCount - 1)
            }
            scope.launch { pagerState.animateScrollToPage(target) }
        }

        HorizontalPager(
            state = pagerState,
            modifier = modifier
                .background(baseBgColor)
                .then(rootTapModifier)
        ) { pageIndex ->
            BitmapPageSurface(
                spec = spec,
                logicalWidthDp = widthDp,
                logicalHeightDp = heightDp,
                pageIndex = pageIndex,
                overflowOverride = overflowOverride,
                interactive = true,
                onHitRegionClick = { url, actionId ->
                    handleTap(url, actionId, selectPageDeltaOrTarget)
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        BitmapPageSurface(
            spec = spec,
            logicalWidthDp = widthDp,
            logicalHeightDp = heightDp,
            pageIndex = 0,
            overflowOverride = overflowOverride,
            interactive = interactive,
            onHitRegionClick = { url, actionId ->
                handleTap(url, actionId, null)
            },
            modifier = modifier
                .background(baseBgColor)
                .then(rootTapModifier)
        )
    }
}

@Composable
private fun BitmapPageSurface(
    spec: WidgetSpec,
    logicalWidthDp: Float,
    logicalHeightDp: Float,
    pageIndex: Int,
    overflowOverride: WidgetOverflowMode?,
    interactive: Boolean = true,
    onHitRegionClick: (String?, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val rendered = remember(spec, logicalWidthDp, logicalHeightDp, pageIndex, overflowOverride) {
        WidgetBitmapRenderer.renderPageWithHitRegions(
            context = context,
            spec = spec,
            widthDp = logicalWidthDp,
            heightDp = logicalHeightDp,
            pageIndex = pageIndex,
            overflowOverride = overflowOverride
        )
    }
    val imageBitmap = remember(rendered.bitmap) { rendered.bitmap.asImageBitmap() }

    BoxWithConstraints(modifier = modifier) {
        val scaleX = maxWidth.value / logicalWidthDp.coerceAtLeast(1f)
        val scaleY = maxHeight.value / logicalHeightDp.coerceAtLeast(1f)

        Image(
            bitmap = imageBitmap,
            contentDescription = "предпросмотр виджета",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize()
        )

        if (interactive) {
            rendered.hitRegions.forEach { region ->
                val tagModifier = when (region.actionId) {
                    WidgetBitmapRenderer.ACTION_PAGE_PREV -> Modifier.testTag("widget_preview_prev_page")
                    WidgetBitmapRenderer.ACTION_PAGE_NEXT -> Modifier.testTag("widget_preview_next_page")
                    else -> if (region.actionId?.startsWith(WidgetBitmapRenderer.ACTION_PAGE_GOTO_PREFIX) == true) {
                        val idx = region.actionId.removePrefix(WidgetBitmapRenderer.ACTION_PAGE_GOTO_PREFIX)
                        Modifier.testTag("widget_preview_page_$idx")
                    } else {
                        Modifier
                    }
                }

                Box(
                    modifier = Modifier
                        .offset(
                            x = (region.leftDp * scaleX).dp,
                            y = (region.topDp * scaleY).dp
                        )
                        .size(
                            width = (region.widthDp * scaleX).coerceAtLeast(8f).dp,
                            height = (region.heightDp * scaleY).coerceAtLeast(8f).dp
                        )
                        .then(tagModifier)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            onHitRegionClick(region.url, region.actionId)
                        }
                )
            }
        }
    }
}

@Composable
private fun PreviewScrollableWidget(
    spec: WidgetSpec,
    solidHex: String?,
    baseBgColor: Color,
    logicalWidthDp: Float,
    onTap: (String?, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val innerW = (logicalWidthDp - spec.padding.leading - spec.padding.trailing).coerceAtLeast(60f)
    val slices = remember(spec, innerW, solidHex) {
        val scrollIdx = spec.children.indexOfFirst { it is WidgetNode.ScrollNode }
        if (scrollIdx >= 0) {
            val beforeNodes = spec.children.subList(0, scrollIdx)
            val scrollNode = spec.children[scrollIdx] as WidgetNode.ScrollNode
            val afterNodes = if (scrollIdx + 1 < spec.children.size) {
                spec.children.subList(scrollIdx + 1, spec.children.size)
            } else {
                emptyList()
            }
            val beforeSlices = WidgetBitmapRenderer.renderScrollSlices(context, beforeNodes, innerW, solidHex, spec.spacing)
            val scrollSlices = WidgetBitmapRenderer.renderScrollSlices(
                context,
                scrollNode.children,
                innerW,
                scrollNode.backgroundColor ?: solidHex,
                scrollNode.spacing
            )
            val afterSlices = WidgetBitmapRenderer.renderScrollSlices(context, afterNodes, innerW, solidHex, spec.spacing)
            Triple(beforeSlices, scrollSlices, afterSlices)
        } else {
            val bodySlices = WidgetBitmapRenderer.renderScrollSlices(context, spec.children, innerW, solidHex, spec.spacing)
            Triple(emptyList(), bodySlices, emptyList())
        }
    }

    val (beforeSlices, scrollSlices, afterSlices) = slices

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(baseBgColor)
            .padding(
                top = spec.padding.top.dp,
                start = spec.padding.leading.dp,
                bottom = spec.padding.bottom.dp,
                end = spec.padding.trailing.dp
            )
    ) {
        beforeSlices.forEach { slice ->
            ScrollSliceBox(slice = slice, onTap = onTap)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            scrollSlices.forEach { slice ->
                ScrollSliceBox(slice = slice, onTap = onTap)
            }
        }

        afterSlices.forEach { slice ->
            ScrollSliceBox(slice = slice, onTap = onTap)
        }
    }
}

@Composable
private fun ScrollSliceBox(
    slice: WidgetBitmapRenderer.RenderedSlice,
    onTap: (String?, String?) -> Unit
) {
    val imageBitmap = remember(slice.bitmap) { slice.bitmap.asImageBitmap() }
    val aspect = (slice.widthDp / slice.heightDp.coerceAtLeast(1f)).coerceAtLeast(0.1f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
    ) {
        val scaleX = maxWidth.value / slice.widthDp.coerceAtLeast(1f)
        val scaleY = maxHeight.value / slice.heightDp.coerceAtLeast(1f)

        Image(
            bitmap = imageBitmap,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize()
        )

        slice.hitRegions.forEach { region ->
            Box(
                modifier = Modifier
                    .offset(
                        x = (region.leftDp * scaleX).dp,
                        y = (region.topDp * scaleY).dp
                    )
                    .size(
                        width = (region.widthDp * scaleX).coerceAtLeast(8f).dp,
                        height = (region.heightDp * scaleY).coerceAtLeast(8f).dp
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        onTap(region.url, region.actionId)
                    }
            )
        }
    }
}

fun parseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        Color(android.graphics.Color.parseColor(hex.trim()))
    } catch (_: Exception) {
        fallback
    }
}
