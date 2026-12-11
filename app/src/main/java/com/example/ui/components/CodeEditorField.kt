package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.LocalScriptletColors
import com.example.ui.theme.SfProFontFamily
import com.example.ui.theme.SyntaxApi
import com.example.ui.theme.SyntaxComment
import com.example.ui.theme.SyntaxKeyword
import com.example.ui.theme.SyntaxNumber
import com.example.ui.theme.SyntaxString

data class QuickSnippet(
    val label: String,
    val code: String
)

val EditorQuickSnippets = listOf(
    QuickSnippet("ListWidget", "var w = new ListWidget();\n"),
    QuickSnippet("addIcon", "w.addIcon(\"sun\", 28);\n"),
    QuickSnippet("addSvg", "w.addSvg('<svg viewBox=\"0 0 24 24\"><circle cx=\"12\" cy=\"12\" r=\"9\" fill=\"#38BDF8\"/></svg>', 28, 28);\n"),
    QuickSnippet("addPage", "var page = w.addPage(\"стр 1\");\n"),
    QuickSnippet("addScroll", "var sc = w.addScroll();\n"),
    QuickSnippet("addText", "var t = w.addText(\"привет\");\n"),
    QuickSnippet("addStack", "var row = w.addStack();\nrow.layoutHorizontally();\n"),
    QuickSnippet("addProgress", "var p = w.addProgress(75, 100);\n"),
    QuickSnippet("addButton", "var btn = w.addButton(\"нажми\", function() {\n  \n});\n"),
    QuickSnippet("addChip", "w.addChip(\"лайв\", new Color(\"#E0F0FF\"), new Color(\"#007AFF\"));\n"),
    QuickSnippet("Color()", "new Color(\"#007AFF\")"),
    QuickSnippet("Font.", "Font.boldSystemFont(16)"),
    QuickSnippet("Request()", "var data = new Request(\"https://\").loadJSON();\n"),
    QuickSnippet("Sensors.", "var a = Sensors.accelerometer();\n"),
    QuickSnippet("Activity.", "var act = Activity.summary();\n"),
    QuickSnippet("Time.", "Time.until(\"18:00\").formatted"),
    QuickSnippet("Device.", "Device.batteryLevel()"),
    QuickSnippet("setWidget", "Script.setWidget(w);")
)

@Composable
fun CodeEditorField(
    code: String,
    onCodeChange: (String) -> Unit,
    onInsertSnippet: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalScriptletColors.current
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val lineCount = remember(code) { maxOf(1, code.count { it == '\n' } + 1) }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ext.codeBackground)
            .border(1.dp, ext.borderSubtle, RoundedCornerShape(16.dp))
    ) {
        // Quick-insert JS snippet strip
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(ext.codeGutter)
                .padding(vertical = 6.dp),
            contentPadding = PaddingValues(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(EditorQuickSnippets) { item ->
                FilterChip(
                    selected = false,
                    onClick = { onInsertSnippet(item.code) },
                    label = {
                        Text(
                            text = item.label,
                            fontFamily = SfProFontFamily,
                            fontSize = 11.sp
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        labelColor = SyntaxApi
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = false,
                        borderColor = ext.borderSubtle
                    ),
                    modifier = Modifier.heightIn(min = 32.dp)
                )
            }
        }

        // Gutter + Editor
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(vScroll)
        ) {
            Column(
                modifier = Modifier
                    .background(ext.codeGutter)
                    .padding(horizontal = 10.dp, vertical = 12.dp)
                    .width(28.dp)
            ) {
                for (i in 1..lineCount) {
                    Text(
                        text = i.toString(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        fontFamily = SfProFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 160.dp)
            ) {
                val minEditorWidth = (maxWidth - 24.dp).coerceAtLeast(160.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(hScroll)
                        .padding(12.dp)
                ) {
                    if (code.isEmpty()) {
                        Text(
                            text = "// вставь или напиши свой js-код…",
                            style = CodeTextStyle.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        )
                    }
                    BasicTextField(
                        value = code,
                        onValueChange = onCodeChange,
                        textStyle = CodeTextStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        visualTransformation = remember { JsSyntaxVisualTransformation() },
                        modifier = Modifier
                            .widthIn(min = minEditorWidth)
                            .defaultMinSize(minHeight = 140.dp)
                            .testTag("code_editor_input")
                    )
                }
            }
        }
    }
}

private class JsSyntaxVisualTransformation : VisualTransformation {
    private val keywords = setOf(
        "const", "let", "var", "function", "return", "if", "else", "for", "while",
        "try", "catch", "finally", "throw", "new", "async", "await", "true", "false",
        "null", "undefined", "typeof", "import", "export", "switch", "case", "break"
    )

    private val apiSymbols = setOf(
        "ListWidget", "WidgetButton", "WidgetSvg", "Svg", "Color", "Font", "Request",
        "Device", "Sensors", "Activity", "Time", "Storage", "Keychain", "Script", "console",
        "config", "args", "Date", "Math", "JSON", "Number", "String", "Array", "Object"
    )

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val builder = AnnotatedString.Builder(raw)
        var i = 0
        val n = raw.length

        while (i < n) {
            val c = raw[i]

            if (c == '/' && i + 1 < n && raw[i + 1] == '/') {
                val start = i
                while (i < n && raw[i] != '\n') i++
                builder.addStyle(SpanStyle(color = SyntaxComment), start, i)
                continue
            }

            if (c == '/' && i + 1 < n && raw[i + 1] == '*') {
                val start = i
                i += 2
                while (i < n) {
                    if (raw[i] == '*' && i + 1 < n && raw[i + 1] == '/') {
                        i += 2
                        break
                    }
                    i++
                }
                builder.addStyle(SpanStyle(color = SyntaxComment), start, i)
                continue
            }

            if (c == '\'' || c == '"' || c == '`') {
                val quote = c
                val start = i
                i++
                while (i < n) {
                    val sc = raw[i]
                    i++
                    if (sc == '\\' && i < n) {
                        i++
                    } else if (sc == quote) {
                        break
                    }
                }
                builder.addStyle(SpanStyle(color = SyntaxString), start, i)
                continue
            }

            if (c.isDigit()) {
                val start = i
                while (i < n && (raw[i].isDigit() || raw[i] == '.')) i++
                builder.addStyle(SpanStyle(color = SyntaxNumber), start, i)
                continue
            }

            if (c.isLetter() || c == '_' || c == '$') {
                val start = i
                while (i < n && (raw[i].isLetterOrDigit() || raw[i] == '_' || raw[i] == '$')) i++
                val word = raw.substring(start, i)
                when {
                    word in keywords -> builder.addStyle(
                        SpanStyle(color = SyntaxKeyword, fontWeight = FontWeight.Medium),
                        start,
                        i
                    )
                    word in apiSymbols -> builder.addStyle(
                        SpanStyle(color = SyntaxApi, fontWeight = FontWeight.Medium),
                        start,
                        i
                    )
                }
                continue
            }

            i++
        }

        return TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
    }
}
