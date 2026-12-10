package com.example.data.repository

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import com.example.data.StarterScripts
import com.example.data.local.ScriptDao
import com.example.data.model.PinnedWidget
import com.example.data.model.WidgetScript
import com.example.widget.ScriptletGlanceWidget
import kotlinx.coroutines.flow.Flow

class ScriptRepository(
    private val dao: ScriptDao,
    private val appContext: Context
) {
    val allScripts: Flow<List<WidgetScript>> = dao.observeAllScripts()
    val allPinnedWidgets: Flow<List<PinnedWidget>> = dao.observeAllPinnedWidgets()

    suspend fun ensureSeeded() {
        val count = dao.getScriptCount()
        if (count == 0) {
            dao.insertAllScripts(StarterScripts.initialStarterEntities())
            return
        }
        val legacyMap = mapOf(
            "Device Pulse" to StarterScripts.templates[0],
            "BTC Live Ticker" to StarterScripts.templates[1],
            "Day Progress" to StarterScripts.templates[2],
            "Open-Meteo Weather" to StarterScripts.templates[3]
        )
        dao.getAllScriptsOnce().forEach { existing ->
            val localized = if (existing.isStarter) legacyMap[existing.name] else null
            if (localized != null) {
                dao.updateScript(
                    existing.copy(
                        name = localized.name,
                        description = localized.description,
                        category = localized.category,
                        code = localized.code
                    )
                )
            }
        }
    }

    suspend fun getScriptById(id: Long): WidgetScript? = dao.getScriptById(id)

    suspend fun getAllScriptsSnapshot(): List<WidgetScript> = dao.getAllScriptsOnce()

    suspend fun getLatestScript(): WidgetScript? = dao.getLatestScript()

    suspend fun saveScript(script: WidgetScript): Long {
        val now = System.currentTimeMillis()
        val id = if (script.id == 0L) {
            dao.insertScript(script.copy(createdAt = now, updatedAt = now))
        } else {
            val updated = script.copy(updatedAt = now)
            dao.updateScript(updated)
            script.id
        }
        refreshWidgetsForScript(id)
        return id
    }

    suspend fun deleteScript(id: Long) {
        val pinned = dao.getPinnedWidgetsForScript(id)
        pinned.forEach { dao.deletePinnedWidget(it.appWidgetId) }
        dao.deleteScriptById(id)
    }

    suspend fun bindPinnedWidget(
        appWidgetId: Int,
        scriptId: Long,
        widgetFamily: String = "medium",
        parameter: String = ""
    ) {
        dao.upsertPinnedWidget(
            PinnedWidget(
                appWidgetId = appWidgetId,
                scriptId = scriptId,
                widgetFamily = widgetFamily,
                parameter = parameter,
                updatedAt = System.currentTimeMillis()
            )
        )
        refreshSingleAppWidget(appWidgetId)
    }

    suspend fun getPinnedWidget(appWidgetId: Int): PinnedWidget? = dao.getPinnedWidget(appWidgetId)

    suspend fun removePinnedWidget(appWidgetId: Int) {
        dao.deletePinnedWidget(appWidgetId)
    }

    suspend fun refreshWidgetsForScript(scriptId: Long) {
        try {
            val manager = GlanceAppWidgetManager(appContext)
            val glanceIds = manager.getGlanceIds(ScriptletGlanceWidget::class.java)
            val boundIds = dao.getPinnedWidgetsForScript(scriptId).map { it.appWidgetId }.toSet()
            val widget = ScriptletGlanceWidget()
            glanceIds.forEach { gId ->
                val appWidgetId = manager.getAppWidgetId(gId)
                if (boundIds.isEmpty() || appWidgetId in boundIds) {
                    widget.update(appContext, gId)
                }
            }
        } catch (_: Exception) {
        }
    }

    suspend fun refreshSingleAppWidget(appWidgetId: Int) {
        try {
            val manager = GlanceAppWidgetManager(appContext)
            val glanceIds = manager.getGlanceIds(ScriptletGlanceWidget::class.java)
            val widget = ScriptletGlanceWidget()
            glanceIds.forEach { gId ->
                if (manager.getAppWidgetId(gId) == appWidgetId) {
                    widget.update(appContext, gId)
                }
            }
        } catch (_: Exception) {
        }
    }

    suspend fun refreshAllWidgets() {
        try {
            val manager = GlanceAppWidgetManager(appContext)
            val glanceIds = manager.getGlanceIds(ScriptletGlanceWidget::class.java)
            val widget = ScriptletGlanceWidget()
            glanceIds.forEach { gId ->
                widget.update(appContext, gId)
            }
        } catch (_: Exception) {
        }
    }
}
