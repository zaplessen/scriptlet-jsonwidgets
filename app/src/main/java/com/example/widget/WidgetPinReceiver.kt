package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.ScriptletDatabase
import com.example.data.repository.ScriptRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class WidgetPinReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        val scriptId = intent.getLongExtra(EXTRA_SCRIPT_ID, -1L)
        val family = intent.getStringExtra(EXTRA_WIDGET_FAMILY) ?: "medium"
        val parameter = intent.getStringExtra(EXTRA_WIDGET_PARAM) ?: ""

        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID && scriptId > 0L) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val dao = ScriptletDatabase.getInstance(context).scriptDao()
                    val repo = ScriptRepository(dao, context.applicationContext)
                    repo.bindPinnedWidget(
                        appWidgetId = appWidgetId,
                        scriptId = scriptId,
                        widgetFamily = family,
                        parameter = parameter
                    )
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val EXTRA_SCRIPT_ID = "extra_script_id"
        const val EXTRA_WIDGET_FAMILY = "extra_widget_family"
        const val EXTRA_WIDGET_PARAM = "extra_widget_param"
    }
}
