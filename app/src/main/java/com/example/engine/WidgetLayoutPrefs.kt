package com.example.engine

import android.content.Context

object WidgetLayoutPrefs {
    private const val PREF_LAYOUT = "scriptlet_layout_prefs"
    private const val PREF_WIDGET_PAGES = "scriptlet_widget_pages"
    private const val PREF_WIDGET_CACHE = "scriptlet_widget_spec_cache"

    fun getScriptOverflowMode(context: Context, scriptId: Long): WidgetOverflowMode? {
        if (scriptId <= 0L) return null
        val raw = context.getSharedPreferences(PREF_LAYOUT, Context.MODE_PRIVATE)
            .getString("overflow_$scriptId", null) ?: return null
        return when (raw.lowercase()) {
            "pages" -> WidgetOverflowMode.PAGES
            "scroll" -> WidgetOverflowMode.SCROLL
            "auto" -> WidgetOverflowMode.AUTO
            else -> null
        }
    }

    fun setScriptOverflowMode(context: Context, scriptId: Long, mode: WidgetOverflowMode) {
        if (scriptId <= 0L) return
        context.getSharedPreferences(PREF_LAYOUT, Context.MODE_PRIVATE)
            .edit()
            .putString("overflow_$scriptId", mode.name.lowercase())
            .apply()
    }

    fun getWidgetPage(context: Context, appWidgetId: Int): Int {
        if (appWidgetId == -1) return 0
        return context.getSharedPreferences(PREF_WIDGET_PAGES, Context.MODE_PRIVATE)
            .getInt("page_$appWidgetId", 0)
            .coerceAtLeast(0)
    }

    fun setWidgetPage(context: Context, appWidgetId: Int, pageIndex: Int) {
        if (appWidgetId == -1) return
        context.getSharedPreferences(PREF_WIDGET_PAGES, Context.MODE_PRIVATE)
            .edit()
            .putInt("page_$appWidgetId", pageIndex.coerceAtLeast(0))
            .apply()
    }

    fun getCachedSpecJson(context: Context, appWidgetId: Int): String? {
        if (appWidgetId == -1) return null
        return context.getSharedPreferences(PREF_WIDGET_CACHE, Context.MODE_PRIVATE)
            .getString("spec_$appWidgetId", null)
    }

    fun setCachedSpecJson(context: Context, appWidgetId: Int, json: String) {
        if (appWidgetId == -1) return
        context.getSharedPreferences(PREF_WIDGET_CACHE, Context.MODE_PRIVATE)
            .edit()
            .putString("spec_$appWidgetId", json)
            .apply()
    }

    fun clearCachedSpec(context: Context, appWidgetId: Int) {
        if (appWidgetId == -1) return
        context.getSharedPreferences(PREF_WIDGET_CACHE, Context.MODE_PRIVATE)
            .edit()
            .remove("spec_$appWidgetId")
            .apply()
    }

    fun clearCachedSpecsForWidgetIds(context: Context, appWidgetIds: List<Int>) {
        if (appWidgetIds.isEmpty()) return
        val editor = context.getSharedPreferences(PREF_WIDGET_CACHE, Context.MODE_PRIVATE).edit()
        appWidgetIds.forEach { editor.remove("spec_$it") }
        editor.apply()
    }
}
