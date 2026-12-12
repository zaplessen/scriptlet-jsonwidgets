package com.example.ui.components

import android.content.Context
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DEFAULT_CORNER_SMOOTHING
import com.example.ui.theme.SmoothRoundedCornerShape
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

@Stable
class LiquidGlassBackdropState(
    val graphicsLayer: GraphicsLayer
) {
    var rootOffset by mutableStateOf(Offset.Zero)
        internal set

    var scrollSignal by mutableIntStateOf(0)
        internal set

    fun notifyScrolled() {
        scrollSignal++
    }
}

val LocalLiquidGlassBackdrop = staticCompositionLocalOf<LiquidGlassBackdropState?> { null }
val LocalLiquidGlassLightAngle = staticCompositionLocalOf { -0.78f }

@Composable
fun rememberLiquidGlassBackdropState(): LiquidGlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiquidGlassBackdropState(layer) }
}

@Composable
fun ProvideLiquidGlassEnvironment(
    backdropState: LiquidGlassBackdropState? = null,
    content: @Composable () -> Unit
) {
    val lightAngle = rememberLiquidGlassLightAngle()
    val resolvedBackdrop = backdropState ?: rememberLiquidGlassBackdropState()
    CompositionLocalProvider(
        LocalLiquidGlassBackdrop provides resolvedBackdrop,
        LocalLiquidGlassLightAngle provides lightAngle,
        content = content
    )
}

@Composable
fun rememberLiquidGlassLightAngle(): Float {
    val context = LocalContext.current
    var targetAngle by remember { mutableFloatStateOf(-0.78f) }

    DisposableEffect(context) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sm == null || sensor == null) {
            onDispose { }
        } else {
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent?) {
                    val v = event?.values ?: return
                    if (v.size < 2) return
                    val gx = v[0].coerceIn(-10f, 10f)
                    val gy = v[1].coerceIn(-10f, 10f)
                    val computed = (-0.78f + atan2(-gx, gy.coerceAtLeast(1.5f)) * 0.55f)
                        .coerceIn(-2.2f, 0.6f)
                    if (abs(computed - targetAngle) > 0.03f) {
                        targetAngle = computed
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            runCatching {
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            }
            onDispose {
                runCatching { sm.unregisterListener(listener) }
            }
        }
    }

    val animatedAngle by animateFloatAsState(
        targetValue = targetAngle,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "liquidGlassLightAngle"
    )
    return animatedAngle
}

fun Modifier.liquidGlassBackdropSource(state: LiquidGlassBackdropState): Modifier = this
    .onGloballyPositioned { coords ->
        state.rootOffset = coords.positionInRoot()
    }
    .drawWithContent {
        // Re-record whenever scroll/content updates, even across NavHost AnimatedContent layers
        val tick = state.scrollSignal
        @Suppress("UNUSED_EXPRESSION")
        tick
        state.graphicsLayer.record {
            this@drawWithContent.drawContent()
        }
        drawLayer(state.graphicsLayer)
    }

data class LiquidGlassStyle(
    val blurRadius: Dp = 17.dp,
    val cornerRadius: Dp = 28.dp,
    val bezelWidth: Dp = 17.dp,
    val refractionStrength: Dp = 12.dp,
    val chromaticDispersion: Dp = 3.2.dp,
    val tintColor: Color = Color(0xFFF5F7FB),
    val tintAlpha: Float = 0.72f,
    val fallbackBackgroundColor: Color = Color.White,
    val elevation: Dp = 14.dp
)

