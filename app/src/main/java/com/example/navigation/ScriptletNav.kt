package com.example.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.ui.components.LiquidGlassStyle
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.ProvideLiquidGlassEnvironment
import com.example.ui.components.liquidGlassBackdropSource
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.ScriptsListScreen
import com.example.ui.screens.TemplatesDocsScreen
import com.example.ui.theme.DEFAULT_CORNER_SMOOTHING
import com.example.ui.theme.SfProFontFamily
import com.example.ui.theme.SmoothRoundedCornerShape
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

    val useRail = widthSizeClass == WindowWidthSizeClass.Expanded

    val scripts by viewModel.scripts.collectAsStateWithLifecycle()
    val pinnedWidgets by viewModel.pinnedWidgets.collectAsStateWithLifecycle()
    val cardPreviews by viewModel.cardPreviews.collectAsStateWithLifecycle()
    val loadingPreviewKeys by viewModel.loadingPreviewKeys.collectAsStateWithLifecycle()
    val editorState by viewModel.editorState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val openEditor: (Long?, Boolean) -> Unit = { id, openAi ->
        viewModel.openScript(id, openAiOnStart = openAi)
        navController.navigate(EditorRoute(scriptId = id))
    }

    val onTemplates = currentDest?.hasRoute<TemplatesRoute>() == true
    val onScripts = !onTemplates

    val navigateTab: (Any) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val shellBackdropState = rememberLiquidGlassBackdropState()

    LaunchedEffect(onTemplates, shellBackdropState) {
        repeat(16) {
            withFrameNanos {
                shellBackdropState.notifyScrolled()
            }
        }
    }

    ProvideLiquidGlassEnvironment(backdropState = shellBackdropState) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White)
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (isTopLevel && useRail) {
                    NavigationRail(
                        containerColor = Color.White
                    ) {
                        NavigationRailItem(
                            selected = onScripts,
                            onClick = { navigateTab(ScriptsRoute) },
                            icon = {
                                Image(
                                    painter = painterResource(R.drawable.ic_tab_widgets),
                                    contentDescription = stringResource(R.string.nav_scripts),
                                    colorFilter = ColorFilter.tint(Color(0xFF111111)),
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_scripts)) }
                        )

                        NavigationRailItem(
                            selected = onTemplates,
                            onClick = { navigateTab(TemplatesRoute) },
                            icon = {
                                Image(
                                    painter = painterResource(R.drawable.ic_tab_templates),
                                    contentDescription = stringResource(R.string.nav_templates),
                                    colorFilter = ColorFilter.tint(Color(0xFF111111)),
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_templates)) }
                        )
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ScriptsRoute,
                    modifier = Modifier
                        .weight(1f)
                        .liquidGlassBackdropSource(shellBackdropState)
                ) {
                    composable<ScriptsRoute> {
                        ScriptsListScreen(
                            scripts = scripts,
                            pinnedWidgets = pinnedWidgets,
                            cardPreviews = cardPreviews,
                            loadingPreviewKeys = loadingPreviewKeys,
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
                            cardPreviews = cardPreviews,
                            loadingPreviewKeys = loadingPreviewKeys,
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

            AnimatedVisibility(
                visible = isTopLevel && !useRail,
                enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(160)) { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
            ) {
                FloatingPillBottomNav(
                    onScripts = onScripts,
                    onTemplates = onTemplates,
                    onSelectScripts = { navigateTab(ScriptsRoute) },
                    onSelectTemplates = { navigateTab(TemplatesRoute) }
                )
            }
        }
    }
}

