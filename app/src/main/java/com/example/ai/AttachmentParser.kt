package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

enum class AttachmentKind {
    IMAGE,
    XLSX,
    DOCX,
    TEXT,
    INLINE_MEDIA,
    UNSUPPORTED
}

data class AiAttachment(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: AttachmentKind,
    val bitmap: Bitmap? = null,
    val extractedText: String? = null,
    val inlineBytes: ByteArray? = null,
    val note: String? = null
)

object AttachmentParser {
    private const val MAX_INLINE_BYTES = 15 * 1024 * 1024L
    private const val MAX_EXTRACTED_CHARS = 80_000
    private const val MAX_IMAGE_DIM = 1600

    private val textExtensions = setOf(
        "txt", "csv", "tsv", "json", "js", "ts", "md", "markdown",
        "xml", "html", "htm", "ics", "yaml", "yml", "log", "ini", "conf", "sql"
    )

    suspend fun parseUri(context: Context, uri: Uri): AiAttachment = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val meta = queryMetadata(context, uri)
        val displayName = meta.first
        val reportedSize = meta.second
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val detectedMime = resolver.getType(uri) ?: guessMimeFromExtension(ext)

        if (detectedMime.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic")) {
            val bitmap = decodeScaledBitmap(context, uri)
            return@withContext if (bitmap != null) {
                AiAttachment(
                    displayName = displayName,
                    mimeType = detectedMime,
                    sizeBytes = reportedSize,
                    kind = AttachmentKind.IMAGE,
                    bitmap = bitmap
                )
            } else {
                AiAttachment(
                    displayName = displayName,
                    mimeType = detectedMime,
                    sizeBytes = reportedSize,
                    kind = AttachmentKind.UNSUPPORTED,
                    note = "не удалось прочитать картинку"
                )
            }
        }

        val rawBytes = resolver.openInputStream(uri)?.use { stream ->
            readBytesCapped(stream, MAX_INLINE_BYTES + 1)
        } ?: ByteArray(0)

        if (rawBytes.size > MAX_INLINE_BYTES) {
            return@withContext AiAttachment(
                displayName = displayName,
                mimeType = detectedMime,
                sizeBytes = rawBytes.size.toLong(),
                kind = AttachmentKind.UNSUPPORTED,
                note = "файл больше 15 МБ — слишком тяжёлый"
            )
        }

        val actualSize = if (reportedSize > 0) reportedSize else rawBytes.size.toLong()

        if (ext == "xlsx" || detectedMime == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") {
            val text = runCatching { extractXlsxText(rawBytes) }.getOrElse { "" }
            return@withContext if (text.isNotBlank()) {
                AiAttachment(
                    displayName = displayName,
                    mimeType = detectedMime,
                    sizeBytes = actualSize,
                    kind = AttachmentKind.XLSX,
                    extractedText = text.take(MAX_EXTRACTED_CHARS)
                )
            } else {
                AiAttachment(
                    displayName = displayName,
                    mimeType = detectedMime,
                    sizeBytes = actualSize,
                    kind = AttachmentKind.UNSUPPORTED,
                    note = "не удалось вытащить ячейки из xlsx"
                )
            }
        }

        if (ext == "docx" || detectedMime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document") {
            val text = runCatching { extractDocxText(rawBytes) }.getOrElse { "" }
            return@withContext if (text.isNotBlank()) {
                AiAttachment(
                    displayName = displayName,
                    mimeType = detectedMime,
                    sizeBytes = actualSize,
                    kind = AttachmentKind.DOCX,
                    extractedText = text.take(MAX_EXTRACTED_CHARS)
                )
            } else {
                AiAttachment(
                    displayName = displayName,
                    mimeType = detectedMime,
                    sizeBytes = actualSize,
                    kind = AttachmentKind.UNSUPPORTED,
                    note = "не удалось прочитать текст из docx"
                )
            }
        }

        if (ext in textExtensions || detectedMime.startsWith("text/") || detectedMime == "application/json") {
            val text = rawBytes.toString(Charsets.UTF_8).take(MAX_EXTRACTED_CHARS)
            return@withContext AiAttachment(
                displayName = displayName,
                mimeType = detectedMime,
                sizeBytes = actualSize,
                kind = AttachmentKind.TEXT,
                extractedText = text
            )
        }

