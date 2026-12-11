package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiAutomationEngine
import com.example.data.AutomationRepository
import com.example.model.Automation
import com.example.model.AutomationDraft
import com.example.model.AutomationRun
import com.example.model.RunStatus
import com.example.model.StepRunLog
import com.example.model.UiState
import com.example.runner.AutomationRunner
import com.example.runner.PendingDeviceAction
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "AutoFlowViewModel"

sealed interface BuilderUiState {
    data object Idle : BuilderUiState
    data class Building(val sourceLabel: String) : BuilderUiState
    data class DraftReady(val draft: AutomationDraft) : BuilderUiState
    data class Error(val message: String) : BuilderUiState
}

sealed interface ExecutionUiState {
    data object Idle : ExecutionUiState
    data class Running(
        val automationId: String,
        val automationTitle: String,
        val activeStepIndex: Int,
        val totalSteps: Int,
        val activeStepTitle: String,
        val streamingPreview: String,
        val completedLogs: List<StepRunLog>
    ) : ExecutionUiState

    data class Completed(
        val automationId: String,
        val automationTitle: String,
        val status: RunStatus,
        val summaryOutput: String,
        val stepLogs: List<StepRunLog>,
        val durationMs: Long,
        val pendingActions: List<PendingDeviceAction>
    ) : ExecutionUiState

    data class Error(val message: String) : ExecutionUiState
}