@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = SmoothRoundedCornerShape(28.dp, DEFAULT_CORNER_SMOOTHING),
    backdropState: LiquidGlassBackdropState? = LocalLiquidGlassBackdrop.current,
    style: LiquidGlassStyle = LiquidGlassStyle(),
    pressed: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val lightAngle = LocalLiquidGlassLightAngle.current

    var surfaceRootPos by remember { mutableStateOf(Offset.Zero) }
    var surfaceSize by remember { mutableStateOf(IntSize.Zero) }

    val pressBoost by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "liquidGlassPressBoost"
    )

    val blurPx = with(density) { style.blurRadius.toPx() }
    val radiusPx = with(density) { style.cornerRadius.toPx() }
    val bezelPx = with(density) { style.bezelWidth.toPx() }
    val refractionPx = with(density) { style.refractionStrength.toPx() }
    val dispersionPx = with(density) { style.chromaticDispersion.toPx() }

    val renderEffect = remember(
        surfaceSize,
        blurPx,
        radiusPx,
        bezelPx,
        refractionPx,
        dispersionPx,
        lightAngle,
        pressBoost,
        style.tintColor,
        style.tintAlpha
    ) {
        buildLiquidGlassRenderEffect(
            widthPx = surfaceSize.width.toFloat(),
            heightPx = surfaceSize.height.toFloat(),
            cornerRadiusPx = radiusPx,
            bezelPx = bezelPx,
            blurPx = blurPx,
            refractionPx = refractionPx,
            dispersionPx = dispersionPx,
            lightAngle = lightAngle,
            pressBoost = pressBoost,
            tintColor = style.tintColor,
            tintAlpha = style.tintAlpha
        )
    }

    val lightX = cos(lightAngle)
    val lightY = sin(lightAngle)

    // Dual-arc glass edge specular rim: bright Fresnel catchlights contrasting against subtle cool glass edge
    val outerRimGradient = remember(lightX, lightY, pressBoost) {
        val brightArc = Color.White.copy(alpha = (0.98f + 0.02f * pressBoost).coerceAtMost(1f))
        val glassEdgeMid = Color(0xFF94A3B8).copy(alpha = 0.42f)
        val bounceArc = Color.White.copy(alpha = 0.90f)
        Brush.linearGradient(
            colors = listOf(brightArc, glassEdgeMid, bounceArc),
            start = if (lightX < 0f) Offset(0f, 0f) else Offset(420f, 0f),
            end = if (lightY < 0f) Offset(420f, 220f) else Offset(0f, 220f)
        )
    }

    // Subtle upper lens reflection + bottom optical thickness bounce
    val lensGlossBrush = remember(pressBoost) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.42f + 0.12f * pressBoost),
                Color.Transparent,
                Color(0xFFCBD5E1).copy(alpha = 0.24f)
            )
        )
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = style.elevation,
                shape = shape,
                ambientColor = Color(0xFF0F172A).copy(alpha = 0.18f),
                spotColor = Color(0xFF0F172A).copy(alpha = 0.22f),
                clip = false
            )
            .clip(shape)
            .onGloballyPositioned { coords ->
                surfaceRootPos = coords.positionInRoot()
                surfaceSize = coords.size
            }
    ) {
        if (backdropState != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        clip = true
                        this.shape = shape
                        if (renderEffect != null) {
                            this.renderEffect = renderEffect
                        }
                    }
            ) {
                val scrollTick = backdropState.scrollSignal
                @Suppress("UNUSED_EXPRESSION")
                scrollTick

                drawRect(color = style.fallbackBackgroundColor)

                val layerSize = backdropState.graphicsLayer.size
                if (layerSize.width > 0 && layerSize.height > 0) {
                    val relX = surfaceRootPos.x - backdropState.rootOffset.x
                    val relY = surfaceRootPos.y - backdropState.rootOffset.y
                    translate(left = -relX, top = -relY) {
                        drawLayer(backdropState.graphicsLayer)
                    }
                }
            }
        } else {
            // Optical crystal glass gradient fallback for API < 31
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFF8FAFC).copy(alpha = 0.96f),
                                Color(0xFFE9EEF5).copy(alpha = 0.91f),
                                Color(0xFFF8FAFC).copy(alpha = 0.96f)
                            )
                        )
                    )
            )
        }

        // Specular gloss + dual-arc Fresnel glass outline
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(lensGlossBrush)
                .border(width = 1.15.dp, brush = outerRimGradient, shape = shape)
        )

        content()
    }
}

private fun buildLiquidGlassRenderEffect(
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    bezelPx: Float,
    blurPx: Float,
    refractionPx: Float,
    dispersionPx: Float,
    lightAngle: Float,
    pressBoost: Float,
    tintColor: Color,
    tintAlpha: Float
): androidx.compose.ui.graphics.RenderEffect? {
    if (widthPx < 4f || heightPx < 4f) return null
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null

    val safeBlur = blurPx.coerceAtLeast(1f)
    val blurEffect = AndroidRenderEffect.createBlurEffect(
        safeBlur,
        safeBlur,
        Shader.TileMode.CLAMP
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        return runCatching {
            val shader = createLiquidGlassRuntimeShader(
                widthPx = widthPx,
                heightPx = heightPx,
                cornerRadiusPx = cornerRadiusPx,
                bezelPx = bezelPx,
                refractionPx = refractionPx,
                dispersionPx = dispersionPx,
                lightAngle = lightAngle,
                pressBoost = pressBoost,
                tintColor = tintColor,
                tintAlpha = tintAlpha
            )
            val shaderEffect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "contents")
            AndroidRenderEffect.createChainEffect(shaderEffect, blurEffect).asComposeRenderEffect()
        }.getOrElse {
            blurEffect.asComposeRenderEffect()
        }
    }

    return blurEffect.asComposeRenderEffect()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createLiquidGlassRuntimeShader(
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    bezelPx: Float,
    refractionPx: Float,
    dispersionPx: Float,
    lightAngle: Float,
    pressBoost: Float,
    tintColor: Color,
    tintAlpha: Float
): RuntimeShader {
    val shader = RuntimeShader(LIQUID_GLASS_AGSL)
    shader.setFloatUniform("uSize", widthPx, heightPx)
    shader.setFloatUniform("uRadius", cornerRadiusPx)
    shader.setFloatUniform("uBezel", bezelPx)
    shader.setFloatUniform("uRefraction", refractionPx)
    shader.setFloatUniform("uDispersion", dispersionPx)
    shader.setFloatUniform("uLightAngle", lightAngle)
    shader.setFloatUniform("uPressBoost", pressBoost)
    shader.setFloatUniform(
        "uTint",
        tintColor.red,
        tintColor.green,
        tintColor.blue,
        tintAlpha.coerceIn(0f, 1f)
    )
    return shader
}

