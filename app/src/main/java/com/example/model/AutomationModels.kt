package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AutomationCategory(val label: String) {
    DEV_BUILD("Dev & Code"),
    PRODUCTIVITY("Productivity"),
    DEVICE_ACTION("Device Action"),
    API_WEBHOOK("API & Webhook"),
    CONTENT_AI("AI Content"),
    DAILY_ROUTINE("Daily Routine");

    companion object {
        fun fromRaw(raw: String?): AutomationCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PRODUCTIVITY
    }
}

enum class TriggerType(val label: String) {
    MANUAL("One-Tap Run"),
    VOICE_COMMAND("Voice Command"),
    DAILY_SCHEDULE("Daily Schedule"),
    WEBHOOK("Webhook Trigger");

    companion object {
        fun fromRaw(raw: String?): TriggerType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MANUAL
    }
}

enum class StepActionType(val label: String) {
    AI_GENERATE("AI Task"),
    CODE_BOILERPLATE("Boilerplate Code"),
    MANAGE_DEPENDENCIES("Dependencies"),
    HTTP_WEBHOOK("HTTP Request"),
    OPEN_URL("Open URL"),
    SET_ALARM("Set Alarm / Timer"),
    COPY_CLIPBOARD("Copy to Clipboard"),
    DRAFT_EMAIL("Draft Email"),
    SUMMARY_REPORT("Summary Report");

    companion object {
        fun fromRaw(raw: String?): StepActionType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AI_GENERATE
    }
}

enum class LastRunStatus(val label: String) {
    NEVER_RUN("Ready"),
    SUCCESS("Success"),
    FAILED("Failed");

    companion object {
        fun fromRaw(raw: String?): LastRunStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NEVER_RUN
    }
}

enum class RunStatus(val label: String) {
    RUNNING("Running"),
    SUCCESS("Completed"),
    FAILED("Failed");

    companion object {
        fun fromRaw(raw: String?): RunStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SUCCESS
    }
}

@Keep
@IgnoreExtraProperties
data class AutomationStep(
    val order: Long = 1L,
    val title: String = "",
    val actionType: String = StepActionType.AI_GENERATE.name,
    val instruction: String = "",
    val target: String = ""
) {
    fun resolvedActionType(): StepActionType = StepActionType.fromRaw(actionType)

    fun toMap(): Map<String, Any> = mapOf(
        "order" to order,
        "title" to title.take(120),
        "actionType" to StepActionType.fromRaw(actionType).name,
        "instruction" to instruction.take(1000),
        "target" to target.take(300)
    )
}

@Keep
@IgnoreExtraProperties
data class BoilerplateFile(
    val fileName: String = "",
    val language: String = "kotlin",
    val description: String = "",
    val code: String = ""
) {
    fun toMap(): Map<String, Any> = mapOf(
        "fileName" to fileName.take(120),
        "language" to language.take(40),
        "description" to description.take(300),
        "code" to code.take(12000)
    )
}

@Keep
@IgnoreExtraProperties
data class DependencySpec(
    val name: String = "",
    val version: String = "",
    val manager: String = "Gradle",
    val purpose: String = ""
) {
    fun toMap(): Map<String, Any> = mapOf(
        "name" to name.take(160),
        "version" to version.take(40),
        "manager" to manager.take(40),
        "purpose" to purpose.take(240)
    )
}

@Keep
@IgnoreExtraProperties
data class Automation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val summary: String = "",
    val voiceTranscript: String = "",
    val category: String = AutomationCategory.PRODUCTIVITY.name,
    val triggerType: String = TriggerType.MANUAL.name,
    val triggerDetail: String = "",
    val active: Boolean = true,
    val steps: List<AutomationStep> = emptyList(),
    val boilerplateFiles: List<BoilerplateFile> = emptyList(),
    val dependencies: List<DependencySpec> = emptyList(),
    val runCount: Long = 0L,
    val lastRunStatus: String = LastRunStatus.NEVER_RUN.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedCategory(): AutomationCategory = AutomationCategory.fromRaw(category)
    fun resolvedTriggerType(): TriggerType = TriggerType.fromRaw(triggerType)
    fun resolvedLastRunStatus(): LastRunStatus = LastRunStatus.fromRaw(lastRunStatus)
}

@Keep
@IgnoreExtraProperties
data class StepRunLog(
    val stepTitle: String = "",
    val actionType: String = StepActionType.AI_GENERATE.name,
    val status: String = RunStatus.SUCCESS.name,
    val output: String = ""
) {
    fun toMap(): Map<String, Any> = mapOf(
        "stepTitle" to stepTitle.take(120),
        "actionType" to StepActionType.fromRaw(actionType).name,
        "status" to RunStatus.fromRaw(status).name,
        "output" to output.take(4000)
    )
}

@Keep
@IgnoreExtraProperties
data class AutomationRun(
    @DocumentId val id: String = "",
    val userId: String = "",
    val automationId: String = "",
    val automationTitle: String = "",
    val status: String = RunStatus.SUCCESS.name,
    val summaryOutput: String = "",
    val stepLogs: List<StepRunLog> = emptyList(),
    val durationMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedStatus(): RunStatus = RunStatus.fromRaw(status)
}

data class AutomationDraft(
    val title: String,
    val summary: String,
    val voiceTranscript: String,
    val category: AutomationCategory,
    val triggerType: TriggerType,
    val triggerDetail: String,
    val steps: List<AutomationStep>,
    val boilerplateFiles: List<BoilerplateFile>,
    val dependencies: List<DependencySpec>
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
