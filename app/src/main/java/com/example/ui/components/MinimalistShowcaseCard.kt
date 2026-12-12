package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.WidgetGridSize
import com.example.engine.WidgetSpec
import com.example.ui.theme.DEFAULT_CORNER_SMOOTHING
import com.example.ui.theme.SfProFontFamily
import com.example.ui.theme.SmoothRoundedCornerShape
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun MinimalistAppHeader(
    title: String = "скриптлет",
    headerBackdrop: LiquidGlassBackdropState? = null,
    leadingAction: (@Composable () -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val actionCapsuleShape = remember { SmoothRoundedCornerShape(21.dp, DEFAULT_CORNER_SMOOTHING) }
    val titlePillShape = remember { SmoothRoundedCornerShape(22.dp, DEFAULT_CORNER_SMOOTHING) }
    val glassStyle = remember {
        LiquidGlassStyle(
            blurRadius = 16.dp,
            cornerRadius = 21.dp,
            bezelWidth = 12.dp,
            refractionStrength = 14.dp,
            chromaticDispersion = 2.4.dp,
            tintColor = Color(0xFFF7F8FB),
            tintAlpha = 0.48f,
            elevation = 6.dp
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        if (leadingAction != null) {
            LiquidGlassSurface(
                shape = actionCapsuleShape,
                backdropState = headerBackdrop,
                style = glassStyle,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(44.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    leadingAction()
                }
            }
        }

        LiquidGlassSurface(
            shape = titlePillShape,
            backdropState = headerBackdrop,
            style = glassStyle.copy(
                cornerRadius = 22.dp,
                tintAlpha = 0.52f,
                elevation = 5.dp
            ),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Text(
                text = title,
                fontFamily = SfProFontFamily,
                fontSize = 23.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = (-0.4).sp,
                color = Color(0xFF111111),
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp)
            )
        }

        if (trailingAction != null) {
            LiquidGlassSurface(
                shape = actionCapsuleShape,
                backdropState = headerBackdrop,
                style = glassStyle,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(44.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    trailingAction()
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MinimalistShowcaseCard(
    title: String,
    description: String,
    previewSpec: WidgetSpec?,
    gridSize: WidgetGridSize,
    fallbackPreviewLabel: String,
    isPreviewLoading: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    topTrailingSlot: (@Composable () -> Unit)? = null
) {
    val cardShape = remember { SmoothRoundedCornerShape(28.dp, DEFAULT_CORNER_SMOOTHING) }
    val previewBoxShape = remember { SmoothRoundedCornerShape(18.dp, DEFAULT_CORNER_SMOOTHING) }

    Surface(
        shape = cardShape,
        color = Color(0xFFFAFAFA),
        border = BorderStroke(1.dp, Color(0xFFE6E6E6)),
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 18.dp, top = 18.dp, bottom = 18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { "безымянный виджет" },
                        fontFamily = SfProFontFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Normal,
                        color = Color(0xFF111111),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = description,
                            fontFamily = SfProFontFamily,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            color = Color(0xFF8E8E93),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (topTrailingSlot != null) {
                    topTrailingSlot()
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterEnd
            ) {
                Surface(
                    shape = previewBoxShape,
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFDCDCDC)),
                    modifier = Modifier
                        .fillMaxWidth(0.58f)
                        .height(110.dp)
                ) {
                    if (previewSpec != null) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFFF6F6F7)),
                            contentAlignment = Alignment.Center
                        ) {
                            val logicalW = gridSize.logicalWidthDp
                            val logicalH = gridSize.logicalHeightDp
                            val availW = maxWidth.value.coerceAtLeast(1f)
                            val availH = maxHeight.value.coerceAtLeast(1f)
                            val scale = min(availW / logicalW, availH / logicalH)
                            val targetW = (logicalW * scale).dp
                            val targetH = (logicalH * scale).dp
                            val innerWidgetShape = remember {
                                SmoothRoundedCornerShape(15.dp, DEFAULT_CORNER_SMOOTHING)
                            }

                            Box(
                                modifier = Modifier
                                    .size(width = targetW, height = targetH)
                                    .clip(innerWidgetShape)
                            ) {
                                RenderedWidgetContent(
                                    spec = previewSpec,
                                    widthDp = logicalW,
                                    heightDp = logicalH,
                                    interactive = false,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    } else if (isPreviewLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF8E8E93)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = fallbackPreviewLabel,
                                fontFamily = SfProFontFamily,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = Color(0xFF4B5563),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MinimalistVerticalScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val metrics by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val visibleItems = layoutInfo.visibleItemsInfo
            if (totalItems <= 0 || visibleItems.isEmpty()) {
                null
            } else {
                val viewportH = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset)
                    .coerceAtLeast(1)
                val avgItemH = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
                val estimatedTotalH = (avgItemH * totalItems).coerceAtLeast(viewportH.toFloat())
                if (estimatedTotalH <= viewportH * 1.05f) {
                    null
                } else {
                    val scrollOffset = listState.firstVisibleItemIndex * avgItemH +
                        listState.firstVisibleItemScrollOffset
                    val fraction = (scrollOffset / (estimatedTotalH - viewportH)).coerceIn(0f, 1f)
                    val thumbRatio = (viewportH / estimatedTotalH).coerceIn(0.16f, 0.55f)
                    fraction to thumbRatio
                }
            }
        }
    }

    val current = metrics ?: return
    BoxWithConstraints(
        modifier = modifier
            .width(4.dp)
            .padding(vertical = 8.dp)
    ) {
        val trackHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val thumbHeightPx = (trackHeightPx * current.second).coerceAtLeast(42f)
        val maxOffsetPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(0f)
        val offsetY = (maxOffsetPx * current.first).roundToInt()

        Box(
            modifier = Modifier
                .offset { IntOffset(0, offsetY) }
                .fillMaxWidth()
                .height((thumbHeightPx / androidx.compose.ui.platform.LocalDensity.current.density).dp)
                .clip(CircleShape)
                .background(Color(0xFFD6D6DB))
        )
    }
}
