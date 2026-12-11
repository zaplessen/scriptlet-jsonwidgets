package com.example.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

const val DEFAULT_CORNER_SMOOTHING: Float = 0.77f

class SmoothRoundedCornerShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
    val cornerSmoothing: Float = DEFAULT_CORNER_SMOOTHING
) : CornerBasedShape(topStart, topEnd, bottomEnd, bottomStart) {

    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(Rect.Zero)
        }
        val tl = if (layoutDirection == LayoutDirection.Ltr) topStart else topEnd
        val tr = if (layoutDirection == LayoutDirection.Ltr) topEnd else topStart
        val br = if (layoutDirection == LayoutDirection.Ltr) bottomEnd else bottomStart
        val bl = if (layoutDirection == LayoutDirection.Ltr) bottomStart else bottomEnd

        val maxSide = min(size.width, size.height) / 2f
        val smoothing = cornerSmoothing.coerceIn(0f, 1f)

        val cTL = computeCornerGeometry(tl, smoothing, maxSide)
        val cTR = computeCornerGeometry(tr, smoothing, maxSide)
        val cBR = computeCornerGeometry(br, smoothing, maxSide)
        val cBL = computeCornerGeometry(bl, smoothing, maxSide)

        val w = size.width
        val h = size.height

        val path = Path().apply {
            moveTo(cTL.p, 0f)
            lineTo(w - cTR.p, 0f)

            // Top-Right
            if (cTR.r > 0.5f) {
                if (cTR.effS >= 0.01f) {
                    cubicTo(
                        w - cTR.c1, 0f,
                        w - cTR.c2, 0f,
                        w - cTR.ax, cTR.ay
                    )
                }
                arcTo(
                    rect = Rect(w - 2f * cTR.r, 0f, w, 2f * cTR.r),
                    startAngleDegrees = -90f + cTR.thetaDeg,
                    sweepAngleDegrees = cTR.alphaDeg,
                    forceMoveTo = false
                )
                if (cTR.effS >= 0.01f) {
                    cubicTo(
                        w, cTR.c2,
                        w, cTR.c1,
                        w, cTR.p
                    )
                }
            }

            // Bottom-Right
            lineTo(w, h - cBR.p)
            if (cBR.r > 0.5f) {
                if (cBR.effS >= 0.01f) {
                    cubicTo(
                        w, h - cBR.c1,
                        w, h - cBR.c2,
                        w - cBR.ay, h - cBR.ax
                    )
                }
                arcTo(
                    rect = Rect(w - 2f * cBR.r, h - 2f * cBR.r, w, h),
                    startAngleDegrees = cBR.thetaDeg,
                    sweepAngleDegrees = cBR.alphaDeg,
                    forceMoveTo = false
                )
                if (cBR.effS >= 0.01f) {
                    cubicTo(
                        w - cBR.c2, h,
                        w - cBR.c1, h,
                        w - cBR.p, h
                    )
                }
            }

            // Bottom-Left
            lineTo(cBL.p, h)
            if (cBL.r > 0.5f) {
                if (cBL.effS >= 0.01f) {
                    cubicTo(
                        cBL.c1, h,
                        cBL.c2, h,
                        cBL.ax, h - cBL.ay
                    )
                }
                arcTo(
                    rect = Rect(0f, h - 2f * cBL.r, 2f * cBL.r, h),
                    startAngleDegrees = 90f + cBL.thetaDeg,
                    sweepAngleDegrees = cBL.alphaDeg,
                    forceMoveTo = false
                )
                if (cBL.effS >= 0.01f) {
                    cubicTo(
                        0f, h - cBL.c2,
                        0f, h - cBL.c1,
                        0f, h - cBL.p
                    )
                }
            }

            // Top-Left
            lineTo(0f, cTL.p)
            if (cTL.r > 0.5f) {
                if (cTL.effS >= 0.01f) {
                    cubicTo(
                        0f, cTL.c1,
                        0f, cTL.c2,
                        cTL.ay, cTL.ax
                    )
                }
                arcTo(
                    rect = Rect(0f, 0f, 2f * cTL.r, 2f * cTL.r),
                    startAngleDegrees = 180f + cTL.thetaDeg,
                    sweepAngleDegrees = cTL.alphaDeg,
                    forceMoveTo = false
                )
                if (cTL.effS >= 0.01f) {
                    cubicTo(
                        cTL.c2, 0f,
                        cTL.c1, 0f,
                        cTL.p, 0f
                    )
                }
            }

            close()
        }

        return Outline.Generic(path)
    }

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize
    ): SmoothRoundedCornerShape = SmoothRoundedCornerShape(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
        cornerSmoothing = cornerSmoothing
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SmoothRoundedCornerShape) return false
        return topStart == other.topStart &&
            topEnd == other.topEnd &&
            bottomEnd == other.bottomEnd &&
            bottomStart == other.bottomStart &&
            cornerSmoothing == other.cornerSmoothing
    }

    override fun hashCode(): Int {
        var result = topStart.hashCode()
        result = 31 * result + topEnd.hashCode()
        result = 31 * result + bottomEnd.hashCode()
        result = 31 * result + bottomStart.hashCode()
        result = 31 * result + cornerSmoothing.hashCode()
        return result
    }
}