private const val LIQUID_GLASS_AGSL = """
    uniform shader contents;
    uniform float2 uSize;
    uniform float uRadius;
    uniform float uBezel;
    uniform float uRefraction;
    uniform float uDispersion;
    uniform float uLightAngle;
    uniform float uPressBoost;
    uniform float4 uTint;

    float sdRoundedBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + r;
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = max(uSize * 0.5, float2(1.0));
        float minHalf = min(halfSize.x, halfSize.y);
        float maxR = max(minHalf - 0.5, 1.0);
        float r = clamp(uRadius, 1.0, maxR);
        float2 p = fragCoord - halfSize;

        float sd = sdRoundedBox(p, halfSize, r);

        float eps = 1.5;
        float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r) - sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
        float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, r) - sdRoundedBox(p - float2(0.0, eps), halfSize, r);
        float2 grad = float2(dx, dy);
        float gLen = max(length(grad), 0.0001);
        float2 normal = grad / gLen;

        // Distance inward from squircle boundary
        float insideDist = max(-sd, 0.0);
        float bezelWidth = clamp(uBezel, 6.0, minHalf * 0.85);
        float t = clamp(insideDist / bezelWidth, 0.0, 1.0);

        // Smooth curved glass meniscus bounded so rays bend tightly around rim without crossing pill center
        float edgeFactor = 1.0 - t;
        float meniscus = edgeFactor * edgeFactor * (2.2 - 1.2 * edgeFactor);
        float gain = 1.0 + uPressBoost * 0.45;
        float maxSafeRefract = min(uRefraction, bezelWidth * 0.78);

        // Strong perimeter lens bending + gentle convex magnification across center dome
        float2 centerNorm = p / max(halfSize, float2(1.0));
        float2 refractOffset = -normal * (maxSafeRefract * meniscus * gain)
            - centerNorm * (maxSafeRefract * 0.22 * gain);

        // Chromatic RGB prism dispersion along the curved meniscus
        float disp = uDispersion * meniscus * gain;
        float2 minC = float2(0.5);
        float2 maxC = max(uSize - 0.5, minC);
        float2 coordR = clamp(fragCoord + refractOffset + normal * disp, minC, maxC);
        float2 coordG = clamp(fragCoord + refractOffset, minC, maxC);
        float2 coordB = clamp(fragCoord + refractOffset - normal * disp, minC, maxC);

        half4 sR = contents.eval(coordR);
        half4 sG = contents.eval(coordG);
        half4 sB = contents.eval(coordB);
        half3 refracted = half3(sR.r, sG.g, sB.b);

        // Boost underlying color saturation inside the glass dome
        half luma = dot(refracted, half3(0.299, 0.587, 0.114));
        refracted = clamp(mix(half3(luma), refracted, half(1.36)), half3(0.0), half3(1.0));

        // Frosted center tint + deeper cool glass edge absorption along curved rim
        half edgeCoolTint = half(meniscus * 0.16);
        half3 tinted = mix(refracted, half3(uTint.rgb), half(uTint.a));
        tinted = mix(tinted, half3(0.90, 0.93, 0.97), edgeCoolTint);

        // Real 3D glass rim: luma-adaptive internal refraction groove + directional Fresnel specular arcs
        float2 lightDir = float2(cos(uLightAngle), sin(uLightAngle));
        float specAlign = max(dot(normal, lightDir), 0.0);
        float backSpec = max(dot(normal, -lightDir), 0.0);
        float rimBand = pow(max(1.0 - t, 0.0001), 2.5);

        // Inner bevel thickness ring stays crisp even over pure white pages
        float lightSurfaceBoost = mix(0.055, 0.11, float(luma));
        float innerBevelShadow = smoothstep(0.03, 0.24, t) * (1.0 - smoothstep(0.24, 0.78, t)) * lightSurfaceBoost;

        float rimHighlight = rimBand * (
            0.14 +
            0.56 * pow(max(specAlign, 0.0001), 2.0) +
            0.32 * pow(max(backSpec, 0.0001), 2.6)
        );

        float diagCoord = dot(centerNorm, lightDir);
        float sheen = smoothstep(-0.3, 0.95, diagCoord) * (0.035 + 0.06 * uPressBoost);

        half3 finalRgb = tinted - half3(innerBevelShadow) + half3(rimHighlight + sheen);
        return half4(clamp(finalRgb, half3(0.0), half3(1.0)), half(1.0));
    }
"""
