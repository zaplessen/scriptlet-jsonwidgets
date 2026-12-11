package com.example.viewmodel

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAttachment
import com.example.ai.AttachmentKind
import com.example.ai.AttachmentParser
import com.example.mcp.McpEditorSnapshot
import com.example.mcp.ScriptletMcpBridge
import com.example.data.ScriptTemplate
import com.example.data.StarterScripts
import com.example.data.model.PinnedWidget
import com.example.data.model.WidgetScript
import com.example.data.repository.ScriptRepository
import androidx.glance.appwidget.updateAll
import com.example.engine.ScriptExecutionResult
import com.example.engine.ScriptWidgetEngine
import com.example.engine.WidgetFamily
import com.example.engine.WidgetGridSize
import com.example.engine.WidgetLayoutPrefs
import com.example.engine.WidgetOverflowMode
import com.example.engine.WidgetSpec
import com.example.widget.ScriptletGlanceWidget
import com.example.widget.ScriptletWidgetReceiver
import com.example.widget.WidgetPinReceiver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "ScriptletViewModel"

data class EditorUiState(
    val scriptId: Long = 0L,
    val name: String = "безымянный виджет",
    val description: String = "",
    val code: String = "",
    val selectedGridSize: WidgetGridSize = WidgetGridSize.MEDIUM,
    val widgetParameter: String = "",
    val isRunning: Boolean = false,
    val executionResult: ScriptExecutionResult? = null,
    val hasUnsavedChanges: Boolean = false,
    val isConsoleExpanded: Boolean = false,
    val lightWallpaper: Boolean = true,
    val statusBanner: String? = null,
    val isAiSheetOpen: Boolean = false,
    val aiPrompt: String = "",
    val aiAttachments: List<AiAttachment> = emptyList(),
    val aiIsParsingAttachment: Boolean = false,
    val isLivePreview: Boolean = false,
    val overflowMode: WidgetOverflowMode = WidgetOverflowMode.AUTO
) {
    val selectedFamily: WidgetFamily
        get() = selectedGridSize.toCompatFamily()
}