class AutoFlowViewModel(
    private val repository: AutomationRepository,
    private val aiEngine: GeminiAutomationEngine,
    private val runner: AutomationRunner,
    private val currentUserId: String
) : ViewModel() {

    val automationsState: StateFlow<UiState<List<Automation>>> =
        repository.observeAutomations(currentUserId)
            .map<List<Automation>, UiState<List<Automation>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing automations", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load automations."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val runsState: StateFlow<UiState<List<AutomationRun>>> =
        repository.observeRuns(currentUserId)
            .map<List<AutomationRun>, UiState<List<AutomationRun>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing runs", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load execution history."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    private val _builderState = MutableStateFlow<BuilderUiState>(BuilderUiState.Idle)
    val builderState: StateFlow<BuilderUiState> = _builderState.asStateFlow()

    private val _executionState = MutableStateFlow<ExecutionUiState>(ExecutionUiState.Idle)
    val executionState: StateFlow<ExecutionUiState> = _executionState.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _isRefining = MutableStateFlow(false)
    val isRefining: StateFlow<Boolean> = _isRefining.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun resetBuilder() {
        _builderState.value = BuilderUiState.Idle
    }

    fun clearExecutionState() {
        _executionState.value = ExecutionUiState.Idle
    }

    fun buildFromVoiceAudio(audioBytes: ByteArray) {
        viewModelScope.launch {
            _builderState.value = BuilderUiState.Building("Listening to your voice message and building workflow…")
            try {
                val draft = aiEngine.buildAutomationFromVoice(audioBytes)
                _builderState.value = BuilderUiState.DraftReady(draft)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Voice automation build timed out", e)
                _builderState.value = BuilderUiState.Error("Building timed out. Please try a shorter voice message or retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice automation build failed", e)
                _builderState.value = BuilderUiState.Error(
                    e.localizedMessage ?: "Failed to build automation from voice message."
                )
            }
        }
    }

    fun buildFromTextPrompt(prompt: String) {
        if (prompt.isBlank()) {
            _snackbarMessage.value = "Enter or speak what you want to automate first."
            return
        }
        viewModelScope.launch {
            _builderState.value = BuilderUiState.Building("Designing automation, boilerplate code & dependencies…")
            try {
                val draft = aiEngine.buildAutomationFromText(prompt)
                _builderState.value = BuilderUiState.DraftReady(draft)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Text automation build timed out", e)
                _builderState.value = BuilderUiState.Error("Generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Text automation build failed", e)
                _builderState.value = BuilderUiState.Error(
                    e.localizedMessage ?: "Failed to build automation."
                )
            }
        }
    }

    fun saveDraft(draft: AutomationDraft, onSaved: (String) -> Unit = {}) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.createAutomation(draft)
            _isSaving.value = false
            result.fold(
                onSuccess = { createdId ->
                    _builderState.value = BuilderUiState.Idle
                    _snackbarMessage.value = "Saved \"${draft.title}\" to your automations."
                    onSaved(createdId)
                },
                onFailure = { error ->
                    _snackbarMessage.value = error.localizedMessage ?: "Could not save automation."
                }
            )
        }
    }

    fun saveAndRunDraft(draft: AutomationDraft, onSavedAndStarted: (String) -> Unit = {}) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.createAutomation(draft)
            _isSaving.value = false
            result.fold(
                onSuccess = { createdId ->
                    _builderState.value = BuilderUiState.Idle
                    val createdAutomation = Automation(
                        id = createdId,
                        userId = currentUserId,
                        title = draft.title,
                        summary = draft.summary,
                        voiceTranscript = draft.voiceTranscript,
                        category = draft.category.name,
                        triggerType = draft.triggerType.name,
                        triggerDetail = draft.triggerDetail,
                        active = true,
                        steps = draft.steps,
                        boilerplateFiles = draft.boilerplateFiles,
                        dependencies = draft.dependencies
                    )
                    onSavedAndStarted(createdId)
                    runAutomation(createdAutomation)
                },
                onFailure = { error ->
                    _snackbarMessage.value = error.localizedMessage ?: "Could not save automation."
                }
            )
        }
    }

    fun toggleAutomationActive(automation: Automation) {
        viewModelScope.launch {
            val nextActive = !automation.active
            val result = repository.toggleAutomationActive(automation.id, nextActive)
            result.onFailure { error ->
                _snackbarMessage.value = error.localizedMessage ?: "Could not update automation state."
            }
        }
    }

    fun deleteAutomation(automationId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.deleteAutomation(automationId)
            result.fold(
                onSuccess = {
                    _snackbarMessage.value = "Automation deleted."
                    onDeleted()
                },
                onFailure = { error ->
                    _snackbarMessage.value = error.localizedMessage ?: "Could not delete automation."
                }
            )
        }
    }

    fun deleteRun(runId: String) {
        viewModelScope.launch {
            val result = repository.deleteRun(runId)
            result.onFailure { error ->
                _snackbarMessage.value = error.localizedMessage ?: "Could not delete run log."
            }
        }
    }

    fun refineExistingAutomation(
        automation: Automation,
        instruction: String,
        audioBytes: ByteArray? = null
    ) {
        if (instruction.isBlank() && (audioBytes == null || audioBytes.isEmpty())) {
            _snackbarMessage.value = "Provide a voice message or text update to refine this automation."
            return
        }
        viewModelScope.launch {
            _isRefining.value = true
            try {
                val updatedDraft = aiEngine.refineAutomation(automation, instruction, audioBytes)
                val updateResult = repository.updateAutomation(
                    automationId = automation.id,
                    draft = updatedDraft,
                    active = automation.active
                )
                updateResult.fold(
                    onSuccess = {
                        _snackbarMessage.value = "Updated workflow, boilerplate code & dependencies."
                    },
                    onFailure = { err ->
                        _snackbarMessage.value = err.localizedMessage ?: "Failed to save updated automation."
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Refinement timed out", e)
                _snackbarMessage.value = "Refinement timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Refinement failed", e)
                _snackbarMessage.value = e.localizedMessage ?: "Failed to refine automation."
            } finally {
                _isRefining.value = false
            }
        }
    }

    fun runAutomation(automation: Automation) {
        if (_executionState.value is ExecutionUiState.Running) {
            _snackbarMessage.value = "Another automation is currently running."
            return
        }
        viewModelScope.launch {
            val totalSteps = automation.steps.size.coerceAtLeast(1)
            val logs = mutableListOf<StepRunLog>()
            _executionState.value = ExecutionUiState.Running(
                automationId = automation.id,
                automationTitle = automation.title,
                activeStepIndex = 0,
                totalSteps = totalSteps,
                activeStepTitle = automation.steps.firstOrNull()?.title ?: "Starting workflow…",
                streamingPreview = "",
                completedLogs = emptyList()
            )
            try {
                val execResult = runner.executeAutomation(
                    automation = automation,
                    onStepStarted = { idx, step ->
                        _executionState.value = ExecutionUiState.Running(
                            automationId = automation.id,
                            automationTitle = automation.title,
                            activeStepIndex = idx,
                            totalSteps = totalSteps,
                            activeStepTitle = step.title,
                            streamingPreview = "",
                            completedLogs = logs.toList()
                        )
                    },
                    onStreamingOutput = { idx, partial ->
                        val current = _executionState.value
                        if (current is ExecutionUiState.Running && current.activeStepIndex == idx) {
                            _executionState.value = current.copy(streamingPreview = partial)
                        }
                    },
                    onStepCompleted = { idx, log ->
                        logs.add(log)
                        val current = _executionState.value
                        if (current is ExecutionUiState.Running) {
                            _executionState.value = current.copy(
                                activeStepIndex = idx,
                                streamingPreview = "",
                                completedLogs = logs.toList()
                            )
                        }
                    }
                )

                _executionState.value = ExecutionUiState.Completed(
                    automationId = automation.id,
                    automationTitle = automation.title,
                    status = execResult.status,
                    summaryOutput = execResult.summaryOutput,
                    stepLogs = execResult.stepLogs,
                    durationMs = execResult.durationMs,
                    pendingActions = execResult.pendingActions
                )

                val persistResult = repository.recordRunAndUpdateStats(
                    automation = automation,
                    status = execResult.status,
                    summaryOutput = execResult.summaryOutput,
                    stepLogs = execResult.stepLogs,
                    durationMs = execResult.durationMs
                )
                persistResult.onFailure { err ->
                    _snackbarMessage.value = "Run finished, but failed to save history: ${err.localizedMessage}"
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Automation run timed out", e)
                _executionState.value = ExecutionUiState.Error("Execution timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Automation run failed", e)
                _executionState.value = ExecutionUiState.Error(
                    e.localizedMessage ?: "Automation execution failed."
                )
            }
        }
    }
}
