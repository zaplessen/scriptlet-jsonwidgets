package com.example.engine

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class WidgetFamily(val label: String) {
    @SerialName("small") SMALL("мини 2×2"),
    @SerialName("medium") MEDIUM("средний 4×2"),
    @SerialName("large") LARGE("большой 4×4")
}

@Serializable
data class WidgetGridSize(
    val cols: Int = 4,
    val rows: Int = 2
) {
    val coerced: WidgetGridSize
        get() = WidgetGridSize(cols.coerceIn(1, 5), rows.coerceIn(1, 5))

    val storageKey: String
        get() = "${coerced.cols}x${coerced.rows}"

    val displayLabel: String
        get() = "${coerced.cols}×${coerced.rows}"

    val logicalWidthDp: Float
        get() = (coerced.cols * 85f).coerceAtLeast(96f)

    val logicalHeightDp: Float
        get() = (coerced.rows * 96f).coerceAtLeast(100f)

    fun toCompatFamily(): WidgetFamily = when {
        coerced.cols <= 2 && coerced.rows <= 2 -> WidgetFamily.SMALL
        coerced.rows <= 2 || (coerced.cols <= 3 && coerced.rows <= 3) -> WidgetFamily.MEDIUM
        else -> WidgetFamily.LARGE
    }

    companion object {
        val SMALL = WidgetGridSize(2, 2)
        val MEDIUM = WidgetGridSize(4, 2)
        val LARGE = WidgetGridSize(4, 4)

        fun fromFamily(family: WidgetFamily): WidgetGridSize = when (family) {
            WidgetFamily.SMALL -> SMALL
            WidgetFamily.MEDIUM -> MEDIUM
            WidgetFamily.LARGE -> LARGE
        }

        fun parse(raw: String?): WidgetGridSize {
            val clean = raw?.trim()?.lowercase().orEmpty()
            when (clean) {
                "small" -> return SMALL
                "medium" -> return MEDIUM
                "large" -> return LARGE
            }
            val match = Regex("""^(\d+)\s*[xх×*]\s*(\d+)$""").matchEntire(clean)
            if (match != null) {
                val c = match.groupValues[1].toIntOrNull()
                val r = match.groupValues[2].toIntOrNull()
                if (c != null && r != null) {
                    return WidgetGridSize(c.coerceIn(1, 5), r.coerceIn(1, 5))
                }
            }
            return MEDIUM
        }
    }
}

@Serializable
enum class TextAlignMode {
    @SerialName("left") LEFT,
    @SerialName("center") CENTER,
    @SerialName("right") RIGHT
}

@Serializable
enum class DateStyleMode {
    @SerialName("time") TIME,
    @SerialName("date") DATE,
    @SerialName("relative") RELATIVE,
    @SerialName("timer") TIMER,
    @SerialName("offset") OFFSET
}

@Serializable
enum class StackAxis {
    @SerialName("horizontal") HORIZONTAL,
    @SerialName("vertical") VERTICAL
}

@Serializable
enum class StackAlignMode {
    @SerialName("top") TOP,
    @SerialName("center") CENTER,
    @SerialName("bottom") BOTTOM
}

@Serializable
data class WidgetPadding(
    val top: Float = 14f,
    val leading: Float = 14f,
    val bottom: Float = 14f,
    val trailing: Float = 14f
)

@Serializable
data class WidgetGradient(
    val colors: List<String> = emptyList(),
    val locations: List<Float> = emptyList(),
    val angleDegrees: Float = 135f
)

@Serializable
enum class WidgetOverflowMode(val label: String) {
    @SerialName("auto") AUTO("авто"),
    @SerialName("pages") PAGES("страницы"),
    @SerialName("scroll") SCROLL("скролл")
}

@Serializable
data class WidgetPageSpec(
    val title: String = "",
    val backgroundColor: String? = null,
    val padding: WidgetPadding? = null,
    val spacing: Float? = null,
    val children: List<WidgetNode> = emptyList()
)

@Serializable
data class WidgetSpec(
    val backgroundColor: String? = "#0F172A",
    val backgroundGradient: WidgetGradient? = null,
    val padding: WidgetPadding = WidgetPadding(),
    val url: String? = null,
    val refreshAfterMinutes: Int? = null,
    val spacing: Float = 4f,
    val overflowMode: WidgetOverflowMode = WidgetOverflowMode.AUTO,
    val showPageBar: Boolean = true,
    val pages: List<WidgetPageSpec> = emptyList(),
    val children: List<WidgetNode> = emptyList()
)