@Composable
private fun FloatingPillBottomNav(
    onScripts: Boolean,
    onTemplates: Boolean,
    onSelectScripts: () -> Unit,
    onSelectTemplates: () -> Unit,
    modifier: Modifier = Modifier
) {
    val outerShape = remember { SmoothRoundedCornerShape(32.dp, DEFAULT_CORNER_SMOOTHING) }
    val lensShape = remember { SmoothRoundedCornerShape(27.dp, DEFAULT_CORNER_SMOOTHING) }
    val interactionScripts = remember { MutableInteractionSource() }
    val interactionTemplates = remember { MutableInteractionSource() }
    val scriptsPressed by interactionScripts.collectIsPressedAsState()
    val templatesPressed by interactionTemplates.collectIsPressedAsState()
    val anyPressed = scriptsPressed || templatesPressed

    val barScale by animateFloatAsState(
        targetValue = if (anyPressed) 1.022f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "liquidNavScale"
    )

    val tabWidth = 104.dp
    val tabGap = 4.dp
    val lensOffsetX by animateDpAsState(
        targetValue = if (onTemplates) tabWidth + tabGap else 0.dp,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "liquidLensSlide"
    )

    val activeLensFill = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFECEFF5).copy(alpha = 0.92f),
                Color(0xFFE1E6F0).copy(alpha = 0.88f),
                Color(0xFFD6DCE8).copy(alpha = 0.94f)
            )
        )
    }
    val activeLensRim = remember {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.98f),
                Color(0xFF94A3B8).copy(alpha = 0.48f),
                Color.White.copy(alpha = 0.94f)
            )
        )
    }

    LiquidGlassSurface(
        shape = outerShape,
        pressed = anyPressed,
        style = LiquidGlassStyle(
            blurRadius = 18.dp,
            cornerRadius = 32.dp,
            bezelWidth = 17.dp,
            refractionStrength = 13.dp,
            chromaticDispersion = 3.5.dp,
            tintColor = Color(0xFFF5F7FB),
            tintAlpha = 0.75f,
            elevation = 16.dp
        ),
        modifier = modifier.graphicsLayer {
            scaleX = barScale
            scaleY = barScale
        }
    ) {
        Box(modifier = Modifier.padding(5.dp)) {
            // Sliding translucent Liquid Glass lens highlighting the active tab
            Box(
                modifier = Modifier
                    .offset(x = lensOffsetX)
                    .width(tabWidth)
                    .height(54.dp)
                    .shadow(
                        elevation = 3.dp,
                        shape = lensShape,
                        ambientColor = Color.Black.copy(alpha = 0.08f),
                        spotColor = Color.Black.copy(alpha = 0.10f),
                        clip = false
                    )
                    .clip(lensShape)
                    .background(activeLensFill, lensShape)
                    .border(1.dp, activeLensRim, lensShape)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(tabGap)
            ) {
                FloatingPillTabItem(
                    label = stringResource(R.string.nav_scripts),
                    iconRes = R.drawable.ic_tab_widgets,
                    selected = onScripts,
                    tabWidth = tabWidth,
                    interactionSource = interactionScripts,
                    onClick = onSelectScripts,
                    modifier = Modifier.testTag("nav_scripts")
                )
                FloatingPillTabItem(
                    label = stringResource(R.string.nav_templates),
                    iconRes = R.drawable.ic_tab_templates,
                    selected = onTemplates,
                    tabWidth = tabWidth,
                    interactionSource = interactionTemplates,
                    onClick = onSelectTemplates,
                    modifier = Modifier.testTag("nav_templates")
                )
            }
        }
    }
}

@Composable
private fun FloatingPillTabItem(
    label: String,
    iconRes: Int,
    selected: Boolean,
    tabWidth: androidx.compose.ui.unit.Dp,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabShape = remember { SmoothRoundedCornerShape(27.dp, DEFAULT_CORNER_SMOOTHING) }
    val pressed by interactionSource.collectIsPressedAsState()

    val itemScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tabScale"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(tabWidth)
            .height(54.dp)
            .graphicsLayer {
                scaleX = itemScale
                scaleY = itemScale
            }
            .clip(tabShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = label,
                colorFilter = ColorFilter.tint(Color(0xFF111111)),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                fontFamily = SfProFontFamily,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = Color(0xFF111111),
                maxLines = 1
            )
        }
    }
}
