package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.audio.VoiceRecorder
import com.example.model.AutomationDraft
import com.example.ui.components.AudioLevelBars
import com.example.ui.components.BoilerplateCodeCard
import com.example.ui.components.CategoryPill
import com.example.ui.components.DependenciesManagerCard
import com.example.ui.components.VoiceWaveformOrb
import com.example.ui.components.WorkflowStepRow
import com.example.ui.components.triggerIcon
import com.example.viewmodel.BuilderUiState
import kotlinx.coroutines.delay

private val QUICK_PROMPTS = listOf(
    "Generate Android Retrofit + OkHttp API client boilerplate and Gradle dependencies" to "Android API Scaffold",
    "Build a daily 7:30 AM morning routine: summarize AI tech priorities and set my alarm" to "Morning Routine",
    "Create a Python FastAPI webhook service boilerplate with requirements.txt dependencies" to "FastAPI Microservice",
    "Draft a weekly client status email report and copy the executive summary to clipboard" to "Weekly Report Flow"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceStudioScreen(
    builderState: BuilderUiState,
    isSaving: Boolean,
    onVoiceCaptured: (ByteArray) -> Unit,
    onBuildFromText: (String) -> Unit,
    onSaveDraft: (AutomationDraft) -> Unit,
    onSaveAndRunDraft: (AutomationDraft) -> Unit,
    onResetDraft: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val voiceRecorder = remember(context) { VoiceRecorder(context.applicationContext) }
    var isRecording by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var liveAmplitude by remember { mutableFloatStateOf(0.15f) }
    var textPrompt by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose {
            voiceRecorder.stopAndDiscard()
        }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            elapsedSeconds = 0
            var ticks = 0
            while (isRecording) {
                liveAmplitude = voiceRecorder.readAmplitudeNormalized()
                delay(120L)
                ticks++
                if (ticks % 8 == 0) {
                    elapsedSeconds++
                }
                if (elapsedSeconds >= 90) {
                    isRecording = false
                    voiceRecorder.stopAndReadBytes().fold(
                        onSuccess = onVoiceCaptured,
                        onFailure = { onShowMessage(it.localizedMessage ?: "Recording stopped.") }
                    )
                }
            }
        } else {
            liveAmplitude = 0.15f
        }
    }

    fun startRecordingInternal() {
        voiceRecorder.startRecording().fold(
            onSuccess = {
                isRecording = true
            },
            onFailure = { err ->
                onShowMessage(err.localizedMessage ?: "Unable to access microphone right now.")
            }
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startRecordingInternal()
        } else {
            onShowMessage(context.getString(R.string.record_permission_needed))
        }
    }

    fun handleOrbTapped() {
        if (builderState is BuilderUiState.Building) return
        if (isRecording) {
            isRecording = false
            voiceRecorder.stopAndReadBytes().fold(
                onSuccess = { bytes -> onVoiceCaptured(bytes) },
                onFailure = { err ->
                    onShowMessage(err.localizedMessage ?: "Voice capture was too short. Try again.")
                }
            )
        } else {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPerm) {
                startRecordingInternal()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Voice Message Studio Hero Card
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(50)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Speak Any Language -> Built in Full English",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.studio_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.studio_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        VoiceWaveformOrb(
                            isRecording = isRecording,
                            isProcessing = builderState is BuilderUiState.Building,
                            amplitude = liveAmplitude,
                            onClick = { handleOrbTapped() }
                        )

                        AnimatedVisibility(visible = isRecording) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AudioLevelBars(amplitude = liveAmplitude)
                                val mins = elapsedSeconds / 60
                                val secs = elapsedSeconds % 60
                                Text(
                                    text = String.format("%02d:%02d  •  Tap Stop to Build", mins, secs),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                                OutlinedButton(
                                    onClick = {
                                        isRecording = false
                                        voiceRecorder.stopAndDiscard()
                                    },
                                    modifier = Modifier.testTag("cancel_recording_button")
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cancel")
                                }
                            }
                        }

                        if (!isRecording) {
                            Text(
                                text = when (builderState) {
                                    is BuilderUiState.Building -> builderState.sourceLabel
                                    else -> stringResource(R.string.record_tap_to_speak)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = if (builderState is BuilderUiState.Building) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            // Text Prompt & Quick Templates Card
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
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Or Type Your Automation",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedTextField(
                            value = textPrompt,
                            onValueChange = { textPrompt = it },
                            placeholder = { Text(stringResource(R.string.prompt_hint)) },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("automation_prompt_input")
                        )
                        Button(
                            onClick = {
                                onBuildFromText(textPrompt)
                            },
                            enabled = textPrompt.isNotBlank() && builderState !is BuilderUiState.Building && !isRecording,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("build_automation_button")
                        ) {
                            Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.build_automation))
                        }

                        Text(
                            text = "Quick Starters",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            QUICK_PROMPTS.forEachIndexed { idx, (prompt, label) ->
                                AssistChip(
                                    onClick = {
                                        textPrompt = prompt
                                        onBuildFromText(prompt)
                                    },
                                    enabled = builderState !is BuilderUiState.Building && !isRecording,
                                    label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("starter_chip_$idx")
                                )
                            }
                        }
                    }
                }
            }

            // Error Banner if AI Build Failed
            if (builderState is BuilderUiState.Error) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Could Not Build Automation",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = builderState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            FilledTonalButton(onClick = onResetDraft) {
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }

            // Generated Draft Preview (Workflow + Boilerplate Code + Managed Dependencies)
            if (builderState is BuilderUiState.DraftReady) {
                val draft = builderState.draft
                item {
                    DraftBlueprintCard(
                        draft = draft,
                        isSaving = isSaving,
                        onSave = { onSaveDraft(draft) },
                        onSaveAndRun = { onSaveAndRunDraft(draft) },
                        onDiscard = onResetDraft,
                        onCopied = onShowMessage
                    )
                }
            }
        }
    }
}

@Composable
private fun DraftBlueprintCard(
    draft: AutomationDraft,
    isSaving: Boolean,
    onSave: () -> Unit,
    onSaveAndRun: () -> Unit,
    onDiscard: () -> Unit,
    onCopied: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("draft_blueprint_card")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Automation Blueprint Ready",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                CategoryPill(draft.category)
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = draft.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = draft.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (draft.voiceTranscript.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Understood Request (English)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "\"${draft.voiceTranscript}\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Trigger strip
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
                    imageVector = triggerIcon(draft.triggerType),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "${draft.triggerType.label}: ${draft.triggerDetail}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Steps Pipeline
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Workflow Steps (${draft.steps.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                draft.steps.forEachIndexed { idx, step ->
                    WorkflowStepRow(step = step, isLast = idx == draft.steps.lastIndex)
                }
            }

            // Boilerplate Code Files
            if (draft.boilerplateFiles.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Generated Boilerplate Code (${draft.boilerplateFiles.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    draft.boilerplateFiles.forEach { file ->
                        BoilerplateCodeCard(file = file, onCopied = onCopied)
                    }
                }
            }

            // Dependencies
            if (draft.dependencies.isNotEmpty()) {
                DependenciesManagerCard(
                    dependencies = draft.dependencies,
                    onCopied = onCopied
                )
            }

            // Primary Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onSave,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("save_draft_button")
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save")
                }
                Button(
                    onClick = onSaveAndRun,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(50.dp)
                        .testTag("save_and_run_draft_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onSecondary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save & Run")
                    }
                }
            }

            OutlinedButton(
                onClick = onDiscard,
                enabled = !isSaving,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("discard_draft_button")
            ) {
                Text("Discard & Record New")
            }
        }
    }
}
