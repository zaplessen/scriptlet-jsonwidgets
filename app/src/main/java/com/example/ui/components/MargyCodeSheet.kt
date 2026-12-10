package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.AiAttachment
import com.example.ai.AttachmentKind
import com.example.engine.ScriptExecutionResult
import com.example.engine.WidgetFamily
import com.example.engine.WidgetGridSize
import com.example.mcp.McpServerStatus
import com.example.mcp.ScriptletMcpBridge
import com.example.mcp.ScriptletMcpService
import com.example.mcp.ScriptletSkillGuide
import com.example.ui.theme.LocalScriptletColors
import com.example.ui.theme.SfProFontFamily
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MargyCodeSheet(
    prompt: String,
    attachments: List<AiAttachment>,
    isParsingAttachment: Boolean,
    currentCode: String,
    scriptId: Long,
    selectedFamily: WidgetFamily = WidgetFamily.MEDIUM,
    selectedGridSize: WidgetGridSize = WidgetGridSize.fromFamily(selectedFamily),
    lastExecution: ScriptExecutionResult?,
    onDismiss: () -> Unit,
    onPromptChange: (String) -> Unit,
    onAddUris: (List<Uri>) -> Unit,
    onRemoveAttachment: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ext = LocalScriptletColors.current
    val mcpStatus by ScriptletMcpBridge.status.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        ScriptletMcpService.startForegroundMcp(context)
    }

    val ensureMcpRunning: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            ScriptletMcpService.startForegroundMcp(context)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(5)
    ) { uris ->
        if (uris.isNotEmpty()) onAddUris(uris)
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onAddUris(uris)
    }

    val saveZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(ScriptletSkillGuide.buildSkillZipBytes())
                }
            }.onSuccess {
                Toast.makeText(context, "файл scriptlet-skill.zip сохранён", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "не удалось сохранить zip", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val suggestions = buildList {
        if (lastExecution?.error != null) add("почини ошибку")
        if (currentCode.isNotBlank()) add("доработай виджет и добавь страницы")
        add("сделай расписание по страницам для 4×2")
        add("сделай счётчик с кнопками + и -")
        add("сделай виджет по прикреплённому файлу")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { BottomSheetDefaults.windowInsets.union(WindowInsets.ime) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "margycode mcp",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "подключи этот виджет-сервер и скилл прямо в margycode",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "закрыть"
                    )
                }
            }

            // MCP Server Connection Card (matches MargyCode -> Скиллы и MCP -> Удалённый)
            McpConnectionCard(
                status = mcpStatus,
                onToggleServer = {
                    if (mcpStatus.isRunning) {
                        ScriptletMcpService.stopForegroundMcp(context)
                    } else {
                        ensureMcpRunning()
                    }
                },
                onToggleAuth = { enabled ->
                    ScriptletMcpBridge.setRequireAuth(context, enabled)
                },
                onCopyText = { label, value ->
                    clipboard.setText(AnnotatedString(value))
                    Toast.makeText(context, "$label скопирован", Toast.LENGTH_SHORT).show()
                }
            )

            // Skills export (.zip / SKILL.md) for MargyCode "Скиллы" section
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, ext.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "скилл с инструкцией (SKILL.md)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "необязательно, если подключён mcp, но можно закинуть в раздел «Скиллы» в margycode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = {
                                val skillsDir = File(context.cacheDir, "skills").apply { mkdirs() }
                                val zipFile = File(skillsDir, "scriptlet-skill.zip")
                                zipFile.writeBytes(ScriptletSkillGuide.buildSkillZipBytes())
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    zipFile
                                )
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/zip"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "отправить SKILL.zip в margycode"))
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_skill_zip_button")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("отправить .zip", fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = { saveZipLauncher.launch("scriptlet-skill.zip") },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_skill_zip_button")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("сохранить .zip", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Task & File Context Builder
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_pick_photo_button")
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("фото")
                }

                OutlinedButton(
                    onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_pick_file_button")
                ) {
                    Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("файл (xlsx/docx)")
                }
            }

            if (isParsingAttachment) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        text = "читаем файл…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (attachments.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(attachments, key = { it.id }) { att ->
                        MargyAttachmentChip(
                            attachment = att,
                            onRemove = { onRemoveAttachment(att.id) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = prompt,
                onValueChange = onPromptChange,
                label = { Text("задача для margycode") },
                placeholder = { Text("например: сделай расписание по страницам для 4×2") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_prompt_input")
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(suggestions) { item ->
                    FilterChip(
                        selected = false,
                        onClick = { onPromptChange(item) },
                        label = { Text(item, fontSize = 11.5.sp) }
                    )
                }
            }

            // Primary action: ensure MCP runs in foreground + copy task prompt + launch MargyCode
            Button(
                onClick = {
                    ensureMcpRunning()
                    val fullPrompt = ScriptletSkillGuide.buildMargyCodePrompt(
                        userPrompt = prompt,
                        currentCode = currentCode,
                        widgetFamily = selectedGridSize.toCompatFamily(),
                        gridSize = selectedGridSize,
                        lastExecution = lastExecution,
                        attachments = attachments,
                        hasCurrentScriptId = scriptId
                    )
                    clipboard.setText(AnnotatedString(fullPrompt))

                    val launched = launchMargyCodeIfInstalled(context)
                    val msg = if (launched) {
                        "промпт скопирован — вставь его в margycode"
                    } else {
                        "промпт скопирован, mcp запущен — переключись в margycode"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                },
                enabled = !isParsingAttachment,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("copy_and_open_margycode_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("скопировать задачу и открыть margycode")
            }
        }
    }
}

@Composable
private fun McpConnectionCard(
    status: McpServerStatus,
    onToggleServer: () -> Unit,
    onToggleAuth: (Boolean) -> Unit,
    onCopyText: (String, String) -> Unit
) {
    val ext = LocalScriptletColors.current
    val statusBg = if (status.isRunning) ext.successContainer else MaterialTheme.colorScheme.surfaceVariant
    val statusFg = if (status.isRunning) ext.success else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ext.codeBackground,
        border = BorderStroke(
            1.dp,
            if (status.isRunning) ext.success.copy(alpha = 0.45f) else ext.borderSubtle
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(shape = CircleShape, color = statusBg) {
                    Text(
                        text = if (status.isRunning) "● mcp активен" else "○ mcp выключен",
                        color = statusFg,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = onToggleServer,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("mcp_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (status.isRunning) "остановить" else "включить",
                        fontSize = 12.sp
                    )
                }
            }

            Text(
                text = "в margycode → «Скиллы и MCP» → «+» → «Удалённый»:",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            CopyFieldRow(
                label = "Имя",
                value = "scriptlet",
                onCopy = { onCopyText("имя", "scriptlet") }
            )
            CopyFieldRow(
                label = "URL",
                value = status.endpointUrl,
                testTag = "copy_mcp_url_button",
                onCopy = { onCopyText("URL", status.endpointUrl) }
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "заголовок авторизации",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (status.requireAuth) "требуется Bearer-токен" else "не нужен (доступ только с 127.0.0.1)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = status.requireAuth,
                    onCheckedChange = onToggleAuth
                )
            }

            if (status.requireAuth) {
                val headerLine = "Authorization: Bearer ${status.bearerToken}"
                CopyFieldRow(
                    label = "Заголовки",
                    value = headerLine,
                    onCopy = { onCopyText("заголовок", headerLine) }
                )
            }

            if (status.requestCount > 0) {
                Text(
                    text = "запросов от margycode: ${status.requestCount}" +
                        (status.lastMethod?.let { " • последний: $it" } ?: ""),
                    fontFamily = SfProFontFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun CopyFieldRow(
    label: String,
    value: String,
    testTag: String? = null,
    onCopy: () -> Unit
) {
    val ext = LocalScriptletColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ext.codeGutter)
            .clickable(onClick = onCopy)
            .let { if (testTag != null) it.testTag(testTag) else it }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(64.dp)
        )
        Text(
            text = value,
            fontFamily = SfProFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = Icons.Rounded.ContentCopy,
            contentDescription = "скопировать $label",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun MargyAttachmentChip(
    attachment: AiAttachment,
    onRemove: () -> Unit
) {
    val ext = LocalScriptletColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, ext.borderSubtle)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
        ) {
            if (attachment.kind == AttachmentKind.IMAGE && attachment.bitmap != null) {
                Image(
                    bitmap = attachment.bitmap.asImageBitmap(),
                    contentDescription = attachment.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            } else {
                val badge = when (attachment.kind) {
                    AttachmentKind.XLSX -> "XLSX"
                    AttachmentKind.DOCX -> "DOCX"
                    AttachmentKind.TEXT -> "TXT"
                    AttachmentKind.INLINE_MEDIA -> attachment.displayName.substringAfterLast('.', "FILE").uppercase().take(4)
                    else -> "FILE"
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = badge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = attachment.displayName,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(96.dp)
            )
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "убрать ${attachment.displayName}",
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

private fun launchMargyCodeIfInstalled(context: android.content.Context): Boolean {
    val candidates = listOf(
        "com.margycode.app",
        "com.margycode",
        "com.margy.code",
        "ru.margycode.app"
    )
    for (pkg in candidates) {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val started = runCatching { context.startActivity(intent) }.isSuccess
            if (started) return true
        }
    }
    return false
}
