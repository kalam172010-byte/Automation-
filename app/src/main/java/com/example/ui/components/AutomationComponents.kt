package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Http
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.AutomationCategory
import com.example.model.AutomationStep
import com.example.model.BoilerplateFile
import com.example.model.DependencySpec
import com.example.model.LastRunStatus
import com.example.model.RunStatus
import com.example.model.StepActionType
import com.example.model.TriggerType
import com.example.ui.theme.CodeAccentBlue
import com.example.ui.theme.CodeAccentMint
import com.example.ui.theme.CodeSurfaceBg
import com.example.ui.theme.CodeSurfaceBorder
import com.example.ui.theme.CodeTextPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.viewmodel.ExecutionUiState

fun copyTextToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
}

fun stepActionIcon(type: StepActionType): ImageVector = when (type) {
    StepActionType.AI_GENERATE -> Icons.Rounded.AutoAwesome
    StepActionType.CODE_BOILERPLATE -> Icons.Rounded.Code
    StepActionType.MANAGE_DEPENDENCIES -> Icons.Rounded.Extension
    StepActionType.HTTP_WEBHOOK -> Icons.Rounded.Http
    StepActionType.OPEN_URL -> Icons.AutoMirrored.Rounded.OpenInNew
    StepActionType.SET_ALARM -> Icons.Rounded.Alarm
    StepActionType.COPY_CLIPBOARD -> Icons.Rounded.ContentCopy
    StepActionType.DRAFT_EMAIL -> Icons.Rounded.Email
    StepActionType.SUMMARY_REPORT -> Icons.Rounded.Summarize
}

fun triggerIcon(type: TriggerType): ImageVector = when (type) {
    TriggerType.MANUAL -> Icons.Rounded.TouchApp
    TriggerType.VOICE_COMMAND -> Icons.Rounded.Mic
    TriggerType.DAILY_SCHEDULE -> Icons.Rounded.Schedule
    TriggerType.WEBHOOK -> Icons.Rounded.Http
}

@Composable
fun VoiceWaveformOrb(
    isRecording: Boolean,
    isProcessing: Boolean,
    amplitude: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "voice_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isRecording) 1.24f else 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isRecording) 700 else 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val dynamicAmpScale by animateFloatAsState(
        targetValue = if (isRecording) 1f + (amplitude * 0.25f) else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "amp_scale"
    )

    val primaryColor = if (isRecording) {
        MaterialTheme.colorScheme.tertiary
    } else {
        MaterialTheme.colorScheme.primary
    }
    val secondaryColor = if (isRecording) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.secondary
    }

    Box(
        modifier = modifier.size(132.dp),
        contentAlignment = Alignment.Center
    ) {
        // Outer ambient halo
        Box(
            modifier = Modifier
                .size(118.dp)
                .scale(pulseScale * dynamicAmpScale)
                .clip(CircleShape)
                .background(primaryColor.copy(alpha = if (isRecording) 0.22f else 0.12f))
        )
        // Mid ring
        Box(
            modifier = Modifier
                .size(98.dp)
                .scale(dynamicAmpScale)
                .clip(CircleShape)
                .background(primaryColor.copy(alpha = if (isRecording) 0.30f else 0.18f))
        )
        // Main interactive orb
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(primaryColor, secondaryColor)))
                .clickable(enabled = !isProcessing, onClick = onClick)
                .testTag("voice_record_orb_button"),
            contentAlignment = Alignment.Center
        ) {
            if (isProcessing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    color = Color.White,
                    strokeWidth = 3.dp
                )
            } else {
                Icon(
                    imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = if (isRecording) "Stop recording and build automation" else "Start recording voice message",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }
        }
    }
}

@Composable
fun AudioLevelBars(
    amplitude: Float,
    modifier: Modifier = Modifier
) {
    val barMultipliers = listOf(0.45f, 0.78f, 1.0f, 0.85f, 0.6f, 0.92f, 0.5f)
    Row(
        modifier = modifier.height(32.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        barMultipliers.forEachIndexed { idx, factor ->
            val targetFraction = (amplitude * factor + ((idx % 3) * 0.08f)).coerceIn(0.18f, 1f)
            val animatedFraction by animateFloatAsState(
                targetValue = targetFraction,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
                label = "bar_$idx"
            )
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height((30f * animatedFraction).dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.tertiary)
            )
        }
    }
}

@Composable
fun CategoryPill(category: AutomationCategory) {
    val container = when (category) {
        AutomationCategory.DEV_BUILD -> MaterialTheme.colorScheme.primaryContainer
        AutomationCategory.API_WEBHOOK -> MaterialTheme.colorScheme.tertiaryContainer
        AutomationCategory.CONTENT_AI -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val content = when (category) {
        AutomationCategory.DEV_BUILD -> MaterialTheme.colorScheme.onPrimaryContainer
        AutomationCategory.API_WEBHOOK -> MaterialTheme.colorScheme.onTertiaryContainer
        AutomationCategory.CONTENT_AI -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        color = container,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = category.label,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun LastRunBadge(status: LastRunStatus) {
    val (bg, fg, icon) = when (status) {
        LastRunStatus.SUCCESS -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Rounded.CheckCircle
        )
        LastRunStatus.FAILED -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            Icons.Rounded.ErrorOutline
        )
        LastRunStatus.NEVER_RUN -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.AutoAwesome
        )
    }
    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
            Text(text = status.label, style = MaterialTheme.typography.labelMedium, color = fg)
        }
    }
}

