package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.audio.VoiceRecorder
import com.example.model.Automation
import com.example.ui.components.BoilerplateCodeCard
import com.example.ui.components.CategoryPill
import com.example.ui.components.DependenciesManagerCard
import com.example.ui.components.LastRunBadge
import com.example.ui.components.WorkflowStepRow
import com.example.ui.components.triggerIcon

@Composable
fun AutomationDetailScreen(
    automation: Automation,
    isRefining: Boolean,
    onBack: () -> Unit,
    onRun: (Automation) -> Unit,
    onToggleActive: (Automation) -> Unit,
    onRefine: (Automation, String, ByteArray?) -> Unit,
    onDelete: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val recorder = remember(context) { VoiceRecorder(context.applicationContext) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var refineInput by remember { mutableStateOf("") }
    var isRecordingRefine by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { recorder.stopAndDiscard() }
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            recorder.startRecording().fold(
                onSuccess = { isRecordingRefine = true },
                onFailure = { onShowMessage(it.localizedMessage ?: "Microphone unavailable.") }
            )
        } else {
            onShowMessage("Microphone permission is needed for voice updates.")
        }
    }

    fun toggleVoiceRefine() {
        if (isRecordingRefine) {
            isRecordingRefine = false
            recorder.stopAndReadBytes().fold(
                onSuccess = { bytes -> onRefine(automation, refineInput, bytes) },
                onFailure = { onShowMessage(it.localizedMessage ?: "Voice update was too short.") }
            )
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                recorder.startRecording().fold(
                    onSuccess = { isRecordingRefine = true },
                    onFailure = { onShowMessage(it.localizedMessage ?: "Microphone unavailable.") }
                )
            } else {
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Automation?") },
            text = { Text("\"${automation.title}\" will be permanently removed from your cloud workflows.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDelete(automation.id)
                    },
                    modifier = Modifier.testTag("confirm_delete_automation_button")
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Action Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("detail_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to automations"
                            )
                        }
                        Text(
                            text = "Workflow Details",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = automation.active,
                            onCheckedChange = { onToggleActive(automation) },
                            modifier = Modifier.testTag("detail_active_switch")
                        )
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            modifier = Modifier.testTag("detail_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete automation",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // Summary Header Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CategoryPill(automation.resolvedCategory())
                            LastRunBadge(automation.resolvedLastRunStatus())
                        }
                        Text(
                            text = automation.title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = automation.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(12.dp)
                        ) {
                            Icon(
                                imageVector = triggerIcon(automation.resolvedTriggerType()),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "${automation.resolvedTriggerType().label} • ${automation.triggerDetail.ifBlank { "Manual trigger" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Button(
                            onClick = { onRun(automation) },
                            enabled = automation.active,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("detail_run_automation_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Run Automation Now (${automation.runCount} runs)",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            // Segmented Tabs: Steps | Code | Dependencies
            item {
                val tabs = listOf(
                    "Steps (${automation.steps.size})",
                    "Code (${automation.boilerplateFiles.size})",
                    "Deps (${automation.dependencies.size})"
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    tabs.forEachIndexed { idx, label ->
                        SegmentedButton(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = tabs.size),
                            modifier = Modifier.testTag("detail_tab_$idx")
                        ) {
                            Text(label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // Active Tab Content
            when (selectedTab) {
                0 -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                automation.steps.forEachIndexed { idx, step ->
                                    WorkflowStepRow(step = step, isLast = idx == automation.steps.lastIndex)
                                }
                            }
                        }
                    }
                }

                1 -> {
                    if (automation.boilerplateFiles.isEmpty()) {
                        item {
                            Text(
                                text = "No boilerplate files yet. Ask AI below to generate starter code for this automation.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        items(automation.boilerplateFiles.size) { idx ->
                            BoilerplateCodeCard(
                                file = automation.boilerplateFiles[idx],
                                onCopied = onShowMessage
                            )
                        }
                    }
                }

                2 -> {
                    item {
                        DependenciesManagerCard(
                            dependencies = automation.dependencies,
                            onCopied = onShowMessage
                        )
                    }
                }
            }

            // AI Voice / Text Refine Card (Add dependencies, code files, or steps)
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Update with Voice or Text",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Add new steps, generate extra boilerplate files, or update package dependencies using Gemini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = refineInput,
                                onValueChange = { refineInput = it },
                                placeholder = { Text("e.g., Add Hilt dependency & repository boilerplate") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("refine_automation_input")
                            )
                            FilledTonalIconButton(
                                onClick = { toggleVoiceRefine() },
                                enabled = !isRefining,
                                colors = if (isRecordingRefine) {
                                    IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.tertiary,
                                        contentColor = MaterialTheme.colorScheme.onTertiary
                                    )
                                } else {
                                    IconButtonDefaults.filledTonalIconButtonColors()
                                },
                                modifier = Modifier
                                    .size(52.dp)
                                    .testTag("refine_voice_button")
                            ) {
                                Icon(
                                    imageVector = if (isRecordingRefine) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                    contentDescription = if (isRecordingRefine) "Stop voice update" else "Speak update"
                                )
                            }
                        }
                        Button(
                            onClick = {
                                val text = refineInput
                                refineInput = ""
                                onRefine(automation, text, null)
                            },
                            enabled = refineInput.isNotBlank() && !isRefining && !isRecordingRefine,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("apply_refine_button")
                        ) {
                            if (isRefining) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Updating with Gemini…")
                            } else {
                                Text("Update Workflow & Dependencies")
                            }
                        }
                    }
                }
            }
        }
    }
}
