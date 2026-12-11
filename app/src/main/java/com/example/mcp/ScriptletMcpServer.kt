package com.example.mcp

import android.content.Context
import android.util.Log
import com.example.data.model.WidgetScript
import com.example.data.repository.ScriptRepository
import com.example.engine.ScriptWidgetEngine
import com.example.engine.SensorSnapshotReader
import com.example.engine.WidgetGridSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

private const val TAG = "ScriptletMcpServer"
private const val MAX_REQUEST_BYTES = 2 * 1024 * 1024

class ScriptletMcpServer(
    private val appContext: Context,
    private val repository: ScriptRepository,
    private val engine: ScriptWidgetEngine
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var acceptJob: Job? = null
    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var activePort: Int = McpServerStatus.DEFAULT_PORT
    private val sseStreams = CopyOnWriteArrayList<OutputStream>()

    val isRunning: Boolean
        get() = serverSocket != null && serverSocket?.isClosed == false

    fun start(preferredPort: Int = McpServerStatus.DEFAULT_PORT): Int {
        if (isRunning) return activePort

        ScriptletMcpBridge.initConfig(appContext)

        var bound: ServerSocket? = null
        var chosenPort = preferredPort
        val loopback = InetAddress.getByName("127.0.0.1")

        for (candidate in preferredPort..(preferredPort + 10)) {
            val attempt = runCatching {
                ServerSocket(candidate, 16, loopback)
            }.getOrNull()
            if (attempt != null) {
                bound = attempt
                chosenPort = candidate
                break
            }
        }
        if (bound == null) {
            bound = ServerSocket(0, 16, loopback)
            chosenPort = bound.localPort
        }

        serverSocket = bound
        activePort = chosenPort
        ScriptletMcpBridge.updateServerRunning(running = true, port = chosenPort, error = null)
        Log.i(TAG, "Scriptlet MCP server listening on http://127.0.0.1:$chosenPort/mcp")

        acceptJob = scope.launch {
            while (isActive && serverSocket?.isClosed == false) {
                try {
                    val client = serverSocket?.accept() ?: break
                    launch {
                        handleClient(client)
                    }
                } catch (e: SocketException) {
                    if (isActive && serverSocket?.isClosed == false) {
                        Log.w(TAG, "Socket accept error", e)
                    }
                    break
                } catch (e: Throwable) {
                    Log.e(TAG, "Unexpected accept loop error", e)
                }
            }
        }
        return chosenPort
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        sseStreams.forEach { runCatching { it.close() } }
        sseStreams.clear()
        ScriptletMcpBridge.updateServerRunning(running = false, port = activePort)
        Log.i(TAG, "Scriptlet MCP server stopped")
    }

    private suspend fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 30_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            val request = readHttpRequest(input) ?: return
            val path = request.target.substringBefore('?')
            val headers = request.headers

            if (request.method.equals("OPTIONS", ignoreCase = true)) {
                writeHttpResponse(
                    output = output,
                    status = "204 No Content",
                    contentType = "text/plain; charset=utf-8",
                    body = ByteArray(0)
                )
                return
            }

            if (!isAuthorized(headers)) {
                ScriptletMcpBridge.recordRequest(
                    method = "auth_denied",
                    detail = "${request.method} $path",
                    isError = true
                )
                val errBody = """{"error":"unauthorized","hint":"передай Authorization: Bearer <token>"}"""
                writeHttpResponse(
                    output = output,
                    status = "401 Unauthorized",
                    contentType = "application/json; charset=utf-8",
                    body = errBody.toByteArray(Charsets.UTF_8)
                )
                return
            }

            when {
                request.method.equals("GET", ignoreCase = true) && path == "/skill/SKILL.md" -> {
                    ScriptletMcpBridge.recordRequest("GET /skill/SKILL.md", "выдана инструкция")
                    writeHttpResponse(
                        output = output,
                        status = "200 OK",
                        contentType = "text/markdown; charset=utf-8",
                        body = ScriptletSkillGuide.buildSkillMarkdown().toByteArray(Charsets.UTF_8)
                    )
                }

                request.method.equals("GET", ignoreCase = true) && (path == "/sse" ||
                    (path == "/mcp" && (headers["accept"] ?: "").contains("text/event-stream", ignoreCase = true))
                ) -> {
                    socket.soTimeout = 0
                    ScriptletMcpBridge.recordRequest("SSE connect", path)
                    serveSseStream(output, sendLegacyEndpoint = (path == "/sse"))
                    return
                }

                request.method.equals("GET", ignoreCase = true) && (path == "/mcp" || path == "/" || path == "/health") -> {
                    val info = buildJsonObject {
                        put("name", "scriptlet-mcp")
                        put("status", "ok")
                        put("protocol", "mcp")
                        put("endpoint", "http://127.0.0.1:$activePort/mcp")
                        put("skill", "http://127.0.0.1:$activePort/skill/SKILL.md")
                    }
                    writeHttpResponse(
                        output = output,
                        status = "200 OK",
                        contentType = "application/json; charset=utf-8",
                        body = info.toString().toByteArray(Charsets.UTF_8)
                    )
                }

                request.method.equals("DELETE", ignoreCase = true) && path == "/mcp" -> {
                    writeHttpResponse(
                        output = output,
                        status = "200 OK",
                        contentType = "application/json; charset=utf-8",
                        body = """{"closed":true}""".toByteArray(Charsets.UTF_8)
                    )
                }

                request.method.equals("POST", ignoreCase = true) &&
                    (path == "/mcp" || path == "/" || path == "/message") -> {
                    val rawBody = request.body.toString(Charsets.UTF_8).trim()
                    if (rawBody.isEmpty()) {
                        writeHttpResponse(
                            output = output,
                            status = "400 Bad Request",
                            contentType = "application/json; charset=utf-8",
                            body = jsonRpcError(null, -32700, "Empty JSON-RPC payload").toString()
                                .toByteArray(Charsets.UTF_8)
                        )
                        return
                    }

                    val parsedElement = runCatching { json.parseToJsonElement(rawBody) }.getOrNull()
                    if (parsedElement == null) {
                        writeHttpResponse(
                            output = output,
                            status = "400 Bad Request",
                            contentType = "application/json; charset=utf-8",
                            body = jsonRpcError(null, -32700, "Invalid JSON").toString()
                                .toByteArray(Charsets.UTF_8)
                        )
                        return
                    }

                    val responseJson: JsonElement? = when (parsedElement) {
                        is JsonArray -> {
                            val items = parsedElement.mapNotNull { elem ->
                                (elem as? JsonObject)?.let { handleJsonRpcObject(it) }
                            }
                            if (items.isEmpty()) null else JsonArray(items)
                        }
                        is JsonObject -> handleJsonRpcObject(parsedElement)
                        else -> jsonRpcError(null, -32600, "Invalid Request")
                    }

                    if (responseJson == null) {
                        writeHttpResponse(
                            output = output,
                            status = "202 Accepted",
                            contentType = "application/json; charset=utf-8",
                            body = ByteArray(0),
                            extraHeaders = mapOf("Mcp-Session-Id" to SESSION_ID)
                        )
                    } else {
                        val payloadStr = responseJson.toString()
                        if (path == "/message" && sseStreams.isNotEmpty()) {
                            broadcastSseMessage(payloadStr)
                        }
                        writeHttpResponse(
                            output = output,
                            status = "200 OK",
                            contentType = "application/json; charset=utf-8",
                            body = payloadStr.toByteArray(Charsets.UTF_8),
                            extraHeaders = mapOf("Mcp-Session-Id" to SESSION_ID)
                        )
                    }
                }

                else -> {
                    writeHttpResponse(
                        output = output,
                        status = "404 Not Found",
                        contentType = "application/json; charset=utf-8",
                        body = """{"error":"not_found"}""".toByteArray(Charsets.UTF_8)
                    )
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Client handler error: ${e.message}")
        } finally {
            runCatching { socket.close() }
        }
    }

    private suspend fun serveSseStream(output: OutputStream, sendLegacyEndpoint: Boolean) {
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: text/event-stream; charset=utf-8\r\n")
            append("Cache-Control: no-cache\r\n")
            append("Connection: keep-alive\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Mcp-Session-Id: $SESSION_ID\r\n")
            append("\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))
        if (sendLegacyEndpoint) {
            output.write("event: endpoint\ndata: /message?sessionId=$SESSION_ID\n\n".toByteArray(Charsets.UTF_8))
        } else {
            output.write(": connected\n\n".toByteArray(Charsets.UTF_8))
        }
        output.flush()

        sseStreams.add(output)
        try {
            while (isRunning) {
                delay(12_000L)
                synchronized(output) {
                    output.write(": ping\n\n".toByteArray(Charsets.UTF_8))
                    output.flush()
                }
            }
        } catch (_: Throwable) {
        } finally {
            sseStreams.remove(output)
        }
    }

    private fun broadcastSseMessage(jsonPayload: String) {
        val frame = "event: message\ndata: $jsonPayload\n\n".toByteArray(Charsets.UTF_8)
        sseStreams.forEach { stream ->
            runCatching {
                synchronized(stream) {
                    stream.write(frame)
                    stream.flush()
                }
            }.onFailure {
                sseStreams.remove(stream)
            }
        }
    }

    private fun isAuthorized(headers: Map<String, String>): Boolean {
        val status = ScriptletMcpBridge.status.value
        if (!status.requireAuth || status.bearerToken.isBlank()) return true
        val auth = headers["authorization"]?.trim().orEmpty()
        if (auth.equals("Bearer ${status.bearerToken}", ignoreCase = false)) return true
        val xKey = headers["x-api-key"]?.trim().orEmpty()
        return xKey == status.bearerToken
    }

    internal suspend fun handleJsonRpcObject(req: JsonObject): JsonObject? {
        val id = req["id"]
        val method = req["method"]?.jsonPrimitive?.contentOrNull
            ?: return jsonRpcError(id, -32600, "Missing method")
        val params = req["params"] as? JsonObject ?: buildJsonObject {}

        if (id == null || id is JsonNull) {
            ScriptletMcpBridge.recordRequest(method, "уведомление")
            return null
        }

        return when (method) {
            "initialize" -> {
                val clientProto = params["protocolVersion"]?.jsonPrimitive?.contentOrNull
                    ?: "2025-03-26"
                ScriptletMcpBridge.recordRequest("initialize", "подключился ($clientProto)")
                val result = buildJsonObject {
                    put("protocolVersion", clientProto)
                    putJsonObject("capabilities") {
                        putJsonObject("tools") { put("listChanged", true) }
                        putJsonObject("resources") {
                            put("subscribe", false)
                            put("listChanged", true)
                        }
                        putJsonObject("prompts") { put("listChanged", false) }
                    }
                    putJsonObject("serverInfo") {
                        put("name", "scriptlet")
                        put("version", "1.0.0")
                    }
                    put("instructions", ScriptletSkillGuide.SCRIPTLET_INSTRUCTION)
                }
                jsonRpcResult(id, result)
            }

            "ping" -> jsonRpcResult(id, buildJsonObject {})

            "tools/list" -> {
                ScriptletMcpBridge.recordRequest("tools/list", "список инструментов (7)")
                jsonRpcResult(id, buildToolsListResult())
            }

            "tools/call" -> {
                val toolName = params["name"]?.jsonPrimitive?.contentOrNull
                    ?: return jsonRpcError(id, -32602, "Missing tool name")
                val args = params["arguments"] as? JsonObject ?: buildJsonObject {}
                val toolResult = executeTool(toolName, args)
                jsonRpcResult(id, toolResult)
            }

            "resources/list" -> {
                ScriptletMcpBridge.recordRequest("resources/list", "2 ресурса")
                val result = buildJsonObject {
                    putJsonArray("resources") {
                        add(buildJsonObject {
                            put("uri", "scriptlet://docs/api")
                            put("name", "Scriptlet JS API & Rhino ES6 Guide")
                            put("description", "Полная инструкция по виджетам Scriptlet, страницам, скроллу, кнопкам и ограничениям")
                            put("mimeType", "text/markdown")
                        })
                        add(buildJsonObject {
                            put("uri", "scriptlet://editor/current")
                            put("name", "Current Scriptlet Editor")
                            put("description", "Текущий открытый в редакторе код, размер виджета и последняя ошибка")
                            put("mimeType", "application/json")
                        })
                    }
                }
                jsonRpcResult(id, result)
            }

            "resources/read" -> {
                val uri = params["uri"]?.jsonPrimitive?.contentOrNull.orEmpty()
                ScriptletMcpBridge.recordRequest("resources/read", uri)
                when (uri) {
                    "scriptlet://docs/api" -> jsonRpcResult(id, buildJsonObject {
                        putJsonArray("contents") {
                            add(buildJsonObject {
                                put("uri", uri)
                                put("mimeType", "text/markdown")
                                put("text", ScriptletSkillGuide.SCRIPTLET_INSTRUCTION)
                            })
                        }
                    })
                    "scriptlet://editor/current" -> {
                        val snap = ScriptletMcpBridge.editorSnapshot.value
                        val editorJson = buildJsonObject {
                            put("scriptId", snap.scriptId)
                            put("name", snap.name)
                            put("widgetFamily", snap.family.name.lowercase())
                            put("gridSize", snap.gridSize.storageKey)
                            put("code", snap.code)
                            snap.errorLine?.let { put("errorLine", it) }
                            snap.errorMessage?.let { put("errorMessage", it) }
                        }.toString()
                        jsonRpcResult(id, buildJsonObject {
                            putJsonArray("contents") {
                                add(buildJsonObject {
                                    put("uri", uri)
                                    put("mimeType", "application/json")
                                    put("text", editorJson)
                                })
                            }
                        })
                    }
                    else -> jsonRpcError(id, -32602, "Unknown resource URI: $uri")
                }
            }

            "prompts/list" -> {
                val result = buildJsonObject {
                    putJsonArray("prompts") {
                        add(buildJsonObject {
                            put("name", "create_scriptlet_widget")
                            put("description", "Создать или починить виджет для Scriptlet по описанию пользователя")
                            putJsonArray("arguments") {
                                add(buildJsonObject {
                                    put("name", "goal")
                                    put("description", "Что должен показывать виджет")
                                    put("required", true)
                                })
                            }
                        })
                    }
                }
                jsonRpcResult(id, result)
            }

            "prompts/get" -> {
                val goal = params["arguments"]?.let { it as? JsonObject }
                    ?.get("goal")?.jsonPrimitive?.contentOrNull ?: "сделай красивый виджет"
                val text = "${ScriptletSkillGuide.SCRIPTLET_INSTRUCTION}\n\nЗадача пользователя: $goal"
                jsonRpcResult(id, buildJsonObject {
                    put("description", "Промпт для создания виджета Scriptlet")
                    putJsonArray("messages") {
                        add(buildJsonObject {
                            put("role", "user")
                            putJsonObject("content") {
                                put("type", "text")
                                put("text", text)
                            }
                        })
                    }
                })
            }

            else -> jsonRpcError(id, -32601, "Method not found: $method")
        }
    }

    private fun buildToolsListResult(): JsonObject = buildJsonObject {
        putJsonArray("tools") {
            add(buildJsonObject {
                put("name", "get_scriptlet_guide")
                put("description", "Возвращает полную инструкцию по API Scriptlet (Rhino ES6, ListWidget, addSvg, addIcon, addPage, addScroll, кнопки, датчики, время, размеры 1x1..5x5).")
                putJsonObject("inputSchema") {
                    put("type", "object")
                    putJsonObject("properties") {}
                }
            })
            add(buildJsonObject {
                put("name", "list_scripts")
                put("description", "Возвращает список всех сохранённых скриптов-виджетов в приложении Scriptlet.")
                putJsonObject("inputSchema") {
                    put("type", "object")
                    putJsonObject("properties") {}
                }
            })
            add(buildJsonObject {
                put("name", "get_script")
                put("description", "Читает код и статус скрипта по script_id, либо текущий открытый скрипт в редакторе, если script_id не передан.")
                putJsonObject("inputSchema") {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("script_id") {
                            put("type", "integer")
                            put("description", "Необязательный ID скрипта")
                        }
                    }
                }
            })
            add(buildJsonObject {
                put("name", "test_script")
                put("description", "Запускает переданный JavaScript-код в движке Rhino Scriptlet (без сохранения) и возвращает ошибки, логи и структуру виджета/страниц.")
                putJsonObject("inputSchema") {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("code") {
                            put("type", "string")
                            put("description", "JavaScript код виджета, заканчивающийся Script.setWidget(w);")
                        }
                        putJsonObject("widget_family") {
                            put("type", "string")
                            put("description", "Размер сетки: \"1x1\"..\"5x5\" (например \"3x4\", \"4x3\") или small | medium | large")
                        }
                        putJsonObject("widget_parameter") {
                            put("type", "string")
                            put("description", "Необязательный args.widgetParameter")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("code")) }
                }
            })
            add(buildJsonObject {
                put("name", "update_current_editor")
                put("description", "Вставляет новый или исправленный JS-код прямо в открытый редактор Scriptlet и сразу запускает предпросмотр.")
                putJsonObject("inputSchema") {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("code") {
                            put("type", "string")
                            put("description", "Полный рабочий JavaScript код")
                        }
                        putJsonObject("name") {
                            put("type", "string")
                            put("description", "Необязательное короткое название виджета")
                        }
                        putJsonObject("default_size") {
                            put("type", "string")
                            put("description", "Размер сетки от 1x1 до 5x5 (напр. 3x4, 4x2, 5x5) или small | medium | large")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("code")) }
                }
            })
            add(buildJsonObject {
                put("name", "save_script")
                put("description", "Сохраняет новый или обновляет существующий скрипт в базе Scriptlet, проверяет его и обновляет виджеты на рабочем столе.")
                putJsonObject("inputSchema") {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("script_id") {
                            put("type", "integer")
                            put("description", "ID существующего скрипта для обновления (если не указан — создастся новый)")
                        }
                        putJsonObject("name") {
                            put("type", "string")
                            put("description", "Название виджета")
                        }
                        putJsonObject("code") {
                            put("type", "string")
                            put("description", "Полный рабочий JavaScript код")
                        }
                        putJsonObject("default_size") {
                            put("type", "string")
                            put("description", "Размер сетки от 1x1 до 5x5 (напр. 3x4, 4x2) или small | medium | large")
                        }
                        putJsonObject("description") {
                            put("type", "string")
                            put("description", "Короткое описание скрипта")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("code")) }
                }
            })
            add(buildJsonObject {
                put("name", "get_device_snapshot")
                put("description", "Показывает доступные на этом Android-устройстве датчики (Sensors) и текущее локальное время.")
                putJsonObject("inputSchema") {
                    put("type", "object")
                    putJsonObject("properties") {}
                }
            })
        }
    }

    private suspend fun executeTool(name: String, args: JsonObject): JsonObject {
        return when (name) {
            "get_scriptlet_guide" -> {
                ScriptletMcpBridge.recordRequest("tool:get_scriptlet_guide", "инструкция выдана")
                toolSuccess(ScriptletSkillGuide.SCRIPTLET_INSTRUCTION)
            }

            "list_scripts" -> {
                val scripts = repository.getAllScriptsSnapshot()
                ScriptletMcpBridge.recordRequest("tool:list_scripts", "${scripts.size} скриптов")
                val arr = buildJsonArray {
                    scripts.forEach { s ->
                        add(buildJsonObject {
                            put("id", s.id)
                            put("name", s.name)
                            put("defaultSize", s.defaultSize)
                            put("category", s.category)
                            put("lastRunStatus", s.lastRunStatus)
                            s.lastRunError?.let { put("lastRunError", it) }
                        })
                    }
                }
                toolSuccess(arr.toString())
            }

            "get_script" -> {
                val reqId = args["script_id"]?.jsonPrimitive?.longOrNull
                if (reqId != null && reqId > 0L) {
                    val found = repository.getScriptById(reqId)
                    if (found == null) {
                        ScriptletMcpBridge.recordRequest("tool:get_script", "не найден #$reqId", isError = true)
                        return toolError("Скрипт с id=$reqId не найден.")
                    }
                    ScriptletMcpBridge.recordRequest("tool:get_script", found.name)
                    toolSuccess(buildJsonObject {
                        put("id", found.id)
                        put("name", found.name)
                        put("defaultSize", found.defaultSize)
                        put("lastRunStatus", found.lastRunStatus)
                        found.lastRunError?.let { put("lastRunError", it) }
                        put("code", found.code)
                    }.toString())
                } else {
                    val snap = ScriptletMcpBridge.editorSnapshot.value
                    ScriptletMcpBridge.recordRequest("tool:get_script", "текущий редактор: ${snap.name}")
                    toolSuccess(buildJsonObject {
                        put("source", "active_editor")
                        put("scriptId", snap.scriptId)
                        put("name", snap.name)
                        put("widgetFamily", snap.family.name.lowercase())
                        put("gridSize", snap.gridSize.storageKey)
                        snap.errorLine?.let { put("errorLine", it) }
                        snap.errorMessage?.let { put("errorMessage", it) }
                        put("code", snap.code)
                    }.toString())
                }
            }

            "test_script" -> {
                val code = args["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (code.isBlank()) {
                    return toolError("Поле code пустое.")
                }
                val rawSize = args["widget_family"]?.jsonPrimitive?.contentOrNull
                val gridSize = WidgetGridSize.parse(rawSize)
                val param = args["widget_parameter"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val res = engine.execute(
                    code = code,
                    scriptId = ScriptletMcpBridge.editorSnapshot.value.scriptId,
                    widgetFamily = gridSize.toCompatFamily(),
                    gridSize = gridSize,
                    runsInWidget = false,
                    widgetParameter = param
                )
                val logsArr = buildJsonArray {
                    res.logs.forEach { add(JsonPrimitive("${it.level.name}: ${it.message}")) }
                }
                if (res.error != null) {
                    ScriptletMcpBridge.recordRequest(
                        "tool:test_script",
                        "ошибка стр.${res.error.lineNumber ?: "?"}",
                        isError = true
                    )
                    toolError(buildJsonObject {
                        put("ok", false)
                        res.error.lineNumber?.let { put("lineNumber", it) }
                        put("error", res.error.message)
                        res.error.lineSource?.let { put("lineSource", it) }
                        put("logs", logsArr)
                    }.toString())
                } else {
                    val spec = res.widget
                    ScriptletMcpBridge.recordRequest("tool:test_script", "успех (${res.durationMs}мс)")
                    toolSuccess(buildJsonObject {
                        put("ok", true)
                        put("durationMs", res.durationMs)
                        put("gridSize", gridSize.storageKey)
                        put("childrenCount", spec?.children?.size ?: 0)
                        put("pagesCount", spec?.pages?.size ?: 0)
                        put("overflowMode", spec?.overflowMode?.name?.lowercase() ?: "auto")
                        put("logs", logsArr)
                    }.toString())
                }
            }

            "update_current_editor" -> {
                val code = args["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (code.isBlank()) {
                    return toolError("Поле code не может быть пустым.")
                }
                val nameArg = args["name"]?.jsonPrimitive?.contentOrNull
                val sizeArg = args["default_size"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { isValidSizeInput(it) }
                    ?.let { WidgetGridSize.parse(it).storageKey }
                val gridSize = sizeArg?.let { WidgetGridSize.parse(it) }
                    ?: ScriptletMcpBridge.editorSnapshot.value.gridSize
                val testRes = engine.execute(
                    code = code,
                    scriptId = ScriptletMcpBridge.editorSnapshot.value.scriptId,
                    widgetFamily = gridSize.toCompatFamily(),
                    gridSize = gridSize
                )

                ScriptletMcpBridge.emitEditorUpdate(
                    McpEditorUpdate(
                        name = nameArg,
                        code = code,
                        defaultSize = sizeArg,
                        statusMessage = "код обновлён из margycode"
                    )
                )
                ScriptletMcpBridge.recordRequest(
                    "tool:update_current_editor",
                    if (testRes.error == null) "обновлён редактор" else "обновлён (есть ошибка JS)",
                    isError = testRes.error != null
                )
                toolSuccess(buildJsonObject {
                    put("appliedToEditor", true)
                    put("engineOk", testRes.error == null)
                    testRes.error?.let {
                        put("error", it.message)
                        it.lineNumber?.let { ln -> put("lineNumber", ln) }
                    }
                    put("gridSize", gridSize.storageKey)
                    put("pagesCount", testRes.widget?.pages?.size ?: 0)
                    put("childrenCount", testRes.widget?.children?.size ?: 0)
                }.toString())
            }

            "save_script" -> {
                val code = args["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (code.isBlank()) return toolError("Поле code не может быть пустым.")
                val reqId = args["script_id"]?.jsonPrimitive?.longOrNull
                val nameArg = args["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val rawSizeArg = args["default_size"]?.jsonPrimitive?.contentOrNull
                val sizeArg = rawSizeArg?.takeIf { isValidSizeInput(it) }
                    ?.let { WidgetGridSize.parse(it).storageKey }
                val descArg = args["description"]?.jsonPrimitive?.contentOrNull

                val existing = if (reqId != null && reqId > 0L) repository.getScriptById(reqId) else null
                val gridSize = WidgetGridSize.parse(sizeArg ?: existing?.defaultSize)
                val testRes = engine.execute(
                    code = code,
                    scriptId = reqId ?: 0L,
                    widgetFamily = gridSize.toCompatFamily(),
                    gridSize = gridSize
                )

                val toSave = if (existing != null) {
                    existing.copy(
                        name = nameArg.ifBlank { existing.name },
                        description = descArg ?: existing.description,
                        code = code,
                        defaultSize = sizeArg ?: existing.defaultSize,
                        lastRunStatus = if (testRes.isSuccess) "success" else "error",
                        lastRunError = testRes.error?.message,
                        lastRunDurationMs = testRes.durationMs
                    )
                } else {
                    WidgetScript(
                        name = nameArg.ifBlank { "виджет от margycode" },
                        description = descArg ?: "создано в margycode через mcp",
                        code = code,
                        defaultSize = sizeArg ?: WidgetGridSize.MEDIUM.storageKey,
                        accentHex = "#007AFF",
                        category = "margycode",
                        lastRunStatus = if (testRes.isSuccess) "success" else "error",
                        lastRunError = testRes.error?.message,
                        lastRunDurationMs = testRes.durationMs
                    )
                }

                val savedId = repository.saveScript(toSave)
                val activeId = ScriptletMcpBridge.editorSnapshot.value.scriptId
                if (reqId == null || reqId == activeId || activeId == 0L) {
                    ScriptletMcpBridge.emitEditorUpdate(
                        McpEditorUpdate(
                            scriptId = savedId,
                            name = toSave.name,
                            code = code,
                            defaultSize = toSave.defaultSize,
                            statusMessage = "сохранено из margycode (${toSave.name})"
                        )
                    )
                }
                ScriptletMcpBridge.recordRequest(
                    "tool:save_script",
                    "${toSave.name} (#$savedId)",
                    isError = testRes.error != null
                )
                toolSuccess(buildJsonObject {
                    put("saved", true)
                    put("scriptId", savedId)
                    put("name", toSave.name)
                    put("defaultSize", toSave.defaultSize)
                    put("engineOk", testRes.error == null)
                    testRes.error?.let {
                        put("error", it.message)
                        it.lineNumber?.let { ln -> put("lineNumber", ln) }
                    }
                }.toString())
            }

            "get_device_snapshot" -> {
                val reader = SensorSnapshotReader(appContext)
                val sensors = reader.availableSensorKeys()
                val activity = reader.readStepActivitySnapshot(includeMotionClassification = false)
                val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
                ScriptletMcpBridge.recordRequest("tool:get_device_snapshot", "${sensors.size} датчиков")
                toolSuccess(buildJsonObject {
                    put("localTime", nowStr)
                    put("activityPermissionGranted", activity.permissionGranted)
                    put("hasStepCounter", activity.sensorPresent)
                    put("todaySteps", activity.todaySteps)
                    put("sinceBootSteps", activity.sinceBootSteps)
                    put("activityState", activity.state)
                    put("availableSensors", buildJsonArray { sensors.forEach { add(JsonPrimitive(it)) } })
                }.toString())
            }

            else -> {
                ScriptletMcpBridge.recordRequest("tool:$name", "неизвестный инструмент", isError = true)
                toolError("Неизвестный инструмент: $name")
            }
        }
    }

    private fun isValidSizeInput(raw: String?): Boolean {
        val clean = raw?.trim()?.lowercase() ?: return false
        if (clean in setOf("small", "medium", "large")) return true
        return Regex("""^\d+\s*[xх×*]\s*\d+$""").matches(clean)
    }

    private fun toolSuccess(text: String): JsonObject = buildJsonObject {
        putJsonArray("content") {
            add(buildJsonObject {
                put("type", "text")
                put("text", text)
            })
        }
        put("isError", false)
    }

    private fun toolError(text: String): JsonObject = buildJsonObject {
        putJsonArray("content") {
            add(buildJsonObject {
                put("type", "text")
                put("text", text)
            })
        }
        put("isError", true)
    }

    private fun jsonRpcResult(id: JsonElement, result: JsonObject): JsonObject = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }

    private fun jsonRpcError(id: JsonElement?, code: Int, message: String): JsonObject = buildJsonObject {
        put("jsonrpc", "2.0")
        if (id != null) put("id", id) else put("id", JsonNull)
        putJsonObject("error") {
            put("code", code)
            put("message", message)
        }
    }

    private data class HttpRequestData(
        val method: String,
        val target: String,
        val headers: Map<String, String>,
        val body: ByteArray
    )

    private fun readHttpRequest(input: BufferedInputStream): HttpRequestData? {
        val requestLine = readAsciiLine(input) ?: return null
        if (requestLine.isBlank()) return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null
        val method = parts[0].trim()
        val target = parts[1].trim()

        val headers = linkedMapOf<String, String>()
        while (true) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                val k = line.substring(0, colon).trim().lowercase()
                val v = line.substring(colon + 1).trim()
                headers[k] = v
            }
        }

        val transferEncoding = headers["transfer-encoding"]?.lowercase().orEmpty()
        val body = when {
            transferEncoding.contains("chunked") -> readChunkedBody(input)
            else -> {
                val len = (headers["content-length"]?.toIntOrNull() ?: 0)
                    .coerceIn(0, MAX_REQUEST_BYTES)
                readExactBytes(input, len)
            }
        }

        return HttpRequestData(method = method, target = target, headers = headers, body = body)
    }

    private fun readAsciiLine(input: InputStream): String? {
        val baos = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (baos.size() == 0) null else baos.toString("UTF-8")
            }
            if (b == '\n'.code) break
            if (b != '\r'.code) {
                baos.write(b)
                if (baos.size() > 16_384) break
            }
        }
        return baos.toString("UTF-8")
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        if (count <= 0) return ByteArray(0)
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(buf, offset, count - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == count) buf else buf.copyOf(offset)
    }

    private fun readChunkedBody(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val sizeLine = readAsciiLine(input) ?: break
            val chunkSize = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: break
            if (chunkSize <= 0) {
                // consume trailing headers
                while (true) {
                    val trailer = readAsciiLine(input) ?: break
                    if (trailer.isEmpty()) break
                }
                break
            }
            if (out.size() + chunkSize > MAX_REQUEST_BYTES) break
            val chunk = readExactBytes(input, chunkSize)
            out.write(chunk)
            readAsciiLine(input) // CRLF after chunk
        }
        return out.toByteArray()
    }

    private fun writeHttpResponse(
        output: OutputStream,
        status: String,
        contentType: String,
        body: ByteArray,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val header = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, DELETE, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type, Authorization, Accept, Mcp-Session-Id, X-Api-Key\r\n")
            extraHeaders.forEach { (k, v) -> append("$k: $v\r\n") }
            append("\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))
        if (body.isNotEmpty()) {
            output.write(body)
        }
        output.flush()
    }

    companion object {
        private val SESSION_ID = "scriptlet-${UUID.randomUUID().toString().take(8)}"
    }
}