@Composable
fun WorkflowStepRow(
    step: AutomationStep,
    isLast: Boolean
) {
    val actionType = step.resolvedActionType()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = stepActionIcon(actionType),
                    contentDescription = actionType.label,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(34.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (isLast) 0.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${step.order}. ${step.title}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = actionType.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (step.instruction.isNotBlank()) {
                Text(
                    text = step.instruction,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (step.target.isNotBlank()) {
                Text(
                    text = "Target: ${step.target}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun BoilerplateCodeCard(
    file: BoilerplateFile,
    onCopied: (String) -> Unit
) {
    val context = LocalContext.current
    var copied by remember(file.fileName) { mutableStateOf(false) }

    Surface(
        color = CodeSurfaceBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, CodeSurfaceBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141E36))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            tint = CodeAccentMint,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = file.fileName,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (file.description.isNotBlank()) {
                        Text(
                            text = file.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = CodeAccentBlue.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = file.language.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = CodeAccentBlue,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
                IconButton(
                    onClick = {
                        copyTextToClipboard(context, file.fileName, file.code)
                        copied = true
                        onCopied("Copied ${file.fileName}")
                    },
                    modifier = Modifier.testTag("copy_code_${file.fileName}")
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = "Copy ${file.fileName}",
                        tint = if (copied) CodeAccentMint else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                Text(
                    text = file.code,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFontFamily
                    ),
                    color = CodeTextPrimary
                )
            }
        }
    }
}

@Composable
fun DependenciesManagerCard(
    dependencies: List<DependencySpec>,
    onCopied: (String) -> Unit
) {
    val context = LocalContext.current

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        imageVector = Icons.Rounded.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Managed Dependencies (${dependencies.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (dependencies.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = {
                            val formatted = dependencies.joinToString("\n") { dep ->
                                when (dep.manager.lowercase()) {
                                    "gradle" -> "implementation(\"${dep.name}:${dep.version}\") // ${dep.purpose}"
                                    "npm", "yarn", "pnpm" -> "\"${dep.name}\": \"^${dep.version}\""
                                    "pip", "python" -> "${dep.name}==${dep.version}"
                                    else -> "${dep.manager}: ${dep.name} (${dep.version}) - ${dep.purpose}"
                                }
                            }
                            copyTextToClipboard(context, "AutoFlow Dependencies", formatted)
                            onCopied("Copied dependency manifest snippet")
                        },
                        modifier = Modifier.testTag("copy_all_dependencies_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy All", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            dependencies.forEachIndexed { index, dep ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = dep.name,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (dep.purpose.isNotBlank()) {
                            Text(
                                text = dep.purpose,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = dep.version,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = dep.manager,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ExecutionConsoleDialog(
    state: ExecutionUiState,
    onDismiss: () -> Unit,
    onLaunchIntent: (Intent) -> Unit,
    onCopied: (String) -> Unit
) {
    if (state is ExecutionUiState.Idle) return
    val context = LocalContext.current

    Dialog(
        onDismissRequest = {
            if (state !is ExecutionUiState.Running) onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (state) {
                                is ExecutionUiState.Running -> "Running Automation"
                                is ExecutionUiState.Completed -> if (state.status == RunStatus.SUCCESS) "Automation Completed" else "Finished with Errors"
                                is ExecutionUiState.Error -> "Execution Error"
                                ExecutionUiState.Idle -> ""
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val subtitle = when (state) {
                            is ExecutionUiState.Running -> state.automationTitle
                            is ExecutionUiState.Completed -> "${state.automationTitle} • ${state.durationMs / 1000.0}s"
                            else -> ""
                        }
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (state !is ExecutionUiState.Running) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_execution_console_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close execution console")
                        }
                    }
                }

                when (state) {
                    is ExecutionUiState.Running -> {
                        val progress = (state.activeStepIndex + 1).toFloat() / state.totalSteps.coerceAtLeast(1)
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(50))
                        )
                        Text(
                            text = "Step ${state.activeStepIndex + 1} of ${state.totalSteps}: ${state.activeStepTitle}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            state.completedLogs.forEach { log ->
                                StepLogCard(log = log)
                            }
                            if (state.streamingPreview.isNotBlank()) {
                                Surface(
                                    color = CodeSurfaceBg,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = state.streamingPreview,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily
                                        ),
                                        color = CodeAccentMint,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(vertical = 8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = "Executing with Gemini AI…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    is ExecutionUiState.Completed -> {
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (state.pendingActions.isNotEmpty()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Device Actions Ready",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        state.pendingActions.forEach { action ->
                                            Button(
                                                onClick = { onLaunchIntent(action.intent) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("launch_device_action_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(action.label)
                                            }
                                        }
                                    }
                                }
                            }

                            state.stepLogs.forEach { log ->
                                StepLogCard(log = log)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    copyTextToClipboard(context, state.automationTitle, state.summaryOutput)
                                    onCopied("Copied execution output")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("copy_run_output_button")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy Output")
                            }
                            Button(
                                onClick = onDismiss,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("done_execution_button")
                            ) {
                                Text("Done")
                            }
                        }
                    }

                    is ExecutionUiState.Error -> {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Close")
                        }
                    }

                    ExecutionUiState.Idle -> Unit
                }
            }
        }
    }
}

@Composable
private fun StepLogCard(log: com.example.model.StepRunLog) {
    val isSuccess = log.status == RunStatus.SUCCESS.name
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    contentDescription = log.status,
                    tint = if (isSuccess) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = log.stepTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = log.output,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
