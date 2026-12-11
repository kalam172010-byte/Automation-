package com.example.ai

import android.util.Log
import com.example.model.Automation
import com.example.model.AutomationCategory
import com.example.model.AutomationDraft
import com.example.model.AutomationStep
import com.example.model.BoilerplateFile
import com.example.model.DependencySpec
import com.example.model.StepActionType
import com.example.model.TriggerType
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiAutomationEngine"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_INLINE_AUDIO_BYTES = 18 * 1024 * 1024

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class GeminiAutomationEngine {

    private val automationResponseSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short, clear English automation title (max 80 chars)"),
            "summary" to Schema.string(description = "Friendly 1-2 sentence English explanation of what this automation does"),
            "voiceTranscript" to Schema.string(description = "Accurate English transcript or clean English translation of the user's voice or text request"),
            "category" to Schema.enumeration(
                values = AutomationCategory.entries.map { it.name },
                description = "Workflow category"
            ),
            "triggerType" to Schema.enumeration(
                values = TriggerType.entries.map { it.name },
                description = "How this automation is triggered"
            ),
            "triggerDetail" to Schema.string(description = "Short human-readable trigger description, e.g. 'On-demand tap or voice command' or 'Daily at 8:00 AM'"),
            "steps" to Schema.array(
                description = "Ordered list of 2 to 6 concrete executable workflow steps",
                items = Schema.obj(
                    properties = mapOf(
                        "order" to Schema.integer(description = "1-based step index"),
                        "title" to Schema.string(description = "Concise step title in English"),
                        "actionType" to Schema.enumeration(
                            values = StepActionType.entries.map { it.name },
                            description = "Executable step action type"
                        ),
                        "instruction" to Schema.string(description = "Detailed English prompt or action instructions to execute"),
                        "target" to Schema.string(description = "Optional target URL, email address, time (HH:MM), or package target; empty string if not applicable")
                    )
                )
            ),
            "boilerplateFiles" to Schema.array(
                description = "1 to 3 practical, clean, ready-to-use boilerplate code files relevant to this automation (e.g., Kotlin/Compose, Gradle build script, Python script, Node.js, or automation script)",
                items = Schema.obj(
                    properties = mapOf(
                        "fileName" to Schema.string(description = "Filename with extension, e.g. WorkflowWorker.kt or build.gradle.kts"),
                        "language" to Schema.string(description = "Programming language, e.g. kotlin, gradle, python, typescript, json"),
                        "description" to Schema.string(description = "One-line purpose of this boilerplate file"),
                        "code" to Schema.string(description = "Clean, compilable boilerplate code snippet")
                    )
                )
            ),
            "dependencies" to Schema.array(
                description = "2 to 8 managed library dependencies with pinned stable versions for this automation or project",
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(description = "Package artifact name, e.g. com.squareup.okhttp3:okhttp or fastapi"),
                        "version" to Schema.string(description = "Recommended stable version, e.g. 4.12.0"),
                        "manager" to Schema.string(description = "Package manager, e.g. Gradle, npm, pip, Maven"),
                        "purpose" to Schema.string(description = "Short explanation of why this dependency is needed")
                    )
                )
            )
        )
    )

    private val builderSystemInstruction = content {
        text(
            """
            You are AutoFlow Architect, an expert Android & Automation Systems Engineer.
            Your job is to listen to a user's voice message or read their text request — even if spoken in Tamil, Tanglish, Hindi, or any other language — and turn it into a complete, user-friendly, FULL ENGLISH executable automation workflow.
            
            Rules:
            1. Every single output field (title, summary, voiceTranscript, steps, boilerplateFiles, dependencies) MUST be in clear, natural, user-friendly English.
            2. If the user speaks in Tamil or another language, accurately translate their intent into clear English in `voiceTranscript` and build the entire automation in English.
            3. Always include practical, actionable steps using the provided `actionType` values:
               - Use `CODE_BOILERPLATE` and `MANAGE_DEPENDENCIES` whenever code generation, app scaffolding, or dependency management is relevant.
               - Use `AI_GENERATE` and `SUMMARY_REPORT` for intelligent processing, drafting, analyzing, or summarizing.
               - Use `HTTP_WEBHOOK` only when an external HTTPS endpoint is mentioned or helpful (use real public example URLs only if explicitly asked, otherwise prefer AI/code steps).
               - Use `SET_ALARM` (target like "07:30"), `OPEN_URL` (target like "https://..."), `DRAFT_EMAIL` (target email), or `COPY_CLIPBOARD` for Android device actions.
            4. Always generate at least 1 clean, ready-to-use boilerplate code file and at least 2 real, well-known library dependencies with versions so the user immediately gets usable code & dependency management for every automation.
            5. Keep boilerplate code concise (under 60 lines per file), clean, and production-structured.
            """.trimIndent()
        )
    }

    private fun builderConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = automationResponseSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryBuilderModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = builderConfig(ThinkingLevel.LOW),
            systemInstruction = builderSystemInstruction
        )
    }

    private val fallbackBuilderModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = builderConfig(ThinkingLevel.MINIMAL),
            systemInstruction = builderSystemInstruction
        )
    }

    private val executorSystemInstruction = content {
        text(
            """
            You are AutoFlow Runner, an AI automation execution engine.
            Execute the requested workflow step thoroughly and return clear, actionable, well-structured FULL ENGLISH output ready for immediate use.
            When generating boilerplate code or dependency manifests (like Gradle libs.versions.toml, build.gradle.kts, package.json, or requirements.txt), output clean, ready-to-copy code and concise explanation.
            Keep responses focused, practical, and easy to scan on mobile.
            """.trimIndent()
        )
    }

    private fun executorConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryExecutorModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = executorConfig(ThinkingLevel.LOW),
            systemInstruction = executorSystemInstruction
        )
    }

    private val fallbackExecutorModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = executorConfig(ThinkingLevel.MINIMAL),
            systemInstruction = executorSystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun buildAutomationFromVoice(
        audioBytes: ByteArray,
        mimeType: String = "audio/mp4"
    ): AutomationDraft {
        require(audioBytes.isNotEmpty()) { "Voice recording is empty. Please try speaking again." }
        require(audioBytes.size <= MAX_INLINE_AUDIO_BYTES) {
            "Voice recording exceeds maximum size (18MB). Please keep voice messages concise."
        }

        val prompt = content {
            inlineData(audioBytes, mimeType)
            text(
                "Listen carefully to this voice message (it may be in English, Tamil, or another language). " +
                    "Understand everything the user wants automated, translate/transcribe their intent cleanly into English, " +
                    "and build a complete, user-friendly full-English automation workflow including executable steps, boilerplate code files, and managed dependencies."
            )
        }

        val jsonString = runWithFallback(primaryBuilderModel, fallbackBuilderModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        require(jsonString.isNotBlank()) { "AI returned an empty automation blueprint." }
        return parseAutomationDraft(jsonString)
    }

    suspend fun buildAutomationFromText(requestText: String): AutomationDraft {
        val trimmed = requestText.trim()
        require(trimmed.isNotEmpty()) { "Please describe what you want to automate." }

        val prompt = content {
            text(
                "Build a complete, user-friendly full-English automation workflow with executable steps, " +
                    "ready-to-use boilerplate code files, and managed dependencies for this user request:\n\n$trimmed"
            )
        }

        val jsonString = runWithFallback(primaryBuilderModel, fallbackBuilderModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        require(jsonString.isNotBlank()) { "AI returned an empty automation blueprint." }
        return parseAutomationDraft(jsonString)
    }

    suspend fun refineAutomation(
        existing: Automation,
        instruction: String,
        audioBytes: ByteArray? = null
    ): AutomationDraft {
        val currentSummary = buildString {
            appendLine("Current Automation Title: ${existing.title}")
            appendLine("Summary: ${existing.summary}")
            appendLine("Category: ${existing.category}")
            appendLine("Trigger: ${existing.triggerType} (${existing.triggerDetail})")
            appendLine("Current Steps:")
            existing.steps.forEach { step ->
                appendLine("  ${step.order}. [${step.actionType}] ${step.title} - ${step.instruction}")
            }
            appendLine("Current Dependencies:")
            existing.dependencies.forEach { dep ->
                appendLine("  - ${dep.manager}: ${dep.name}:${dep.version} (${dep.purpose})")
            }
            appendLine("Current Boilerplate Files: ${existing.boilerplateFiles.joinToString { it.fileName }}")
        }

        val prompt = content {
            if (audioBytes != null && audioBytes.isNotEmpty() && audioBytes.size <= MAX_INLINE_AUDIO_BYTES) {
                inlineData(audioBytes, "audio/mp4")
            }
            text(
                "Update and improve the following existing automation based on the user's new instruction " +
                    "(preserving useful existing steps/files while applying their requested changes, new boilerplate code, or dependency updates in full English).\n\n" +
                    "$currentSummary\n\nUser update instruction: ${instruction.ifBlank { "Follow the attached voice message." }}"
            )
        }

        val jsonString = runWithFallback(primaryBuilderModel, fallbackBuilderModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        require(jsonString.isNotBlank()) { "AI returned an empty updated automation." }
        return parseAutomationDraft(jsonString)
    }

    suspend fun executeAiStep(
        automation: Automation,
        step: AutomationStep,
        previousOutputs: String,
        onStreamText: (String) -> Unit
    ): String {
        val prompt = buildString {
            appendLine("Execute this automation step completely in clear English:")
            appendLine("Automation: ${automation.title}")
            appendLine("Goal: ${automation.summary}")
            appendLine("Step ${step.order}: ${step.title}")
            appendLine("Action Type: ${step.actionType}")
            appendLine("Instruction: ${step.instruction}")
            if (step.target.isNotBlank()) {
                appendLine("Target: ${step.target}")
            }
            if (automation.dependencies.isNotEmpty() &&
                step.resolvedActionType() in setOf(
                    StepActionType.CODE_BOILERPLATE,
                    StepActionType.MANAGE_DEPENDENCIES
                )
            ) {
                appendLine("Managed Dependencies:")
                automation.dependencies.forEach { dep ->
                    appendLine("- ${dep.manager} | ${dep.name} (${dep.version}): ${dep.purpose}")
                }
            }
            if (previousOutputs.isNotBlank()) {
                appendLine("\nContext from previous steps:\n${previousOutputs.take(2500)}")
            }
        }

        val fullOutput = runWithFallback(primaryExecutorModel, fallbackExecutorModel) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onStreamText(accumulated.toString())
                }
            }
            accumulated.toString()
        }

        return fullOutput.ifBlank { "Step executed successfully with no additional text output." }
    }

    private fun parseAutomationDraft(jsonString: String): AutomationDraft {
        val root = JSONObject(jsonString)
        val title = root.optString("title", "Custom Automation").trim().ifEmpty { "Custom Automation" }
        val summary = root.optString("summary", "AI-generated workflow ready to run.")
            .trim()
            .ifEmpty { "AI-generated workflow ready to run." }
        val voiceTranscript = root.optString("voiceTranscript", "").trim()
        val category = AutomationCategory.fromRaw(root.optString("category"))
        val triggerType = TriggerType.fromRaw(root.optString("triggerType"))
        val triggerDetail = root.optString("triggerDetail", "Run anytime with one tap").trim()

        val stepsArray = root.optJSONArray("steps")
        val steps = buildList {
            if (stepsArray != null) {
                for (i in 0 until stepsArray.length().coerceAtMost(15)) {
                    val obj = stepsArray.optJSONObject(i) ?: continue
                    add(
                        AutomationStep(
                            order = obj.optLong("order", (i + 1).toLong()),
                            title = obj.optString("title", "Step ${i + 1}").trim(),
                            actionType = StepActionType.fromRaw(obj.optString("actionType")).name,
                            instruction = obj.optString("instruction", "").trim(),
                            target = obj.optString("target", "").trim()
                        )
                    )
                }
            }
        }

        val filesArray = root.optJSONArray("boilerplateFiles")
        val boilerplateFiles = buildList {
            if (filesArray != null) {
                for (i in 0 until filesArray.length().coerceAtMost(10)) {
                    val obj = filesArray.optJSONObject(i) ?: continue
                    val fileName = obj.optString("fileName", "").trim()
                    val code = obj.optString("code", "").trim()
                    if (fileName.isNotEmpty() && code.isNotEmpty()) {
                        add(
                            BoilerplateFile(
                                fileName = fileName,
                                language = obj.optString("language", "kotlin").trim(),
                                description = obj.optString("description", "").trim(),
                                code = code
                            )
                        )
                    }
                }
            }
        }

        val depsArray = root.optJSONArray("dependencies")
        val dependencies = buildList {
            if (depsArray != null) {
                for (i in 0 until depsArray.length().coerceAtMost(30)) {
                    val obj = depsArray.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim()
                    if (name.isNotEmpty()) {
                        add(
                            DependencySpec(
                                name = name,
                                version = obj.optString("version", "latest").trim(),
                                manager = obj.optString("manager", "Gradle").trim(),
                                purpose = obj.optString("purpose", "").trim()
                            )
                        )
                    }
                }
            }
        }

        return AutomationDraft(
            title = title,
            summary = summary,
            voiceTranscript = voiceTranscript,
            category = category,
            triggerType = triggerType,
            triggerDetail = triggerDetail,
            steps = steps,
            boilerplateFiles = boilerplateFiles,
            dependencies = dependencies
        )
    }
}
