package com.example.navigation

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.ScriptsListScreen
import com.example.ui.screens.TemplatesDocsScreen
import com.example.viewmodel.ScriptletViewModel
import kotlinx.serialization.Serializable

@Serializable
data object ScriptsRoute

@Serializable
data object TemplatesRoute

@Serializable
data class EditorRoute(val scriptId: Long? = null)

@Composable
fun ScriptletAppShell(
    viewModel: ScriptletViewModel,
    widthSizeClass: WindowWidthSizeClass
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val isTopLevel = currentDest?.hasRoute<ScriptsRoute>() == true ||
        currentDest?.hasRoute<TemplatesRoute>() == true ||
        currentDest == null

    val useRail = widthSizeClass != WindowWidthSizeClass.Compact

    val scripts by viewModel.scripts.collectAsStateWithLifecycle()
    val pinnedWidgets by viewModel.pinnedWidgets.collectAsStateWithLifecycle()
    val editorState by viewModel.editorState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val openEditor: (Long?, Boolean) -> Unit = { id, openAi ->
        viewModel.openScript(id, openAiOnStart = openAi)
        navController.navigate(EditorRoute(scriptId = id))
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (isTopLevel && !useRail) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    val onScripts = currentDest?.hasRoute<ScriptsRoute>() == true || currentDest == null
                    val onTemplates = currentDest?.hasRoute<TemplatesRoute>() == true

                    NavigationBarItem(
                        selected = onScripts,
                        onClick = {
                            navController.navigate(ScriptsRoute) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (onScripts) Icons.Rounded.Code else Icons.Outlined.Code,
                                contentDescription = null
                            )
                        },
                        label = { Text(stringResource(R.string.nav_scripts)) },
                        modifier = Modifier.testTag("nav_scripts")
                    )

                    NavigationBarItem(
                        selected = onTemplates,
                        onClick = {
                            navController.navigate(TemplatesRoute) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (onTemplates) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome,
                                contentDescription = null
                            )
                        },
                        label = { Text(stringResource(R.string.nav_templates)) },
                        modifier = Modifier.testTag("nav_templates")
                    )
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            if (isTopLevel && useRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    val onScripts = currentDest?.hasRoute<ScriptsRoute>() == true || currentDest == null
                    val onTemplates = currentDest?.hasRoute<TemplatesRoute>() == true

                    NavigationRailItem(
                        selected = onScripts,
                        onClick = {
                            navController.navigate(ScriptsRoute) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (onScripts) Icons.Rounded.Code else Icons.Outlined.Code,
                                contentDescription = null
                            )
                        },
                        label = { Text(stringResource(R.string.nav_scripts)) }
                    )

                    NavigationRailItem(
                        selected = onTemplates,
                        onClick = {
                            navController.navigate(TemplatesRoute) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (onTemplates) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome,
                                contentDescription = null
                            )
                        },
                        label = { Text(stringResource(R.string.nav_templates)) }
                    )
                }
            }

            NavHost(
                navController = navController,
                startDestination = ScriptsRoute,
                modifier = Modifier.weight(1f)
            ) {
                composable<ScriptsRoute> {
                    ScriptsListScreen(
                        scripts = scripts,
                        pinnedWidgets = pinnedWidgets,
                        onOpenScript = { id -> openEditor(id, false) },
                        onCreateNew = { openEditor(null, false) },
                        onCreateWithAi = { openEditor(null, true) },
                        onPasteCode = { pasted ->
                            viewModel.createFromPastedCode(pasted) { newId ->
                                openEditor(newId, false)
                            }
                        },
                        onDeleteScript = { id -> viewModel.deleteScript(id) }
                    )
                }

                composable<TemplatesRoute> {
                    TemplatesDocsScreen(
                        onUseTemplate = { template ->
                            viewModel.createFromTemplate(template) { newId ->
                                openEditor(newId, false)
                            }
                        }
                    )
                }

                composable<EditorRoute> { entry ->
                    entry.toRoute<EditorRoute>()
                    EditorScreen(
                        state = editorState,
                        onBack = { navController.popBackStack() },
                        onNameChange = viewModel::updateName,
                        onCodeChange = viewModel::updateCode,
                        onInsertSnippet = viewModel::insertSnippet,
                        onSelectGridSize = viewModel::selectGridSize,
                        onParameterChange = viewModel::updateParameter,
                        onRun = viewModel::runCurrentScript,
                        onSave = { viewModel.saveCurrentScript(context) },
                        onToggleConsole = viewModel::toggleConsole,
                        onToggleWallpaper = viewModel::toggleWallpaper,
                        onPinWidget = { viewModel.pinCurrentWidget(context) },
                        onDismissBanner = viewModel::clearStatusBanner,
                        onOpenAiSheet = viewModel::openAiSheet,
                        onCloseAiSheet = viewModel::closeAiSheet,
                        onAiPromptChange = viewModel::updateAiPrompt,
                        onAddAiUris = { uris -> viewModel.addAiAttachments(context, uris) },
                        onRemoveAiAttachment = viewModel::removeAiAttachment,
                        onTriggerWidgetAction = viewModel::triggerWidgetAction,
                        onToggleLivePreview = viewModel::toggleLivePreview,
                        onRefreshLivePreview = viewModel::refreshLivePreview,
                        onCycleOverflowMode = { viewModel.cycleOverflowMode(context) },
                        onSyncOverflowMode = { id -> viewModel.syncOverflowMode(context, id) }
                    )
                }
            }
        }
    }
}