        if (
            ext == "pdf" ||
            detectedMime == "application/pdf" ||
            detectedMime.startsWith("audio/") ||
            detectedMime.startsWith("video/")
        ) {
            return@withContext AiAttachment(
                displayName = displayName,
                mimeType = if (ext == "pdf") "application/pdf" else detectedMime,
                sizeBytes = actualSize,
                kind = AttachmentKind.INLINE_MEDIA,
                inlineBytes = rawBytes
            )
        }

        // Попытка прочитать ZIP-документ (например .ods / .odt / .pptx) или текст как fallback
        if (rawBytes.size >= 4 && rawBytes[0] == 'P'.code.toByte() && rawBytes[1] == 'K'.code.toByte()) {
            val zipText = runCatching { extractGenericZipXmlText(rawBytes) }.getOrElse { "" }
            if (zipText.isNotBlank()) {
                return@withContext AiAttachment(
                    displayName = displayName,
                    mimeType = detectedMime,
                    sizeBytes = actualSize,
                    kind = AttachmentKind.TEXT,
                    extractedText = zipText.take(MAX_EXTRACTED_CHARS)
                )
            }
        }

        // Если файл похож на читаемый UTF-8 текст (без большого числа управляющих байт)
        if (looksLikeUtf8Text(rawBytes)) {
            return@withContext AiAttachment(
                displayName = displayName,
                mimeType = "text/plain",
                sizeBytes = actualSize,
                kind = AttachmentKind.TEXT,
                extractedText = rawBytes.toString(Charsets.UTF_8).take(MAX_EXTRACTED_CHARS)
            )
        }

