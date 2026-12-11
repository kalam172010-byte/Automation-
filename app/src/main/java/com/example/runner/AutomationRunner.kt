package com.example.runner

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import com.example.ai.GeminiAutomationEngine
import com.example.model.Automation
import com.example.model.AutomationStep
import com.example.model.RunStatus
import com.example.model.StepActionType
import com.example.model.StepRunLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class PendingDeviceAction(
    val label: String,
    val intent: Intent
)

data class AutomationExecutionResult(
    val status: RunStatus,
    val summaryOutput: String,
    val stepLogs: List<StepRunLog>,
    val durationMs: Long,
    val pendingActions: List<PendingDeviceAction>
)

class AutomationRunner(
    private val appContext: Context,
    private val aiEngine: GeminiAutomationEngine
) {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    suspend fun executeAutomation(
        automation: Automation,
        onStepStarted: (stepIndex: Int, step: AutomationStep) -> Unit,
        onStreamingOutput: (stepIndex: Int, text: String) -> Unit,
        onStepCompleted: (stepIndex: Int, log: StepRunLog) -> Unit
    ): AutomationExecutionResult {
        val startMs = System.currentTimeMillis()
        val completedLogs = mutableListOf<StepRunLog>()
        val pendingActions = mutableListOf<PendingDeviceAction>()
        val chainedContext = StringBuilder()
        var overallFailed = false

        val stepsToRun = automation.steps.ifEmpty {
            listOf(
                AutomationStep(
                    order = 1L,
                    title = "Run AI Workflow",
                    actionType = StepActionType.AI_GENERATE.name,
                    instruction = automation.summary,
                    target = ""
                )
            )
        }

        for ((index, step) in stepsToRun.withIndex()) {
            onStepStarted(index, step)
            try {
                val output = when (step.resolvedActionType()) {
                    StepActionType.AI_GENERATE,
                    StepActionType.CODE_BOILERPLATE,
                    StepActionType.MANAGE_DEPENDENCIES,
                    StepActionType.SUMMARY_REPORT -> {
                        aiEngine.executeAiStep(
                            automation = automation,
                            step = step,
                            previousOutputs = chainedContext.toString()
                        ) { partial ->
                            onStreamingOutput(index, partial)
                        }
                    }

                    StepActionType.HTTP_WEBHOOK -> {
                        executeHttpStep(step)
                    }

                    StepActionType.COPY_CLIPBOARD -> {
                        val contentToCopy = step.target.ifBlank {
                            chainedContext.toString().ifBlank { step.instruction }
                        }.take(8000)
                        copyToClipboard(step.title, contentToCopy)
                        "Copied ${contentToCopy.length} characters to Android clipboard."
                    }

                    StepActionType.OPEN_URL -> {
                        val rawUrl = step.target.trim()
                        if (rawUrl.startsWith("https://") || rawUrl.startsWith("http://")) {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            pendingActions.add(PendingDeviceAction("Open ${Uri.parse(rawUrl).host ?: rawUrl}", intent))
                            "Ready to open URL: $rawUrl (tap Launch Action below)."
                        } else {
                            "No valid http/https URL was provided for this step."
                        }
                    }

                    StepActionType.SET_ALARM -> {
                        val alarmIntent = buildAlarmIntent(step)
                        pendingActions.add(PendingDeviceAction("Set Alarm: ${step.title}", alarmIntent))
                        "Alarm action prepared for ${step.target.ifBlank { "default time" }} (tap Launch Action below)."
                    }

                    StepActionType.DRAFT_EMAIL -> {
                        val emailTarget = step.target.trim().takeIf { it.contains("@") }.orEmpty()
                        val body = chainedContext.toString().ifBlank { step.instruction }.take(2000)
                        val intent = Intent(Intent.ACTION_SENDTO).apply {
                            data = Uri.parse("mailto:$emailTarget")
                            putExtra(Intent.EXTRA_SUBJECT, automation.title)
                            putExtra(Intent.EXTRA_TEXT, body)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        pendingActions.add(PendingDeviceAction("Open Email Draft", intent))
                        "Email draft prepared${if (emailTarget.isNotEmpty()) " for $emailTarget" else ""} (tap Launch Action below)."
                    }
                }

                val log = StepRunLog(
                    stepTitle = step.title,
                    actionType = step.actionType,
                    status = RunStatus.SUCCESS.name,
                    output = output
                )
                completedLogs.add(log)
                chainedContext.appendLine("### ${step.title}\n${output.take(1500)}\n")
                onStepCompleted(index, log)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                overallFailed = true
                val errLog = StepRunLog(
                    stepTitle = step.title,
                    actionType = step.actionType,
                    status = RunStatus.FAILED.name,
                    output = e.localizedMessage ?: "Step execution failed."
                )
                completedLogs.add(errLog)
                onStepCompleted(index, errLog)
            }
        }

        val durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val finalSummary = buildString {
            val succeededCount = completedLogs.count { it.status == RunStatus.SUCCESS.name }
            appendLine("Completed $succeededCount of ${completedLogs.size} steps in ${durationMs / 1000.0}s.")
            completedLogs.lastOrNull()?.let { last ->
                appendLine()
                append(last.output.take(4000))
            }
        }.trim()

        return AutomationExecutionResult(
            status = if (overallFailed) RunStatus.FAILED else RunStatus.SUCCESS,
            summaryOutput = finalSummary,
            stepLogs = completedLogs,
            durationMs = durationMs,
            pendingActions = pendingActions
        )
    }

    private suspend fun executeHttpStep(step: AutomationStep): String = withContext(Dispatchers.IO) {
        val url = step.target.trim()
        if (!url.startsWith("https://")) {
            return@withContext "Skipped live HTTP request: target must be an https:// URL (got '${url.ifEmpty { "empty" }}')."
        }
        val request = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", "AutoFlow-Android/1.0")
            .build()
        httpClient.newCall(request).execute().use { response ->
            val snippet = response.body?.string()?.take(600)?.trim().orEmpty()
            "HTTP ${response.code} ${response.message}\n${snippet.ifEmpty { "(Empty response body)" }}"
        }
    }

    private suspend fun copyToClipboard(label: String, text: String) = withContext(Dispatchers.Main) {
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun buildAlarmIntent(step: AutomationStep): Intent {
        val match = Regex("(\\d{1,2}):(\\d{2})").find(step.target + " " + step.instruction)
        val hour = match?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 23) ?: 8
        val minute = match?.groupValues?.getOrNull(2)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        return Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, step.title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
