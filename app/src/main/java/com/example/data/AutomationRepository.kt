package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.Automation
import com.example.model.AutomationDraft
import com.example.model.AutomationRun
import com.example.model.LastRunStatus
import com.example.model.RunStatus
import com.example.model.StepRunLog
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class AutomationRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google before accessing cloud automations.")
    }

    fun observeAutomations(userId: String): Flow<List<Automation>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/automations"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("automations")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Automation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRuns(userId: String): Flow<List<AutomationRun>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/runs"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("runs")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AutomationRun::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createAutomation(draft: AutomationDraft): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/automations"
        return try {
            val uid = requireUserId()
            val cleanTitle = draft.title.trim().take(120)
            val cleanSummary = draft.summary.trim().take(500)
            require(cleanTitle.isNotEmpty()) { "Automation title cannot be empty." }
            require(cleanSummary.isNotEmpty()) { "Automation summary cannot be empty." }

            val docRef = db.collection("users")
                .document(uid)
                .collection("automations")
                .document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "summary" to cleanSummary,
                "voiceTranscript" to draft.voiceTranscript.trim().take(2000),
                "category" to draft.category.name,
                "triggerType" to draft.triggerType.name,
                "triggerDetail" to draft.triggerDetail.trim().take(200),
                "active" to true,
                "steps" to draft.steps.take(15).map { it.toMap() },
                "boilerplateFiles" to draft.boilerplateFiles.take(10).map { it.toMap() },
                "dependencies" to draft.dependencies.take(30).map { it.toMap() },
                "runCount" to 0L,
                "lastRunStatus" to LastRunStatus.NEVER_RUN.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateAutomation(
        automationId: String,
        draft: AutomationDraft,
        active: Boolean
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/automations/$automationId"
        return try {
            val uid = requireUserId()
            require(automationId.isNotBlank()) { "Automation ID must not be blank." }
            val cleanTitle = draft.title.trim().take(120)
            val cleanSummary = draft.summary.trim().take(500)
            require(cleanTitle.isNotEmpty()) { "Automation title cannot be empty." }
            require(cleanSummary.isNotEmpty()) { "Automation summary cannot be empty." }

            val docRef = db.collection("users")
                .document(uid)
                .collection("automations")
                .document(automationId)
            docPath = docRef.path

            docRef.update(
                mapOf(
                    "title" to cleanTitle,
                    "summary" to cleanSummary,
                    "voiceTranscript" to draft.voiceTranscript.trim().take(2000),
                    "category" to draft.category.name,
                    "triggerType" to draft.triggerType.name,
                    "triggerDetail" to draft.triggerDetail.trim().take(200),
                    "active" to active,
                    "steps" to draft.steps.take(15).map { it.toMap() },
                    "boilerplateFiles" to draft.boilerplateFiles.take(10).map { it.toMap() },
                    "dependencies" to draft.dependencies.take(30).map { it.toMap() },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleAutomationActive(automationId: String, active: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/automations/$automationId"
        return try {
            val uid = requireUserId()
            require(automationId.isNotBlank()) { "Automation ID must not be blank." }
            val docRef = db.collection("users")
                .document(uid)
                .collection("automations")
                .document(automationId)
            docPath = docRef.path

            docRef.update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteAutomation(automationId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/automations/$automationId"
        return try {
            val uid = requireUserId()
            require(automationId.isNotBlank()) { "Automation ID must not be blank." }
            val docRef = db.collection("users")
                .document(uid)
                .collection("automations")
                .document(automationId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordRunAndUpdateStats(
        automation: Automation,
        status: RunStatus,
        summaryOutput: String,
        stepLogs: List<StepRunLog>,
        durationMs: Long
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/runs"
        return try {
            val uid = requireUserId()
            require(automation.id.isNotBlank()) { "Automation ID must not be blank." }

            val runRef = db.collection("users")
                .document(uid)
                .collection("runs")
                .document()
            docPath = runRef.path

            val safeDuration = durationMs.coerceIn(0L, 600_000L)
            val runPayload = mapOf(
                "userId" to uid,
                "automationId" to automation.id,
                "automationTitle" to automation.title.trim().take(120).ifEmpty { "Automation" },
                "status" to status.name,
                "summaryOutput" to summaryOutput.take(15_000),
                "stepLogs" to stepLogs.take(20).map { it.toMap() },
                "durationMs" to safeDuration,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            runRef.set(runPayload).await()

            val autoRef = db.collection("users")
                .document(uid)
                .collection("automations")
                .document(automation.id)
            docPath = autoRef.path

            val lastStatus = if (status == RunStatus.SUCCESS) {
                LastRunStatus.SUCCESS.name
            } else {
                LastRunStatus.FAILED.name
            }
            autoRef.update(
                mapOf(
                    "runCount" to FieldValue.increment(1L),
                    "lastRunStatus" to lastStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(runRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteRun(runId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/runs/$runId"
        return try {
            val uid = requireUserId()
            require(runId.isNotBlank()) { "Run ID must not be blank." }
            val docRef = db.collection("users")
                .document(uid)
                .collection("runs")
                .document(runId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