class ScriptletViewModel(
    private val repository: ScriptRepository,
    private val engine: ScriptWidgetEngine
) : ViewModel() {

    val scripts: StateFlow<List<WidgetScript>> = repository.allScripts
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val pinnedWidgets: StateFlow<List<PinnedWidget>> = repository.allPinnedWidgets
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    private val _editorState = MutableStateFlow(EditorUiState())
    val editorState: StateFlow<EditorUiState> = _editorState.asStateFlow()

    private val _cardPreviews = MutableStateFlow<Map<String, WidgetSpec?>>(emptyMap())
    val cardPreviews: StateFlow<Map<String, WidgetSpec?>> = _cardPreviews.asStateFlow()

    private val _loadingPreviewKeys = MutableStateFlow<Set<String>>(emptySet())
    val loadingPreviewKeys: StateFlow<Set<String>> = _loadingPreviewKeys.asStateFlow()

    private val requestedPreviewKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val previewSemaphore = Semaphore(2)

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
        }
        viewModelScope.launch {
            repository.allScripts.collect { list ->
                list.forEach { script ->
                    val key = scriptPreviewKey(script)
                    enqueueCardPreview(
                        key = key,
                        code = script.code,
                        scriptId = script.id,
                        defaultSize = script.defaultSize
                    )
                }
            }
        }
        viewModelScope.launch {
            StarterScripts.templates.forEach { tpl ->
                val key = templatePreviewKey(tpl.id)
                enqueueCardPreview(
                    key = key,
                    code = tpl.code,
                    scriptId = 0L,
                    defaultSize = tpl.defaultSize
                )
            }
        }
        viewModelScope.launch {
            ScriptletMcpBridge.editorUpdates.collect { update ->
                val mappedGrid = update.defaultSize
                    ?.takeIf { it.isNotBlank() }
                    ?.let { WidgetGridSize.parse(it) }
                    ?: _editorState.value.selectedGridSize
                _editorState.update { cur ->
                    cur.copy(
                        scriptId = update.scriptId ?: cur.scriptId,
                        name = update.name?.takeIf { it.isNotBlank() } ?: cur.name,
                        code = update.code,
                        selectedGridSize = mappedGrid,
                        hasUnsavedChanges = update.scriptId == null,
                        isAiSheetOpen = false,
                        statusBanner = update.statusMessage
                    )
                }
                syncMcpSnapshot()
                runCurrentScript()
            }
        }
    }

    private fun enqueueCardPreview(
        key: String,
        code: String,
        scriptId: Long,
        defaultSize: String
    ) {
        if (code.isBlank() || _cardPreviews.value[key] != null) return
        if (!requestedPreviewKeys.add(key)) return

        viewModelScope.launch(Dispatchers.Default) {
            _loadingPreviewKeys.update { it + key }
            var completedSpec: WidgetSpec? = null
            try {
                completedSpec = previewSemaphore.withPermit {
                    val grid = WidgetGridSize.parse(defaultSize)
                    val res = withTimeoutOrNull(12_000L) {
                        engine.execute(
                            code = code,
                            scriptId = scriptId,
                            widgetFamily = grid.toCompatFamily(),
                            gridSize = grid,
                            runsInWidget = false,
                            previewMode = true
                        )
                    }
                    if (res?.error != null) {
                        Log.w(TAG, "Preview error for $key: ${res.error.message}")
                    }
                    res?.widget
                }
                if (completedSpec != null) {
                    _cardPreviews.update { it + (key to completedSpec) }
                }
            } catch (e: CancellationException) {
                requestedPreviewKeys.remove(key)
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Preview generation failed for $key", t)
                requestedPreviewKeys.remove(key)
            } finally {
                if (completedSpec == null) {
                    requestedPreviewKeys.remove(key)
                }
                _loadingPreviewKeys.update { it - key }
            }
        }
    }

    companion object {
        fun scriptPreviewKey(script: WidgetScript): String =
            "s_${script.id}_${script.defaultSize}_${script.code.hashCode()}"

        fun templatePreviewKey(templateId: String): String =
            "t_$templateId"
    }

    private fun syncMcpSnapshot() {
        val st = _editorState.value
        val err = st.executionResult?.error
        ScriptletMcpBridge.updateEditorSnapshot(
            McpEditorSnapshot(
                scriptId = st.scriptId,
                name = st.name,
                code = st.code,
                family = st.selectedFamily,
                gridSize = st.selectedGridSize,
                errorLine = err?.lineNumber,
                errorMessage = err?.message
            )
        )
    }

    fun openScript(scriptId: Long?, openAiOnStart: Boolean = false) {
        if (scriptId == null || scriptId <= 0L) {
            _editorState.value = EditorUiState(isAiSheetOpen = openAiOnStart)
            syncMcpSnapshot()
            return
        }
        viewModelScope.launch {
            val loaded = repository.getScriptById(scriptId)
            if (loaded != null) {
                val gridSize = WidgetGridSize.parse(loaded.defaultSize)
                _editorState.value = EditorUiState(
                    scriptId = loaded.id,
                    name = loaded.name,
                    description = loaded.description,
                    code = loaded.code,
                    selectedGridSize = gridSize,
                    hasUnsavedChanges = false,
                    isAiSheetOpen = openAiOnStart
                )
                syncMcpSnapshot()
                runCurrentScript()
            } else {
                _editorState.value = EditorUiState(isAiSheetOpen = openAiOnStart)
                syncMcpSnapshot()
            }
        }
    }

    fun createFromTemplate(template: ScriptTemplate, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val newId = repository.saveScript(
                WidgetScript(
                    name = template.name,
                    description = template.description,
                    code = template.code,
                    defaultSize = template.defaultSize,
                    accentHex = template.accentHex,
                    category = template.category,
                    isStarter = false
                )
            )
            onCreated(newId)
        }
    }

    fun createFromPastedCode(rawCode: String, onCreated: (Long) -> Unit) {
        val cleaned = rawCode.trim()
        if (cleaned.isEmpty()) return
        val firstComment = cleaned.lineSequence()
            .firstOrNull { it.trim().startsWith("//") }
            ?.trim()
            ?.removePrefix("//")
            ?.trim()
            ?.take(36)
            ?.takeIf { it.isNotBlank() }

        val title = firstComment ?: "вставленный виджет"
        viewModelScope.launch {
            val newId = repository.saveScript(
                WidgetScript(
                    name = title,
                    description = "скопипащено из буфера",
                    code = cleaned,
                    defaultSize = "medium",
                    accentHex = "#38BDF8",
                    category = "импорт"
                )
            )
            onCreated(newId)
        }
    }

    fun updateName(name: String) {
        _editorState.update { it.copy(name = name, hasUnsavedChanges = true) }
        syncMcpSnapshot()
    }

    fun updateCode(code: String) {
        _editorState.update { it.copy(code = code, hasUnsavedChanges = true) }
        syncMcpSnapshot()
    }

    fun insertSnippet(snippet: String) {
        _editorState.update { state ->
            val separator = if (state.code.isEmpty() || state.code.endsWith("\n")) "" else "\n"
            state.copy(
                code = state.code + separator + snippet,
                hasUnsavedChanges = true
            )
        }
        syncMcpSnapshot()
    }

    fun selectFamily(family: WidgetFamily) {
        selectGridSize(WidgetGridSize.fromFamily(family))
    }

    fun selectGridSize(gridSize: WidgetGridSize) {
        val coerced = gridSize.coerced
        _editorState.update { it.copy(selectedGridSize = coerced, hasUnsavedChanges = true) }
        syncMcpSnapshot()
        if (_editorState.value.code.isNotBlank()) {
            runCurrentScript()
        }
    }

    fun updateParameter(param: String) {
        _editorState.update { it.copy(widgetParameter = param) }
    }

    fun toggleConsole() {
        _editorState.update { it.copy(isConsoleExpanded = !it.isConsoleExpanded) }
    }

    fun toggleWallpaper() {
        _editorState.update { it.copy(lightWallpaper = !it.lightWallpaper) }
    }

    fun syncOverflowMode(context: Context, scriptId: Long) {
        val saved = WidgetLayoutPrefs.getScriptOverflowMode(context, scriptId) ?: WidgetOverflowMode.AUTO
        _editorState.update { it.copy(overflowMode = saved) }
    }

    fun cycleOverflowMode(context: Context) {
        val next = when (_editorState.value.overflowMode) {
            WidgetOverflowMode.AUTO -> WidgetOverflowMode.PAGES
            WidgetOverflowMode.PAGES -> WidgetOverflowMode.SCROLL
            WidgetOverflowMode.SCROLL -> WidgetOverflowMode.AUTO
        }
        val scriptId = _editorState.value.scriptId
        if (scriptId > 0L) {
            WidgetLayoutPrefs.setScriptOverflowMode(context, scriptId, next)
            val ids = pinnedWidgets.value.filter { it.scriptId == scriptId }.map { it.appWidgetId }
            WidgetLayoutPrefs.clearCachedSpecsForWidgetIds(context, ids)
            viewModelScope.launch {
                runCatching { ScriptletGlanceWidget().updateAll(context) }
            }
        }
        _editorState.update {
            it.copy(
                overflowMode = next,
                statusBanner = when (next) {
                    WidgetOverflowMode.AUTO -> "режим: авто-страницы при нехватке места"
                    WidgetOverflowMode.PAGES -> "режим: листать по страницам"
                    WidgetOverflowMode.SCROLL -> "режим: вертикальный скролл"
                }
            )
        }
    }

    fun clearStatusBanner() {
        _editorState.update { it.copy(statusBanner = null) }
    }

    fun openAiSheet(prefillPrompt: String? = null) {
        _editorState.update { state ->
            state.copy(
                isAiSheetOpen = true,
                aiPrompt = prefillPrompt ?: state.aiPrompt
            )
        }
    }

    fun closeAiSheet() {
        _editorState.update { it.copy(isAiSheetOpen = false) }
    }

    fun updateAiPrompt(prompt: String) {
        _editorState.update { it.copy(aiPrompt = prompt) }
    }

    fun addAiAttachments(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _editorState.update { it.copy(aiIsParsingAttachment = true) }
            val parsed = mutableListOf<AiAttachment>()
            val warnings = mutableListOf<String>()
            for (uri in uris) {
                try {
                    val att = AttachmentParser.parseUri(context, uri)
                    if (att.kind == AttachmentKind.UNSUPPORTED) {
                        warnings.add("${att.displayName}: ${att.note ?: "не поддерживается"}")
                    } else {
                        parsed.add(att)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to parse attachment $uri", e)
                    warnings.add("не удалось открыть файл: ${e.localizedMessage ?: "ошибка"}")
                }
            }
            _editorState.update { state ->
                state.copy(
                    aiAttachments = (state.aiAttachments + parsed).take(8),
                    aiIsParsingAttachment = false,
                    statusBanner = warnings.firstOrNull() ?: state.statusBanner
                )
            }
        }
    }

    fun removeAiAttachment(attachmentId: String) {
        _editorState.update { state ->
            state.copy(aiAttachments = state.aiAttachments.filterNot { it.id == attachmentId })
        }
    }

    fun runCurrentScript() {
        val snapshot = _editorState.value
        if (snapshot.isRunning) return

        viewModelScope.launch {
            _editorState.update { it.copy(isRunning = true, statusBanner = null) }

            val persistedId = persistEditorScriptInternal(snapshot)
            val result = engine.execute(
                code = snapshot.code,
                scriptId = persistedId,
                widgetFamily = snapshot.selectedFamily,
                gridSize = snapshot.selectedGridSize,
                runsInWidget = false,
                widgetParameter = snapshot.widgetParameter
            )

            repository.getScriptById(persistedId)?.let { existing ->
                repository.saveScript(
                    existing.copy(
                        lastRunStatus = if (result.isSuccess) "success" else "error",
                        lastRunError = result.error?.message,
                        lastRunDurationMs = result.durationMs
                    )
                )
            }

            if (result.widget != null && persistedId > 0L) {
                val previewKey = "s_${persistedId}_${snapshot.selectedGridSize.storageKey}_${snapshot.code.hashCode()}"
                _cardPreviews.update { it + (previewKey to result.widget) }
            }

            _editorState.update {
                it.copy(
                    scriptId = persistedId,
                    isRunning = false,
                    executionResult = result,
                    hasUnsavedChanges = false,
                    isConsoleExpanded = it.isConsoleExpanded || result.error != null
                )
            }
            syncMcpSnapshot()
        }
    }

    fun triggerWidgetAction(actionId: String) {
        val snapshot = _editorState.value
        if (snapshot.isRunning || actionId.isBlank() || snapshot.code.isBlank()) return

        viewModelScope.launch {
            val persistedId = persistEditorScriptInternal(snapshot)
            val result = engine.execute(
                code = snapshot.code,
                scriptId = persistedId,
                widgetFamily = snapshot.selectedFamily,
                gridSize = snapshot.selectedGridSize,
                runsInWidget = false,
                widgetParameter = snapshot.widgetParameter,
                widgetAction = actionId
            )

            repository.getScriptById(persistedId)?.let { existing ->
                repository.saveScript(
                    existing.copy(
                        lastRunStatus = if (result.isSuccess) "success" else "error",
                        lastRunError = result.error?.message,
                        lastRunDurationMs = result.durationMs
                    )
                )
            }

            _editorState.update {
                it.copy(
                    scriptId = persistedId,
                    executionResult = result,
                    hasUnsavedChanges = false,
                    isConsoleExpanded = it.isConsoleExpanded || result.error != null
                )
            }
        }
    }

    fun toggleLivePreview() {
        val next = !_editorState.value.isLivePreview
        _editorState.update { it.copy(isLivePreview = next) }
        if (next) {
            refreshLivePreview()
        }
    }

    fun refreshLivePreview() {
        val snapshot = _editorState.value
        if (snapshot.isRunning || snapshot.code.isBlank()) return

        viewModelScope.launch {
            val result = engine.execute(
                code = snapshot.code,
                scriptId = snapshot.scriptId,
                widgetFamily = snapshot.selectedFamily,
                gridSize = snapshot.selectedGridSize,
                runsInWidget = false,
                widgetParameter = snapshot.widgetParameter
            )
            if (result.widget != null && snapshot.scriptId > 0L) {
                val previewKey = "s_${snapshot.scriptId}_${snapshot.selectedGridSize.storageKey}_${snapshot.code.hashCode()}"
                _cardPreviews.update { it + (previewKey to result.widget) }
            }
            _editorState.update { it.copy(executionResult = result) }
        }
    }

    fun saveCurrentScript(context: Context? = null) {
        val snapshot = _editorState.value
        viewModelScope.launch {
            val savedId = persistEditorScriptInternal(snapshot)
            if (context != null && savedId > 0L) {
                WidgetLayoutPrefs.setScriptOverflowMode(context, savedId, snapshot.overflowMode)
                val ids = pinnedWidgets.value.filter { it.scriptId == savedId }.map { it.appWidgetId }
                WidgetLayoutPrefs.clearCachedSpecsForWidgetIds(context, ids)
                runCatching { ScriptletGlanceWidget().updateAll(context) }
            }
            _editorState.update {
                it.copy(
                    scriptId = savedId,
                    hasUnsavedChanges = false,
                    statusBanner = "сохранено"
                )
            }
        }
    }

    private suspend fun persistEditorScriptInternal(snapshot: EditorUiState): Long {
        val safeName = snapshot.name.trim().ifBlank { "безымянный виджет" }
        val sizeStr = snapshot.selectedGridSize.storageKey
        val existing = if (snapshot.scriptId > 0L) repository.getScriptById(snapshot.scriptId) else null
        val model = if (existing != null) {
            existing.copy(
                name = safeName,
                code = snapshot.code,
                defaultSize = sizeStr
            )
        } else {
            WidgetScript(
                name = safeName,
                description = snapshot.description.ifBlank { "мой виджет" },
                code = snapshot.code,
                defaultSize = sizeStr
            )
        }
        return repository.saveScript(model)
    }

    fun deleteScript(id: Long) {
        viewModelScope.launch {
            repository.deleteScript(id)
        }
    }

    fun pinCurrentWidget(context: Context) {
        viewModelScope.launch {
            val snapshot = _editorState.value
            val savedId = persistEditorScriptInternal(snapshot)
            _editorState.update { it.copy(scriptId = savedId, hasUnsavedChanges = false) }

            val appWidgetManager = AppWidgetManager.getInstance(context)
            val provider = ComponentName(context, ScriptletWidgetReceiver::class.java)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appWidgetManager.isRequestPinAppWidgetSupported) {
                val callbackIntent = Intent(context, WidgetPinReceiver::class.java).apply {
                    putExtra(WidgetPinReceiver.EXTRA_SCRIPT_ID, savedId)
                    putExtra(WidgetPinReceiver.EXTRA_WIDGET_FAMILY, snapshot.selectedGridSize.storageKey)
                    putExtra(WidgetPinReceiver.EXTRA_WIDGET_PARAM, snapshot.widgetParameter)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                val successCallback = PendingIntent.getBroadcast(
                    context,
                    savedId.toInt(),
                    callbackIntent,
                    flags
                )
                val requested = appWidgetManager.requestPinAppWidget(provider, null, successCallback)
                _editorState.update {
                    it.copy(
                        statusBanner = if (requested) {
                            "подтверди добавление виджета на рабочий стол."
                        } else {
                            "лаунчер не дал закрепить сам. зажми экран → виджеты → Scriptlet."
                        }
                    )
                }
            } else {
                _editorState.update {
                    it.copy(
                        statusBanner = "зажми рабочий стол → виджеты → Scriptlet и выбери этот скрипт."
                    )
                }
            }
        }
    }
}