        AiAttachment(
            displayName = displayName,
            mimeType = detectedMime,
            sizeBytes = actualSize,
            kind = AttachmentKind.INLINE_MEDIA,
            inlineBytes = rawBytes,
            note = "отправлен как бинарный файл"
        )
    }

    private fun queryMetadata(context: Context, uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "файл"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    name = cursor.getString(nameIdx) ?: name
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    private fun guessMimeFromExtension(ext: String): String = when (ext) {
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "pdf" -> "application/pdf"
        "csv" -> "text/csv"
        "json" -> "application/json"
        "js" -> "text/javascript"
        "txt", "md", "log" -> "text/plain"
        else -> "application/octet-stream"
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        val w = boundsOpts.outWidth
        val h = boundsOpts.outHeight
        if (w <= 0 || h <= 0) return null

        var sampleSize = 1
        while ((w / sampleSize) > MAX_IMAGE_DIM || (h / sampleSize) > MAX_IMAGE_DIM) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
    }

    private fun readBytesCapped(stream: InputStream, maxBytes: Long): ByteArray {
        val buffer = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        var total = 0L
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                out.write(buffer, 0, read)
                break
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun looksLikeUtf8Text(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return true
        val sampleLen = minOf(bytes.size, 1024)
        var nonPrintable = 0
        for (i in 0 until sampleLen) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return false
            if (b < 0x09 || (b in 0x0E..0x1F)) nonPrintable++
        }
        return nonPrintable * 10 < sampleLen
    }

    private fun readZipEntries(zipBytes: ByteArray): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return entries
    }

    internal fun extractXlsxText(zipBytes: ByteArray): String {
        val entries = readZipEntries(zipBytes)
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val sheetNames = entries["xl/workbook.xml"]?.let { parseWorkbookSheetNames(it) } ?: emptyList()

        val sheetKeys = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sortedBy { path ->
                path.removePrefix("xl/worksheets/sheet").removeSuffix(".xml").toIntOrNull() ?: 999
            }

        val sb = StringBuilder()
        sheetKeys.forEachIndexed { index, key ->
            val sheetTitle = sheetNames.getOrNull(index) ?: "Лист ${index + 1}"
            sb.appendLine("=== $sheetTitle ===")
            val rows = parseWorksheetRows(entries[key] ?: ByteArray(0), sharedStrings)
            rows.forEach { row ->
                sb.appendLine(row)
            }
            sb.appendLine()
        }
        return sb.toString().trim()
    }

    private fun newLenientXmlParser(xmlBytes: ByteArray): XmlPullParser =
        Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        val parser = newLenientXmlParser(xmlBytes)
        var inSi = false
        var inT = false
        val current = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> {
                            inSi = true
                            current.clear()
                        }
                        "t" -> if (inSi) inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && inT) current.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> inT = false
                        "si" -> {
                            inSi = false
                            result.add(current.toString())
                        }
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseWorkbookSheetNames(xmlBytes: ByteArray): List<String> {
        val names = mutableListOf<String>()
        val parser = newLenientXmlParser(xmlBytes)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                val name = parser.getAttributeValue(null, "name")
                if (!name.isNullOrBlank()) names.add(name)
            }
            event = parser.next()
        }
        return names
    }

    private fun parseWorksheetRows(xmlBytes: ByteArray, sharedStrings: List<String>): List<String> {
        val rows = mutableListOf<String>()
        val parser = newLenientXmlParser(xmlBytes)

        val rowCells = mutableListOf<String>()
        var cellRef = ""
        var cellType = ""
        var inValue = false
        var inInlineText = false
        val valueBuilder = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> rowCells.clear()
                        "c" -> {
                            cellRef = parser.getAttributeValue(null, "r") ?: ""
                            cellType = parser.getAttributeValue(null, "t") ?: ""
                            valueBuilder.clear()
                        }
                        "v" -> inValue = true
                        "t" -> if (cellType == "inlineStr") inInlineText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inValue || inInlineText) {
                        valueBuilder.append(parser.text ?: "")
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v" -> inValue = false
                        "t" -> inInlineText = false
                        "c" -> {
                            val raw = valueBuilder.toString().trim()
                            val decoded = when (cellType) {
                                "s" -> {
                                    val idx = raw.toIntOrNull()
                                    if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else raw
                                }
                                "b" -> if (raw == "1") "TRUE" else "FALSE"
                                else -> raw
                            }
                            if (decoded.isNotBlank()) {
                                val prefix = if (cellRef.isNotBlank()) "$cellRef=" else ""
                                rowCells.add("$prefix$decoded")
                            }
                        }
                        "row" -> {
                            if (rowCells.isNotEmpty()) {
                                rows.add(rowCells.joinToString(" | "))
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    internal fun extractDocxText(zipBytes: ByteArray): String {
        val entries = readZipEntries(zipBytes)
        val docXml = entries["word/document.xml"] ?: return ""
        val parser = newLenientXmlParser(docXml)

        val sb = StringBuilder()
        var inText = false
        var inTableRow = false
        var inTableCell = false
        var firstCellInRow = true

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "w:t", "t" -> inText = true
                        "w:tab", "tab" -> sb.append("\t")
                        "w:br", "br" -> sb.append("\n")
                        "w:tr", "tr" -> {
                            inTableRow = true
                            firstCellInRow = true
                        }
                        "w:tc", "tc" -> {
                            inTableCell = true
                            if (!firstCellInRow) sb.append(" | ")
                            firstCellInRow = false
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) sb.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "w:t", "t" -> inText = false
                        "w:tc", "tc" -> inTableCell = false
                        "w:tr", "tr" -> {
                            inTableRow = false
                            sb.append("\n")
                        }
                        "w:p", "p" -> {
                            if (!inTableCell) sb.append("\n")
                        }
                    }
                }
            }
            event = parser.next()
        }
        return sb.toString().replace(Regex("\n{3,}"), "\n\n").trim()
    }

    private fun extractGenericZipXmlText(zipBytes: ByteArray): String {
        val entries = readZipEntries(zipBytes)
        val sb = StringBuilder()
        entries.filterKeys { it.endsWith(".xml") }.entries.take(10).forEach { (name, data) ->
            val parser = newLenientXmlParser(data)
            var event = parser.eventType
            val fileText = StringBuilder()
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.TEXT) {
                    val t = parser.text?.trim().orEmpty()
                    if (t.isNotBlank()) fileText.append(t).append(' ')
                }
                event = parser.next()
            }
            if (fileText.isNotBlank()) {
                sb.appendLine("=== $name ===").appendLine(fileText.toString().trim())
            }
        }
        return sb.toString().trim()
    }
}
