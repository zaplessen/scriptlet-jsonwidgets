// SPDX-License-Identifier: GPL-3.0-or-later
package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.ScriptletDatabase
import com.example.data.repository.ScriptRepository
import com.example.engine.ScriptWidgetEngine
import com.example.engine.SensorSnapshotReader
import com.example.mcp.BackgroundHelper
import com.example.mcp.ScriptletMcpRuntime
import com.example.mcp.ScriptletMcpService
import com.example.navigation.ScriptletAppShell
import com.example.ui.theme.ScriptletTheme
import com.example.viewmodel.ScriptletViewModel

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ScriptletMcpRuntime.ensureStarted(applicationContext)
        SensorSnapshotReader.ensureContinuousTracking(applicationContext)
        if (BackgroundHelper.isBackgroundEnabled(applicationContext)) {
            ScriptletMcpService.startForegroundMcp(applicationContext)
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        setContent {
            val widthSizeClass = calculateWindowSizeClass(this).widthSizeClass
            val vm: ScriptletViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val dao = ScriptletDatabase.getInstance(app).scriptDao()
                        val repo = ScriptRepository(dao, app.applicationContext)
                        val engine = ScriptWidgetEngine(app.applicationContext)
                        ScriptletViewModel(repo, engine)
                    }
                }
            )
            ScriptletTheme {
                ScriptletAppShell(
                    viewModel = vm,
                    widthSizeClass = widthSizeClass
                )
            }
        }
    }
}
