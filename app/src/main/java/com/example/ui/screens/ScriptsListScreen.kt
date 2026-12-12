package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.PinnedWidget
import com.example.data.model.WidgetScript
import com.example.engine.WidgetGridSize
import com.example.engine.WidgetSpec
import com.example.ui.components.BackgroundSettingsDialog
import com.example.ui.components.LocalLiquidGlassBackdrop
import com.example.ui.components.MinimalistAppHeader
import com.example.ui.components.MinimalistShowcaseCard
import com.example.ui.components.MinimalistVerticalScrollbar
import com.example.ui.components.liquidGlassBackdropSource
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.theme.DEFAULT_CORNER_SMOOTHING
import com.example.ui.theme.SfProFontFamily
import com.example.ui.theme.SmoothRoundedCornerShape
import com.example.viewmodel.ScriptletViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScriptsListScreen(
    scripts: List<WidgetScript>,
    pinnedWidgets: List<PinnedWidget>,
    cardPreviews: Map<String, WidgetSpec?>,
    loadingPreviewKeys: Set<String> = emptySet(),
    onOpenScript: (Long) -> Unit,
    onCreateNew: () -> Unit,
    onCreateWithAi: () -> Unit,
    onPasteCode: (String) -> Unit,
    onDeleteScript: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var scriptPendingDelete by remember { mutableStateOf<WidgetScript?>(null) }
    var showBackgroundDialog by remember { mutableStateOf(false) }
    var showCreateSheet by remember { mutableStateOf(false) }

    val pinnedCountByScript = remember(pinnedWidgets) {
        pinnedWidgets.groupingBy { it.scriptId }.eachCount()
    }

    val listBackdropState = rememberLiquidGlassBackdropState()
    val shellBackdrop = LocalLiquidGlassBackdrop.current

    LaunchedEffect(listState, listBackdropState, shellBackdrop) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect {
                listBackdropState.notifyScrolled()
                shellBackdrop?.notifyScrolled()
            }
    }

    LaunchedEffect(scripts.size, cardPreviews.size, listBackdropState, shellBackdrop) {
        listBackdropState.notifyScrolled()
        shellBackdrop?.notifyScrolled()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
            .statusBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropSource(listBackdropState)
        ) {
            if (scripts.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp)
                        .padding(top = 72.dp, bottom = 96.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Widgets,
                            contentDescription = null,
                            tint = Color(0xFF8E8E93),
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.empty_scripts_title),
                            fontFamily = SfProFontFamily,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF111111)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.empty_scripts_subtitle),
                            fontFamily = SfProFontFamily,
                            fontSize = 13.5.sp,
                            color = Color(0xFF8E8E93),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = onCreateNew,
                            shape = SmoothRoundedCornerShape(16.dp, DEFAULT_CORNER_SMOOTHING),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF111111),
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_new_script))
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 76.dp,
                            bottom = 124.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(scripts, key = { it.id }) { script ->
                            val previewKey = ScriptletViewModel.scriptPreviewKey(script)
                            val previewSpec = cardPreviews[previewKey]
                            val gridSize = WidgetGridSize.parse(script.defaultSize)
                            val pinnedCount = pinnedCountByScript[script.id] ?: 0
                            var menuExpanded by remember { mutableStateOf(false) }

                            val subtitle = buildString {
                                if (script.description.isNotBlank()) {
                                    append(script.description)
                                }
                                if (pinnedCount > 0) {
                                    if (isNotEmpty()) append(" • ")
                                    append("на экране ($pinnedCount)")
                                }
                            }

                            MinimalistShowcaseCard(
                                title = script.name,
                                description = subtitle,
                                previewSpec = previewSpec,
                                gridSize = gridSize,
                                fallbackPreviewLabel = "предпросмотр\nвиджета",
                                isPreviewLoading = previewSpec == null && previewKey in loadingPreviewKeys,
                                onClick = { onOpenScript(script.id) },
                                onLongClick = { scriptPendingDelete = script },
                                modifier = Modifier.testTag("script_card_${script.id}"),
                                topTrailingSlot = {
                                    Box {
                                        IconButton(
                                            onClick = { menuExpanded = true },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MoreHoriz,
                                                contentDescription = "действия для ${script.name}",
                                                tint = Color(0xFFB4B4BA),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false },
                                            containerColor = Color.White
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("редактировать") },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenScript(script.id)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "удалить",
                                                        color = MaterialTheme.colorScheme.error
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                },
                                                onClick = {
                                                    menuExpanded = false
                                                    scriptPendingDelete = script
                                                }
                                            )
                                        }
                                    }
                                }
                            )
                        }
                    }

                    MinimalistVerticalScrollbar(
                        listState = listState,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(end = 6.dp, top = 74.dp, bottom = 108.dp)
                    )
                }
            }
        }

        MinimalistAppHeader(
            title = "скриптлет",
            headerBackdrop = listBackdropState,
            leadingAction = {
                IconButton(
                    onClick = { showBackgroundDialog = true },
                    modifier = Modifier.testTag("background_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "фоновая работа и разрешения",
                        tint = Color(0xFF52525B),
                        modifier = Modifier.size(20.dp)
                    )
                }
            },
            trailingAction = {
                IconButton(
                    onClick = { showCreateSheet = true },
                    modifier = Modifier.testTag("new_script_fab")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.action_new_script),
                        tint = Color(0xFF111111),
                        modifier = Modifier.size(23.dp)
                    )
                }
            },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 90.dp)
        )
    }

    if (showCreateSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCreateSheet = false },
            sheetState = sheetState,
            containerColor = Color.White,
            shape = SmoothRoundedCornerShape(
                topStart = 28.dp,
                topEnd = 28.dp,
                cornerSmoothing = DEFAULT_CORNER_SMOOTHING
            )
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "новый виджет",
                    fontFamily = SfProFontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF111111),
                    modifier = Modifier.padding(bottom = 4.dp)
                )

                CreateActionRow(
                    icon = Icons.Rounded.Code,
                    title = "пустой скрипт",
                    subtitle = "написать свой код виджета с нуля",
                    onClick = {
                        showCreateSheet = false
                        onCreateNew()
                    }
                )

                CreateActionRow(
                    icon = Icons.Rounded.ContentPaste,
                    title = "вставить из буфера",
                    subtitle = "создать виджет из скопированного js-кода",
                    testTag = "paste_code_button",
                    onClick = {
                        showCreateSheet = false
                        val clipText = clipboard.getText()?.text.orEmpty()
                        if (clipText.isBlank()) {
                            scope.launch {
                                snackbarHostState.showSnackbar("в буфере пусто, сначала скопируй код")
                            }
                        } else {
                            onPasteCode(clipText)
                        }
                    }
                )

                CreateActionRow(
                    icon = Icons.Rounded.Hub,
                    title = "создать в margycode",
                    subtitle = "сгенерировать код виджета по описанию",
                    testTag = "home_ai_button",
                    onClick = {
                        showCreateSheet = false
                        onCreateWithAi()
                    }
                )
            }
        }
    }

    scriptPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { scriptPendingDelete = null },
            containerColor = Color.White,
            shape = SmoothRoundedCornerShape(24.dp, DEFAULT_CORNER_SMOOTHING),
            title = { Text("удалить скрипт?") },
            text = {
                Text("снести «${target.name}» и отвязать его от виджетов на экране?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteScript(target.id)
                        scriptPendingDelete = null
                    }
                ) {
                    Text("удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { scriptPendingDelete = null }) {
                    Text("отмена")
                }
            }
        )
    }

    if (showBackgroundDialog) {
        BackgroundSettingsDialog(
            onDismiss = { showBackgroundDialog = false }
        )
    }
}

@Composable
private fun CreateActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String? = null
) {
    val rowShape = remember { SmoothRoundedCornerShape(18.dp, DEFAULT_CORNER_SMOOTHING) }
    Surface(
        shape = rowShape,
        color = Color(0xFFFAFAFA),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE5E5E5)),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clip(rowShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color(0xFF111111),
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = SfProFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF111111)
                )
                Text(
                    text = subtitle,
                    fontFamily = SfProFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFF8E8E93)
                )
            }
        }
    }
}