internal data class CornerGeometry(
    val r: Float,
    val p: Float,
    val effS: Float,
    val thetaDeg: Float,
    val alphaDeg: Float,
    val ax: Float,
    val ay: Float,
    val c1: Float,
    val c2: Float
)

internal fun computeCornerGeometry(
    rawRadius: Float,
    smoothing: Float,
    maxSide: Float
): CornerGeometry {
    if (rawRadius <= 0.5f || maxSide <= 0.5f) {
        return CornerGeometry(0f, 0f, 0f, 0f, 90f, 0f, 0f, 0f, 0f)
    }
    val r = rawRadius.coerceAtMost(maxSide)
    val p = (r * (1f + smoothing)).coerceAtMost(maxSide)
    val effS = ((p / r) - 1f).coerceIn(0f, 1f)
    if (effS < 0.01f) {
        return CornerGeometry(r, r, 0f, 0f, 90f, r, 0f, r, r)
    }

    val thetaDeg = 45f * effS
    val alphaDeg = 90f * (1f - effS)
    val thetaRad = (PI / 4.0) * effS
    val sinT = sin(thetaRad).toFloat().coerceAtLeast(1e-4f)
    val cosT = cos(thetaRad).toFloat()
    val tanHalf = tan(thetaRad / 2.0).toFloat()

    val ax = r * (1f - sinT)
    val ay = r * (1f - cosT)
    val xInt = r * (1f - tanHalf)
    val tangentLen = r * tanHalf
    val wG2 = (1.5f * tangentLen * tangentLen / (r * sinT)).coerceIn(0f, (p - xInt).coerceAtLeast(0f))
    val c1 = xInt + wG2
    val c2 = xInt

    return CornerGeometry(
        r = r,
        p = p,
        effS = effS,
        thetaDeg = thetaDeg,
        alphaDeg = alphaDeg,
        ax = ax,
        ay = ay,
        c1 = c1,
        c2 = c2
    )
}

fun SmoothRoundedCornerShape(
    cornerRadius: Dp,
    cornerSmoothing: Float = DEFAULT_CORNER_SMOOTHING
): SmoothRoundedCornerShape {
    val size = CornerSize(cornerRadius)
    return SmoothRoundedCornerShape(
        topStart = size,
        topEnd = size,
        bottomEnd = size,
        bottomStart = size,
        cornerSmoothing = cornerSmoothing
    )
}

fun SmoothRoundedCornerShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
    cornerSmoothing: Float = DEFAULT_CORNER_SMOOTHING
): SmoothRoundedCornerShape = SmoothRoundedCornerShape(
    topStart = CornerSize(topStart),
    topEnd = CornerSize(topEnd),
    bottomEnd = CornerSize(bottomEnd),
    bottomStart = CornerSize(bottomStart),
    cornerSmoothing = cornerSmoothing
)
