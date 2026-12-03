package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Tune
import com.example.data.ai.AiApiProtocol
import com.example.data.ai.AiEngineConfigState
import com.example.data.ai.AiProviderConfigStore
import com.example.data.ai.AiProviderProfile
import com.example.data.ai.BUILTIN_AI_PROVIDER_PRESETS
import com.example.data.ai.FAST_ROUTE_BUILTIN_SENTINEL
import com.example.data.ai.OpenAiCompatibleClient
import com.example.ui.theme.LocalMoWuColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Compact 1-row AI engine status bar & quick switcher used at the top of ImportScreen.
 */
@Composable
fun CompactAiEngineBar(
    config: AiEngineConfigState,
    onSelectProfileId: (String?) -> Unit,
    onSelectModel: (String, String) -> Unit,
    onManageClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showQuickSwitch by remember { mutableStateOf(false) }

    if (showQuickSwitch) {
        QuickEngineSwitcherDialog(
            config = config,
            onDismiss = { showQuickSwitch = false },
            onSelectProfileId = { id ->
                onSelectProfileId(id)
                showQuickSwitch = false
            },
            onSelectModel = onSelectModel,
            onManageFull = {
                showQuickSwitch = false
                onManageClick()
            }
        )
    }

    PaperCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("import_ai_engine_bar"),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = { showQuickSwitch = true }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = "当前 AI 分析引擎",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "当前分析引擎",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = config.activeEngineLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = { showQuickSwitch = true },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("quick_switch_ai_engine_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.SwapHoriz,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("切换")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickEngineSwitcherDialog(
    config: AiEngineConfigState,
    onDismiss: () -> Unit,
    onSelectProfileId: (String?) -> Unit,
    onSelectModel: (String, String) -> Unit,
    onManageFull: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("切换结构化 AI 引擎") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PaperCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onSelectProfileId(null) },
                    borderColor = if (config.activeProfileId == null) {
                        MaterialTheme.colorScheme.primary
                    } else LocalMoWuColors.current.hairlineBorder
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RadioButton(
                            selected = config.activeProfileId == null,
                            onClick = { onSelectProfileId(null) }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("内置墨悟引擎 · Gemini", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "免配置开箱即用，支持文本与多模态截图识图",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                config.profiles.forEach { profile ->
                    val isSelected = config.activeProfileId == profile.id
                    PaperCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSelectProfileId(profile.id) },
                        borderColor = if (isSelected) MaterialTheme.colorScheme.primary else LocalMoWuColors.current.hairlineBorder
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { onSelectProfileId(profile.id) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(profile.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "模型：${profile.modelId}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                            if (profile.availableModels.size > 1) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    profile.availableModels.take(8).forEach { m ->
                                        FilterChip(
                                            selected = profile.modelId == m,
                                            onClick = {
                                                onSelectModel(profile.id, m)
                                                onSelectProfileId(profile.id)
                                            },
                                            label = { Text(m, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (config.profiles.isEmpty()) {
                    Text(
                        text = "还没有自定义 API 配置，可点击下方按钮添加 DeepSeek、OpenAI 或中转站 API。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onManageFull) {
                Text("管理 / 导入 API 配置")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}

/**
 * Full CC-Switch style AI Engine & Custom API Manager displayed in ProfileScreen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiEngineSwitcherPanel(
    config: AiEngineConfigState,
    onSelectProfileId: (String?) -> Unit,
    onUpsertProfile: (AiProviderProfile) -> Unit,
    onImportProfiles: (List<AiProviderProfile>) -> Unit,
    onSelectModel: (String, String, List<String>?) -> Unit,
    onUpdateFastRouting: (String?, String) -> Unit = { _, _ -> },
    onDeleteProfile: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var editingProfile by remember { mutableStateOf<AiProviderProfile?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showJsonImportDialog by remember { mutableStateOf(false) }
    var testingProfileId by remember { mutableStateOf<String?>(null) }
    var showFastRoutingSection by remember { mutableStateOf(false) }
    var draftFastModelOverride by remember(config.fastModelOverride) { mutableStateOf(config.fastModelOverride) }

    if (showCreateDialog || editingProfile != null) {
        AiProviderEditorDialog(
            initial = editingProfile,
            onDismiss = {
                showCreateDialog = false
                editingProfile = null
            },
            onSave = { saved ->
                onUpsertProfile(saved)
                showCreateDialog = false
                editingProfile = null
                onShowMessage("已保存并切换至「${saved.name} · ${saved.modelId}」")
            }
        )
    }

    if (showJsonImportDialog) {
        JsonConfigImportDialog(
            onDismiss = { showJsonImportDialog = false },
            onImported = { profiles ->
                onImportProfiles(profiles)
                showJsonImportDialog = false
                onShowMessage("已成功导入 ${profiles.size} 个 API 配置并切换生效")
            }
        )
    }

    PaperCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_engine_switcher_panel")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Key,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "自定义 AI 引擎与 API 切换",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "当前生效：${config.activeEngineLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            Text(
                text = "支持像 CC-Switch 一样接入 OpenAI 兼容、Anthropic Claude 原生与 Gemini 原生三协议 API，并可按「深度提炼 vs 追问出题」分流模型；密钥仅经系统密钥库加密存本机。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 1. Built-in Zero-Config Engine Option
            val isBuiltinActive = config.activeProfileId == null
            PaperCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("engine_option_builtin"),
                containerColor = if (isBuiltinActive) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                borderColor = if (isBuiltinActive) MaterialTheme.colorScheme.primary else LocalMoWuColors.current.hairlineBorder,
                onClick = {
                    onSelectProfileId(null)
                    onShowMessage("已切回内置墨悟引擎（Gemini · 免配置）")
                }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RadioButton(
                        selected = isBuiltinActive,
                        onClick = {
                            onSelectProfileId(null)
                            onShowMessage("已切回内置墨悟引擎（Gemini · 免配置）")
                        }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("内置墨悟引擎", style = MaterialTheme.typography.titleSmall)
                            VermilionSealBadge(
                                text = "默认免配",
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Text(
                            text = "Gemini 多模态结构化引擎 · 支持文本、链接、截图与费曼批改",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 2. User-configured Custom API Profiles
            config.profiles.forEach { profile ->
                val isSelected = config.activeProfileId == profile.id
                val isTesting = testingProfileId == profile.id
                PaperCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("engine_option_${profile.id}"),
                    containerColor = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    borderColor = if (isSelected) MaterialTheme.colorScheme.primary else LocalMoWuColors.current.hairlineBorder,
                    onClick = {
                        onSelectProfileId(profile.id)
                        onShowMessage("已切换引擎：${profile.name} · ${profile.modelId}")
                    }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    onSelectProfileId(profile.id)
                                    onShowMessage("已切换引擎：${profile.name} · ${profile.modelId}")
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = profile.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    VermilionSealBadge(
                                        text = profile.protocol.shortBadge,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    if (profile.supportsVision) {
                                        VermilionSealBadge(
                                            text = "识图",
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                }
                                Text(
                                    text = "${profile.baseUrl.removePrefix("https://")} · Key: ${profile.maskedKey}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { editingProfile = profile },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "编辑渠道",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    onDeleteProfile(profile.id)
                                    onShowMessage("已删除渠道「${profile.name}」")
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "删除渠道",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Quick Model Chips for this provider
                        if (profile.availableModels.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                profile.availableModels.take(10).forEach { model ->
                                    FilterChip(
                                        selected = profile.modelId == model,
                                        onClick = {
                                            onSelectModel(profile.id, model, null)
                                            onSelectProfileId(profile.id)
                                            onShowMessage("已选定模型：$model")
                                        },
                                        label = { Text(model, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                enabled = !isTesting,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                onClick = {
                                    testingProfileId = profile.id
                                    scope.launch {
                                        val res = OpenAiCompatibleClient.testConnection(profile)
                                        testingProfileId = null
                                        res.fold(
                                            onSuccess = { onShowMessage(it) },
                                            onFailure = { onShowMessage(it.localizedMessage ?: "连接测试失败") }
                                        )
                                    }
                                }
                            ) {
                                if (isTesting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("测速中…")
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("测试连通")
                                }
                            }

                            TextButton(
                                enabled = !isTesting,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                onClick = {
                                    testingProfileId = profile.id
                                    scope.launch {
                                        val res = OpenAiCompatibleClient.fetchAvailableModels(
                                            rawBaseUrl = profile.baseUrl,
                                            apiKey = profile.apiKey,
                                            protocol = profile.protocol
                                        )
                                        testingProfileId = null
                                        res.fold(
                                            onSuccess = { fetched ->
                                                val nextModel = if (profile.modelId in fetched) profile.modelId else fetched.first()
                                                onSelectModel(profile.id, nextModel, fetched)
                                                onShowMessage("已拉取 ${fetched.size} 个可用模型")
                                            },
                                            onFailure = { onShowMessage(it.localizedMessage ?: "拉取模型失败") }
                                        )
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("刷新模型列表")
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)

            // Per-Task Model Routing (Deep Distillation vs Fast Socratic & Quiz)
            PaperCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fast_routing_card"),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                onClick = { showFastRoutingSection = !showFastRoutingSection }
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "按场景分流模型（追问 / 出题）",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = config.fastEngineLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Icon(
                            imageVector = if (showFastRoutingSection) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = "展开场景分流配置",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (showFastRoutingSection) {
                        Text(
                            text = "可将深度对话提炼与费曼评定留在强推理模型（如 R1 / Claude），而将高频追问对练与随堂出题分流至轻量快模型以兼顾速度与费用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = config.fastProfileId == null,
                                onClick = {
                                    onUpdateFastRouting(null, draftFastModelOverride)
                                    onShowMessage("轻量任务已设为跟随主引擎")
                                },
                                label = { Text("跟随主引擎") }
                            )
                            FilterChip(
                                selected = config.fastProfileId == FAST_ROUTE_BUILTIN_SENTINEL,
                                onClick = {
                                    draftFastModelOverride = ""
                                    onUpdateFastRouting(FAST_ROUTE_BUILTIN_SENTINEL, "")
                                    onShowMessage("追问与出题已分流至内置免配 Gemini")
                                },
                                label = { Text("内置免配 Gemini") }
                            )
                            config.profiles.forEach { p ->
                                FilterChip(
                                    selected = config.fastProfileId == p.id,
                                    onClick = {
                                        onUpdateFastRouting(p.id, "")
                                        draftFastModelOverride = ""
                                        onShowMessage("追问与出题已分流至「${p.name}」")
                                    },
                                    label = { Text("${p.name} · ${p.modelId.take(14)}", maxLines = 1) }
                                )
                            }
                        }

                        if (config.fastProfileId != FAST_ROUTE_BUILTIN_SENTINEL) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = draftFastModelOverride,
                                    onValueChange = { draftFastModelOverride = it },
                                    label = { Text("轻量模型 ID 覆盖（选填）") },
                                    placeholder = { Text("如 deepseek-chat / gpt-4o-mini") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                FilledTonalButton(
                                    onClick = {
                                        onUpdateFastRouting(config.fastProfileId, draftFastModelOverride.trim())
                                        onShowMessage(
                                            if (draftFastModelOverride.isBlank()) "已清除轻量模型覆盖"
                                            else "追问与出题将优先使用模型：${draftFastModelOverride.trim()}"
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
                                ) {
                                    Text("应用")
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)

            // Action Buttons: Add API + Import JSON + Copy Template
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("add_custom_api_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("新增 API", maxLines = 1)
                }

                OutlinedButton(
                    onClick = { showJsonImportDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_api_json_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("导入 JSON", maxLines = 1)
                }
            }

            TextButton(
                onClick = {
                    val template = AiProviderConfigStore.exportSanitizedJson(config.profiles)
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("mowu_ai_providers_template", template))
                    onShowMessage("已复制脱敏配置模板 JSON（不含真实密钥），可供备份或修改后导入")
                },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("复制 CC-Switch 兼容配置模板 JSON（脱敏）")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiProviderEditorDialog(
    initial: AiProviderProfile?,
    onDismiss: () -> Unit,
    onSave: (AiProviderProfile) -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initial?.name ?: BUILTIN_AI_PROVIDER_PRESETS.first().name) }
    var protocol by remember { mutableStateOf(initial?.protocol ?: BUILTIN_AI_PROVIDER_PRESETS.first().protocol) }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: BUILTIN_AI_PROVIDER_PRESETS.first().baseUrl) }
    var apiKey by remember { mutableStateOf(initial?.apiKey ?: "") }
    var showKey by remember { mutableStateOf(false) }
    var modelId by remember { mutableStateOf(initial?.modelId ?: BUILTIN_AI_PROVIDER_PRESETS.first().defaultModel) }
    var models by remember {
        mutableStateOf(
            initial?.availableModels?.ifEmpty { listOf(initial.modelId) }
                ?: BUILTIN_AI_PROVIDER_PRESETS.first().suggestedModels
        )
    }
    var supportsVision by remember { mutableStateOf(initial?.supportsVision ?: false) }

    var statusText by remember { mutableStateOf<String?>(null) }
    var isErrorStatus by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增自定义 AI 渠道" else "编辑 AI 渠道") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (initial == null) {
                    Text(
                        text = "快捷预设（支持 OpenAI / Claude / Gemini 原生协议）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BUILTIN_AI_PROVIDER_PRESETS.forEach { preset ->
                            FilterChip(
                                selected = baseUrl == preset.baseUrl && name == preset.name,
                                onClick = {
                                    name = preset.name
                                    protocol = preset.protocol
                                    baseUrl = preset.baseUrl
                                    modelId = preset.defaultModel
                                    models = preset.suggestedModels
                                    supportsVision = preset.supportsVision
                                    statusText = null
                                },
                                label = { Text(preset.name) }
                            )
                        }
                    }
                }

                Text(
                    text = "接口协议",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AiApiProtocol.entries.forEach { proto ->
                        FilterChip(
                            selected = protocol == proto,
                            onClick = { protocol = proto },
                            label = { Text(proto.label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("渠道名称") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("api_profile_name_input")
                )

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        statusText = null
                    },
                    label = { Text("Base URL（须以 https:// 开头）") },
                    placeholder = { Text("https://api.deepseek.com/v1") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("api_profile_url_input")
                )

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        statusText = null
                    },
                    label = { Text("API Key（仅加密存本机）") },
                    placeholder = { Text("sk-…") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showKey) "隐藏密钥" else "显示密钥"
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("api_profile_key_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = { Text("模型 ID") },
                        placeholder = { Text("deepseek-chat / gpt-4o-mini") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("api_profile_model_input")
                    )
                    FilledTonalButton(
                        enabled = !isBusy,
                        onClick = {
                            isBusy = true
                            statusText = null
                            scope.launch {
                                val res = OpenAiCompatibleClient.fetchAvailableModels(
                                    rawBaseUrl = baseUrl,
                                    apiKey = apiKey,
                                    protocol = protocol
                                )
                                isBusy = false
                                res.fold(
                                    onSuccess = { fetched ->
                                        models = fetched
                                        if (modelId.isBlank() || modelId !in fetched) {
                                            modelId = fetched.first()
                                        }
                                        isErrorStatus = false
                                        statusText = "已从接口拉取 ${fetched.size} 个模型，点击下方标签即可选用"
                                    },
                                    onFailure = { err ->
                                        isErrorStatus = true
                                        statusText = err.localizedMessage ?: "拉取模型失败"
                                    }
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp),
                        modifier = Modifier.testTag("fetch_remote_models_button")
                    ) {
                        Text("拉取模型", maxLines = 1)
                    }
                }

                if (models.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        models.take(12).forEach { m ->
                            FilterChip(
                                selected = modelId == m,
                                onClick = { modelId = m },
                                label = { Text(m, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("支持截图多模态识图", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "关闭时，聊天截图仍自动由内置多模态引擎识别",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = supportsVision, onCheckedChange = { supportsVision = it })
                }

                OutlinedButton(
                    enabled = !isBusy,
                    onClick = {
                        val urlErr = OpenAiCompatibleClient.validateBaseUrl(baseUrl)
                        if (urlErr != null) {
                            isErrorStatus = true
                            statusText = urlErr
                            return@OutlinedButton
                        }
                        isBusy = true
                        statusText = "正在测试模型连通性…"
                        isErrorStatus = false
                        val candidate = AiProviderProfile(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            name = name.ifBlank { "自定义渠道" },
                            baseUrl = OpenAiCompatibleClient.normalizeBaseUrl(baseUrl),
                            apiKey = apiKey.trim(),
                            modelId = modelId.trim(),
                            availableModels = models,
                            supportsVision = supportsVision,
                            protocol = protocol
                        )
                        scope.launch {
                            val res = OpenAiCompatibleClient.testConnection(candidate)
                            isBusy = false
                            res.fold(
                                onSuccess = { msg ->
                                    isErrorStatus = false
                                    statusText = msg
                                },
                                onFailure = { err ->
                                    isErrorStatus = true
                                    statusText = err.localizedMessage ?: "连接失败"
                                }
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("测试接口连通性")
                }

                if (!statusText.isNullOrBlank()) {
                    Text(
                        text = statusText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isErrorStatus) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isBusy,
                onClick = {
                    val urlErr = OpenAiCompatibleClient.validateBaseUrl(baseUrl)
                    if (urlErr != null) {
                        isErrorStatus = true
                        statusText = urlErr
                        return@Button
                    }
                    if (apiKey.trim().isBlank()) {
                        isErrorStatus = true
                        statusText = "请填写 API Key。"
                        return@Button
                    }
                    if (modelId.trim().isBlank()) {
                        isErrorStatus = true
                        statusText = "请填写或选择模型 ID。"
                        return@Button
                    }
                    onSave(
                        AiProviderProfile(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            name = name.trim().ifBlank { "自定义 API" },
                            baseUrl = OpenAiCompatibleClient.normalizeBaseUrl(baseUrl),
                            apiKey = apiKey.trim(),
                            modelId = modelId.trim(),
                            availableModels = (listOf(modelId.trim()) + models).distinct(),
                            supportsVision = supportsVision,
                            protocol = protocol
                        )
                    )
                },
                modifier = Modifier.testTag("save_api_profile_button")
            ) {
                Text("保存并启用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
private fun JsonConfigImportDialog(
    onDismiss: () -> Unit,
    onImported: (List<AiProviderProfile>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rawJson by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val jsonFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val content = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                            it.readText().take(200_000)
                        }.orEmpty()
                    }.getOrDefault("")
                }
                if (content.isNotBlank()) {
                    rawJson = content
                    errorMsg = null
                } else {
                    errorMsg = "无法读取所选 JSON 文件。"
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入 JSON 配置（CC-Switch 兼容）") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "支持单渠道对象、providers 数组或 CC-Switch env 格式 JSON，所有密钥仅经本机密钥库加密存储。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(
                    onClick = { jsonFilePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("从手机选择 JSON 配置文件")
                }

                OutlinedTextField(
                    value = rawJson,
                    onValueChange = {
                        rawJson = it
                        errorMsg = null
                    },
                    label = { Text("或直接粘贴 JSON 配置") },
                    placeholder = {
                        Text(
                            """{"name":"DeepSeek","baseUrl":"https://api.deepseek.com/v1","apiKey":"sk-...","model":"deepseek-chat"}"""
                        )
                    },
                    minLines = 6,
                    maxLines = 10,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_api_json_input")
                )

                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val res = AiProviderConfigStore.parseImportedJson(rawJson)
                    res.fold(
                        onSuccess = { list -> onImported(list) },
                        onFailure = { err -> errorMsg = err.localizedMessage ?: "解析失败" }
                    )
                },
                modifier = Modifier.testTag("confirm_import_api_json_button")
            ) {
                Text("解析并导入")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
