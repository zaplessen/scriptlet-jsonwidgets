package com.example.mcp

import android.content.Context
import com.example.engine.WidgetFamily
import com.example.engine.WidgetGridSize
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.security.SecureRandom

data class McpActivityEntry(
    val timestampMs: Long,
    val method: String,
    val detail: String,
    val isError: Boolean = false
)

data class McpServerStatus(
    val isRunning: Boolean = false,
    val port: Int = DEFAULT_PORT,
    val requireAuth: Boolean = false,
    val bearerToken: String = "",
    val requestCount: Int = 0,
    val lastMethod: String? = null,
    val lastError: String? = null,
    val logs: List<McpActivityEntry> = emptyList()
) {
    val endpointUrl: String
        get() = "http://127.0.0.1:$port/mcp"

    val sseUrl: String
        get() = "http://127.0.0.1:$port/sse"

    val skillUrl: String
        get() = "http://127.0.0.1:$port/skill/SKILL.md"

    companion object {
        const val DEFAULT_PORT = 8765
    }
}

data class McpEditorSnapshot(
    val scriptId: Long = 0L,
    val name: String = "безымянный виджет",
    val code: String = "",
    val family: WidgetFamily = WidgetFamily.MEDIUM,
    val gridSize: WidgetGridSize = WidgetGridSize.MEDIUM,
    val errorLine: Int? = null,
    val errorMessage: String? = null
)

data class McpEditorUpdate(
    val scriptId: Long? = null,
    val name: String? = null,
    val code: String,
    val defaultSize: String? = null,
    val statusMessage: String = "код обновлён через margycode mcp"
)

object ScriptletMcpBridge {
    private const val PREFS_NAME = "scriptlet_mcp_prefs"
    private const val KEY_REQUIRE_AUTH = "require_auth"
    private const val KEY_BEARER_TOKEN = "bearer_token"

    private val _status = MutableStateFlow(McpServerStatus())
    val status: StateFlow<McpServerStatus> = _status.asStateFlow()

    private val _editorSnapshot = MutableStateFlow(McpEditorSnapshot())
    val editorSnapshot: StateFlow<McpEditorSnapshot> = _editorSnapshot.asStateFlow()

    private val _editorUpdates = MutableSharedFlow<McpEditorUpdate>(extraBufferCapacity = 8)
    val editorUpdates: SharedFlow<McpEditorUpdate> = _editorUpdates.asSharedFlow()

    fun initConfig(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val requireAuth = prefs.getBoolean(KEY_REQUIRE_AUTH, false)
        var token = prefs.getString(KEY_BEARER_TOKEN, null).orEmpty()
        if (token.isBlank()) {
            token = generateToken()
            prefs.edit().putString(KEY_BEARER_TOKEN, token).apply()
        }
        _status.update {
            it.copy(
                requireAuth = requireAuth,
                bearerToken = token
            )
        }
    }

    fun setRequireAuth(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var token = _status.value.bearerToken
        if (token.isBlank()) {
            token = generateToken()
            prefs.edit().putString(KEY_BEARER_TOKEN, token).apply()
        }
        prefs.edit().putBoolean(KEY_REQUIRE_AUTH, enabled).apply()
        _status.update {
            it.copy(
                requireAuth = enabled,
                bearerToken = token
            )
        }
    }

    fun regenerateToken(context: Context): String {
        val token = generateToken()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BEARER_TOKEN, token)
            .apply()
        _status.update { it.copy(bearerToken = token) }
        return token
    }

    fun updateServerRunning(running: Boolean, port: Int, error: String? = null) {
        _status.update {
            it.copy(
                isRunning = running,
                port = port,
                lastError = error
            )
        }
    }

    fun recordRequest(method: String, detail: String = "", isError: Boolean = false) {
        val entry = McpActivityEntry(
            timestampMs = System.currentTimeMillis(),
            method = method,
            detail = detail,
            isError = isError
        )
        _status.update { cur ->
            cur.copy(
                requestCount = cur.requestCount + 1,
                lastMethod = method,
                logs = (listOf(entry) + cur.logs).take(25)
            )
        }
    }

    fun updateEditorSnapshot(snapshot: McpEditorSnapshot) {
        _editorSnapshot.value = snapshot
    }

    fun emitEditorUpdate(update: McpEditorUpdate) {
        _editorUpdates.tryEmit(update)
    }

    private fun generateToken(): String {
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val rnd = SecureRandom()
        return buildString {
            append("scr_")
            repeat(20) {
                append(alphabet[rnd.nextInt(alphabet.length)])
            }
        }
    }
}