@Serializable
sealed interface WidgetNode {
    @Serializable
    @SerialName("text")
    data class TextNode(
        val text: String = "",
        val fontSize: Float = 14f,
        val fontWeight: String = "regular",
        val isMonospace: Boolean = false,
        val textColor: String = "#F8FAFC",
        val textOpacity: Float = 1f,
        val lineLimit: Int = 0,
        val align: TextAlignMode = TextAlignMode.LEFT,
        val url: String? = null,
        val actionId: String? = null
    ) : WidgetNode

    @Serializable
    @SerialName("date")
    data class DateNode(
        val epochMillis: Long = System.currentTimeMillis(),
        val style: DateStyleMode = DateStyleMode.TIME,
        val fontSize: Float = 14f,
        val fontWeight: String = "medium",
        val isMonospace: Boolean = false,
        val textColor: String = "#F8FAFC",
        val textOpacity: Float = 1f,
        val align: TextAlignMode = TextAlignMode.LEFT
    ) : WidgetNode

    @Serializable
    @SerialName("spacer")
    data class SpacerNode(
        val length: Float? = null
    ) : WidgetNode

    @Serializable
    @SerialName("stack")
    data class StackNode(
        val axis: StackAxis = StackAxis.HORIZONTAL,
        val alignContent: StackAlignMode = StackAlignMode.CENTER,
        val spacing: Float = 6f,
        val backgroundColor: String? = null,
        val cornerRadius: Float = 0f,
        val borderWidth: Float = 0f,
        val borderColor: String? = null,
        val padding: WidgetPadding = WidgetPadding(0f, 0f, 0f, 0f),
        val url: String? = null,
        val actionId: String? = null,
        val weight: Float = 0f,
        val children: List<WidgetNode> = emptyList()
    ) : WidgetNode

    @Serializable
    @SerialName("progress")
    data class ProgressNode(
        val value: Float = 0f,
        val max: Float = 100f,
        val color: String = "#38BDF8",
        val trackColor: String = "#1E293B",
        val height: Float = 6f
    ) : WidgetNode

    @Serializable
    @SerialName("chip")
    data class ChipNode(
        val text: String = "",
        val backgroundColor: String = "#1E293B",
        val textColor: String = "#38BDF8",
        val fontSize: Float = 11f,
        val url: String? = null,
        val actionId: String? = null
    ) : WidgetNode

    @Serializable
    @SerialName("button")
    data class ButtonNode(
        val text: String = "",
        val backgroundColor: String = "#007AFF",
        val textColor: String = "#FFFFFF",
        val borderColor: String? = null,
        val borderWidth: Float = 0f,
        val cornerRadius: Float = 10f,
        val fontSize: Float = 13f,
        val fontWeight: String = "semibold",
        val paddingHorizontal: Float = 12f,
        val paddingVertical: Float = 7f,
        val fillWidth: Boolean = false,
        val url: String? = null,
        val actionId: String? = null
    ) : WidgetNode

    @Serializable
    @SerialName("divider")
    data class DividerNode(
        val color: String = "#334155",
        val thickness: Float = 1f
    ) : WidgetNode

    @Serializable
    @SerialName("svg")
    data class SvgNode(
        val svg: String = "",
        val iconName: String? = null,
        val width: Float = 28f,
        val height: Float = 28f,
        val tintColor: String? = null,
        val cornerRadius: Float = 0f,
        val backgroundColor: String? = null,
        val url: String? = null,
        val actionId: String? = null
    ) : WidgetNode

    @Serializable
    @SerialName("scroll")
    data class ScrollNode(
        val maxHeight: Float? = null,
        val weight: Float = 0f,
        val spacing: Float = 4f,
        val backgroundColor: String? = null,
        val cornerRadius: Float = 0f,
        val borderWidth: Float = 0f,
        val borderColor: String? = null,
        val padding: WidgetPadding = WidgetPadding(0f, 0f, 0f, 0f),
        val children: List<WidgetNode> = emptyList()
    ) : WidgetNode
}
