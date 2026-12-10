package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AttachmentParser
import com.example.data.local.ScriptletDatabase
import com.example.data.repository.ScriptRepository
import com.example.engine.ScriptWidgetEngine
import com.example.mcp.ScriptletMcpServer
import com.example.mcp.ScriptletSkillGuide
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeminiSupportTest {

    @Test
    fun `extractXlsxText reads sheet names, shared strings and numeric cells`() {
        val xlsxBytes = createZip(
            mapOf(
                "xl/workbook.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Расписание" sheetId="1" r:id="rId1"/></sheets></workbook>
                """.trimIndent(),
                "xl/sharedStrings.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <sst><si><t>Урок</t></si><si><t>Математика</t></si></sst>
                """.trimIndent(),
                "xl/worksheets/sheet1.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <worksheet><sheetData>
                        <row r="1">
                            <c r="A1" t="s"><v>0</v></c>
                            <c r="B1" t="s"><v>1</v></c>
                            <c r="C1"><v>319</v></c>
                        </row>
                    </sheetData></worksheet>
                """.trimIndent()
            )
        )

        val extracted = AttachmentParser.extractXlsxText(xlsxBytes)
        assertTrue(extracted.contains("=== Расписание ==="))
        assertTrue(extracted.contains("A1=Урок"))
        assertTrue(extracted.contains("B1=Математика"))
        assertTrue(extracted.contains("C1=319"))
    }

    @Test
    fun `extractDocxText reads paragraphs and table rows`() {
        val docxBytes = createZip(
            mapOf(
                "word/document.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                        <w:body>
                            <w:p><w:r><w:t>План на неделю</w:t></w:r></w:p>
                            <w:tbl>
                                <w:tr>
                                    <w:tc><w:p><w:r><w:t>Пн</w:t></w:r></w:p></w:tc>
                                    <w:tc><w:p><w:r><w:t>Физика</w:t></w:r></w:p></w:tc>
                                </w:tr>
                            </w:tbl>
                        </w:body>
                    </w:document>
                """.trimIndent()
            )
        )

        val extracted = AttachmentParser.extractDocxText(docxBytes)
        assertTrue(extracted.contains("План на неделю"))
        assertTrue(extracted.contains("Пн | Физика"))
    }

    @Test
    fun `skill guide documents Scriptlet supported and unsupported features`() {
        val instruction = ScriptletSkillGuide.SCRIPTLET_INSTRUCTION
        assertTrue(instruction.contains("ListWidget"))
        assertTrue(instruction.contains("Script.setWidget(w)"))
        assertTrue(instruction.contains("addStack()"))
        assertTrue(instruction.contains("LinearGradient"))
        assertTrue(instruction.contains("addImage()"))
        assertTrue(instruction.contains("DrawContext"))
        assertTrue(instruction.contains("var"))
    }

    @Test
    fun `mcp server handles initialize, tools list and test_script RPC`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = ScriptletDatabase.getInstance(context).scriptDao()
        val repo = ScriptRepository(dao, context)
        val engine = ScriptWidgetEngine(context)
        val server = ScriptletMcpServer(context, repo, engine)

        val initResp = server.handleJsonRpcObject(
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", 1)
                put("method", "initialize")
                putJsonObject("params") { put("protocolVersion", "2025-03-26") }
            }
        )
        assertNotNull(initResp)
        val initResult = initResp!!["result"]!!.jsonObject
        assertEquals("scriptlet", initResult["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertTrue(initResult["instructions"]!!.jsonPrimitive.content.contains("ListWidget"))

        val toolsResp = server.handleJsonRpcObject(
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", 2)
                put("method", "tools/list")
            }
        )
        val tools = toolsResp!!["result"]!!.jsonObject["tools"]!!.jsonArray
        assertTrue(tools.any { it.jsonObject["name"]!!.jsonPrimitive.content == "test_script" })
        assertTrue(tools.any { it.jsonObject["name"]!!.jsonPrimitive.content == "save_script" })

        val callResp = server.handleJsonRpcObject(
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", 3)
                put("method", "tools/call")
                putJsonObject("params") {
                    put("name", "test_script")
                    putJsonObject("arguments") {
                        put("widget_family", "3x4")
                        put("code", "var w = new ListWidget(); w.addIcon('sun', 28); w.addText(config.widgetSize); Script.setWidget(w);")
                    }
                }
            }
        )
        val callResult = callResp!!["result"]!!.jsonObject
        assertEquals(JsonPrimitive(false), callResult["isError"])
        val resultText = callResult["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(resultText.contains("\"gridSize\":\"3x4\""))
    }

    private fun createZip(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
