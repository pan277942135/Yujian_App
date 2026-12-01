package com.yujian.ai.ui.recognition.reveal

import android.util.Log
import com.yujian.ai.ai.RecognitionAttemptDeadline
import kotlinx.coroutines.TimeoutCancellationException
import com.yujian.ai.ui.waterlight.core.RecognitionGateId
import com.yujian.ai.ui.waterlight.core.RecognitionGateProducerEvent
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingCommitCoordinator
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingCommitReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneAnimationController
import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneOwnerTransferReceipt
import com.yujian.ai.ui.waterlight.core.SceneResourceState

enum class RecognitionModelBranch { MODEL_PIPELINE, DETECTOR, CLASSIFIER, VISION_ENCODER, DECODER }

enum class RecognitionModelBranchStatus { WAITING, RUNNING, READY, FAILED, TIMED_OUT }

data class RecognitionModelOutputEvidence(
    val identity: RecognitionSceneIdentity,
    val modelId: String,
    val modelSha256: String,
    val outputContentSha256: String,
    val ready: Boolean,
)

data class RecognitionDecoderPromptEvidence(
    val identity: RecognitionSceneIdentity,
    val promptContentSha256: String,
    val pointCount: Int,
)

data class RecognitionDecoderSessionEvidence(
    val modelId: String,
    val modelSha256: String,
    val ready: Boolean,
)

data class RecognitionDecoderAdmissionEvidence(
    val classifier: RecognitionModelOutputEvidence?,
    val embedding: RecognitionModelOutputEvidence?,
    val prompt: RecognitionDecoderPromptEvidence?,
    val decoderSession: RecognitionDecoderSessionEvidence?,
)

interface RecognitionModelExecutionBoundary {
    suspend fun <T> execute(
        identity: RecognitionSceneIdentity,
        branch: RecognitionModelBranch,
        operation: suspend () -> T,
    ): T
}

/** Injectable seam for receipts produced by physical frame or Compose presentation callbacks. */
fun interface RecognitionRenderReceiptBoundary {
    fun submit(identity: RecognitionSceneIdentity, eventName: String, operation: () -> Boolean): Boolean
}

object ProductionRecognitionRenderReceiptBoundary : RecognitionRenderReceiptBoundary {
    override fun submit(
        identity: RecognitionSceneIdentity,
        eventName: String,
        operation: () -> Boolean,
    ): Boolean = operation()
}

data class RecognitionOrchestratorGatePort(
    val arm: (RecognitionGateId, Boolean) -> Boolean,
    val acceptProducerReceipt: (RecognitionGateProducerEvent) -> Boolean,
    val satisfy: (RecognitionGateSatisfaction) -> Boolean,
    val fail: (RecognitionGateId, String) -> Boolean,
)

data class RecognitionGateSatisfaction(
    val gateId: RecognitionGateId,
    val sourceEventId: String,
    val stageId: String,
    val keyframeId: String? = null,
    val geometryVersion: Long? = null,
    val contentHash: String? = null,
    val snapshotId: String? = null,
    val snapshotContentHash: String? = null,
    val resultStatus: String = "ACCEPTED",
    val eventTimestampUptimeMs: Long,
)

/**
 * Per-attempt coordinator for production business events. Existing Controllers, Gate tracker,
 * SessionStore, path coordinator, model runtimes, and Result contracts remain the state owners.
 */
class RecognitionFullFlowOrchestrator(
    val attemptKey: RecognitionRevealKey,
    val controller: RecognitionSceneAnimationController,
    val sessionStore: RecognitionRevealSessionStore,
    private val pathBindingCommitCoordinator: RecognitionPathBindingCommitCoordinator,
    private val attemptDeadline: RecognitionAttemptDeadline?,
    private val mainThreadGuard: RecognitionMainThreadGuard = AndroidRecognitionMainThreadGuard,
    private val monotonicClock: RecognitionMonotonicClock = AndroidRecognitionMonotonicClock,
    val resultHandoffConsumer: RecognitionResultHandoffConsumer = RecognitionResultHandoffConsumer(
        mainThreadGuard = mainThreadGuard,
        monotonicClock = monotonicClock,
    ),
    private val modelExecutionBoundary: RecognitionModelExecutionBoundary? = null,
    private val renderReceiptBoundary: RecognitionRenderReceiptBoundary = ProductionRecognitionRenderReceiptBoundary,
) {
    @Volatile private var gatePort: RecognitionOrchestratorGatePort? = null
    private val modelBranchStatuses = java.util.concurrent.ConcurrentHashMap<RecognitionModelBranch, RecognitionModelBranchStatus>()

    init {
        val identity = currentSceneIdentity()
        logOrchestratorEvent("ORCHESTRATOR_CREATED", identity, "CREATED")
        logOrchestratorEvent("ORCHESTRATOR_ATTEMPT_BOUND", identity, "BOUND")
    }

    fun setGatePort(port: RecognitionOrchestratorGatePort?) {
        gatePort = port
    }

    fun armGate(identity: RecognitionSceneIdentity, gateId: RecognitionGateId, blocksAutoPlayback: Boolean = true): Boolean =
        identityMatches(identity) && gatePort?.arm?.invoke(gateId, blocksAutoPlayback) == true

    fun armGate(gateId: RecognitionGateId, blocksAutoPlayback: Boolean = true): Boolean =
        attemptIsCurrent() && gatePort?.arm?.invoke(gateId, blocksAutoPlayback) == true

    fun satisfyGate(identity: RecognitionSceneIdentity, satisfaction: RecognitionGateSatisfaction): Boolean =
        identityMatches(identity) && gatePort?.satisfy?.invoke(satisfaction) == true

    fun satisfyGate(satisfaction: RecognitionGateSatisfaction): Boolean =
        attemptIsCurrent() && gatePort?.satisfy?.invoke(satisfaction) == true

    fun failGate(identity: RecognitionSceneIdentity, gateId: RecognitionGateId, failureCode: String): Boolean =
        identityMatches(identity) && gatePort?.fail?.invoke(gateId, failureCode) == true

    fun failGate(gateId: RecognitionGateId, failureCode: String): Boolean =
        attemptIsCurrent() && gatePort?.fail?.invoke(gateId, failureCode) == true

    fun publishGateProducerEvent(event: RecognitionGateProducerEvent): Boolean =
        gatePort?.acceptProducerReceipt?.invoke(event) == true

    /** The entry used by Compose, App, and Result Host for any state-changing event. */
    fun <T> dispatchSceneEvent(
        identity: RecognitionSceneIdentity,
        eventName: String,
        operation: () -> T,
    ): T? {
        logOrchestratorEvent("ORCHESTRATOR_EVENT_RECEIVED", identity, eventName)
        if (!mainThreadGuard.isMainThread()) {
            logWarning("event_rejected name=$eventName reason=NOT_MAIN_THREAD attempt=${identity.attemptId}")
            return null
        }
        if (!identityMatches(identity)) {
            logWarning("event_rejected name=$eventName reason=STALE_ATTEMPT attempt=${identity.attemptId}")
            return null
        }
        return try {
            operation().also {
                logDebug("event_dispatched name=$eventName session=${identity.sessionId} attempt=${identity.attemptId}")
            }
        } catch (failure: Throwable) {
            logError("event_failed name=$eventName session=${identity.sessionId} attempt=${identity.attemptId}", failure)
            throw failure
        }
    }

    fun <T> dispatchSessionStoreEvent(eventName: String, operation: () -> T): T? {
        logOrchestratorEvent("ORCHESTRATOR_EVENT_RECEIVED", currentSceneIdentity(), eventName)
        if (!mainThreadGuard.isMainThread() || !attemptIsCurrent()) {
            logWarning("store_event_rejected name=$eventName reason=STALE_ATTEMPT attempt=${attemptKey.recognitionAttemptId}")
            return null
        }
        return try {
            operation().also {
                logDebug("store_event_dispatched name=$eventName session=${attemptKey.recognitionSessionId} " +
                    "attempt=${attemptKey.recognitionAttemptId}")
            }
        } catch (failure: Throwable) {
            logError("store_event_failed name=$eventName attempt=${attemptKey.recognitionAttemptId}", failure)
            throw failure
        }
    }

    fun <T> dispatchActiveSceneEvent(eventName: String, operation: () -> T): T? {
        val identity = currentSceneIdentity() ?: return null
        return dispatchSceneEvent(identity, eventName, operation)
    }

    /** Routes renderer evidence through an injectable boundary while retaining real Controller checks. */
    fun submitRenderReceipt(
        identity: RecognitionSceneIdentity,
        eventName: String,
        operation: () -> Boolean,
    ): Boolean {
        if (!mainThreadGuard.isMainThread() || !identityMatches(identity)) return false
        return renderReceiptBoundary.submit(identity, eventName) {
            dispatchSceneEvent(identity, eventName, operation) == true
        }
    }

    fun currentSceneIdentity(): RecognitionSceneIdentity? {
        val active = sessionStore.snapshot?.takeIf {
            it.recognitionSessionId == attemptKey.recognitionSessionId &&
                it.recognitionAttemptId == attemptKey.recognitionAttemptId
        } ?: return null
        val image = active.image ?: return null
        return RecognitionSceneIdentity(
            sessionId = active.recognitionSessionId,
            attemptId = attemptKey.recognitionAttemptId,
            imageId = image.imageId,
            photoSha256 = image.photoSha256,
            photoContentVersion = image.photoIdentity?.photoContentVersion ?: 0L,
            photoIdentity = image.photoIdentity,
        )
    }

    suspend fun <T> executeModelBoundary(
        identity: RecognitionSceneIdentity,
        branch: RecognitionModelBranch,
        operation: suspend () -> T,
    ): T = executeModelBoundaryInternal(identity, branch, decoderEvidenceValidated = false, operation)

    suspend fun <T> executeDecoderBoundary(
        identity: RecognitionSceneIdentity,
        evidence: RecognitionDecoderAdmissionEvidence,
        operation: suspend () -> T,
    ): T {
        val rejection = decoderAdmissionRejection(identity, evidence)
        if (rejection != null) {
            modelBranchStatuses[RecognitionModelBranch.DECODER] = RecognitionModelBranchStatus.FAILED
            throw StaleRecognitionAttemptException("DECODER_PREREQUISITES_NOT_VALID:$rejection")
        }
        return executeModelBoundaryInternal(identity, RecognitionModelBranch.DECODER, decoderEvidenceValidated = true, operation)
    }

    fun modelBranchStatus(branch: RecognitionModelBranch): RecognitionModelBranchStatus =
        modelBranchStatuses[branch] ?: RecognitionModelBranchStatus.WAITING

    private suspend fun <T> executeModelBoundaryInternal(
        identity: RecognitionSceneIdentity,
        branch: RecognitionModelBranch,
        decoderEvidenceValidated: Boolean,
        operation: suspend () -> T,
    ): T {
        logOrchestratorEvent("ORCHESTRATOR_EVENT_RECEIVED", identity, "MODEL_${branch.name}")
        if (!identityMatches(identity)) {
            modelBranchStatuses[branch] = RecognitionModelBranchStatus.FAILED
            throw StaleRecognitionAttemptException("STALE_ATTEMPT_BEFORE_${branch.name}")
        }
        if (branch in setOf(
                RecognitionModelBranch.CLASSIFIER,
                RecognitionModelBranch.VISION_ENCODER,
                RecognitionModelBranch.DECODER,
            ) && controller.modelGates.detector != SceneResourceState.READY
        ) {
            modelBranchStatuses[branch] = RecognitionModelBranchStatus.FAILED
            throw StaleRecognitionAttemptException("DETECTOR_NOT_VALID_BEFORE_${branch.name}")
        }
        if (branch == RecognitionModelBranch.DECODER && !decoderEvidenceValidated) {
            modelBranchStatuses[branch] = RecognitionModelBranchStatus.FAILED
            throw StaleRecognitionAttemptException("DECODER_ADMISSION_EVIDENCE_REQUIRED")
        }
        if (attemptDeadline?.isExpired(monotonicClock.uptimeMillis()) == true) {
            modelBranchStatuses[branch] = RecognitionModelBranchStatus.TIMED_OUT
            throw StaleRecognitionAttemptException("ATTEMPT_DEADLINE_EXPIRED_BEFORE_${branch.name}")
        }
        modelBranchStatuses[branch] = RecognitionModelBranchStatus.RUNNING
        return try {
            val result = modelExecutionBoundary?.execute(identity, branch, operation) ?: operation()
            if (!identityMatches(identity) || attemptDeadline?.isExpired(monotonicClock.uptimeMillis()) == true) {
                modelBranchStatuses[branch] = RecognitionModelBranchStatus.TIMED_OUT
                throw StaleRecognitionAttemptException("LATE_${branch.name}_RESULT_REJECTED")
            }
            modelBranchStatuses[branch] = RecognitionModelBranchStatus.READY
            result
        } catch (failure: Throwable) {
            modelBranchStatuses[branch] = if (failure is TimeoutCancellationException ||
                attemptDeadline?.isExpired(monotonicClock.uptimeMillis()) == true
            ) RecognitionModelBranchStatus.TIMED_OUT else RecognitionModelBranchStatus.FAILED
            throw failure
        }
    }

    private fun decoderAdmissionRejection(
        identity: RecognitionSceneIdentity,
        evidence: RecognitionDecoderAdmissionEvidence,
    ): String? {
        if (!identityMatches(identity)) return "STALE_ATTEMPT"
        if (controller.modelGates.detector != SceneResourceState.READY) return "DETECTOR_NOT_VALID"
        if (attemptDeadline?.isExpired(monotonicClock.uptimeMillis()) == true) return "ATTEMPT_DEADLINE_EXPIRED"
        if (modelBranchStatus(RecognitionModelBranch.CLASSIFIER) != RecognitionModelBranchStatus.READY) {
            return "CLASSIFIER_BRANCH_NOT_READY"
        }
        if (modelBranchStatus(RecognitionModelBranch.VISION_ENCODER) != RecognitionModelBranchStatus.READY) {
            return "VISION_ENCODER_BRANCH_NOT_READY"
        }
        if (identity.photoIdentity?.let {
                it.isValid() && it.photoId == identity.imageId && it.canonicalPixelSha256 == identity.photoSha256
            } != true
        ) return "PHOTO_IDENTITY_INVALID"
        fun RecognitionModelOutputEvidence?.isValidForCurrentPhoto(): Boolean = this?.let {
            it.ready && it.identity == identity && it.identity.photoIdentity == identity.photoIdentity &&
                it.modelId.isNotBlank() && it.modelSha256.isSha256() && it.outputContentSha256.isSha256()
        } == true
        val classifier = evidence.classifier
        if (!classifier.isValidForCurrentPhoto()) return "CLASSIFIER_RESULT_NOT_READY_FOR_ATTEMPT"
        if (!evidence.embedding.isValidForCurrentPhoto()) return "ENCODER_EMBEDDING_NOT_READY_FOR_ATTEMPT"
        val prompt = evidence.prompt ?: return "PROMPT_MISSING"
        if (prompt.identity != identity || prompt.identity.photoIdentity != identity.photoIdentity) return "PROMPT_ATTEMPT_OR_PHOTO_MISMATCH"
        if (!prompt.promptContentSha256.isSha256() || prompt.pointCount <= 0) return "PROMPT_INVALID"
        val decoder = evidence.decoderSession ?: return "DECODER_SESSION_MISSING"
        if (!decoder.ready || decoder.modelId.isBlank() || !decoder.modelSha256.isSha256()) {
            return "DECODER_SESSION_NOT_READY"
        }
        return null
    }

    private fun String.isSha256(): Boolean = matches(Regex("(?i)^[a-f0-9]{64}$"))

    fun commitFishPathBinding(
        identity: RecognitionSceneIdentity,
        pathIdentity: RecognitionPathBindingIdentity,
        controllerPrepared: Boolean,
        storePrepared: Boolean,
        commitController: (RecognitionPathBindingCommitReceipt) -> Boolean,
        commitStore: (RecognitionPathBindingCommitReceipt) -> Boolean,
        compensateController: (RecognitionPathBindingCommitReceipt) -> Unit,
        abortStore: (RecognitionPathBindingCommitReceipt?) -> Unit,
    ): RecognitionPathBindingCommitReceipt? {
        logOrchestratorEvent("ORCHESTRATOR_EVENT_RECEIVED", identity, "FISHPATH_PREPARE_COMMIT")
        if (!identityMatches(identity) || !pathIdentityMatches(identity, pathIdentity)) return null
        return pathBindingCommitCoordinator.commit(
            identity = pathIdentity,
            nowUptimeMs = monotonicClock.uptimeMillis(),
            controllerPrepared = controllerPrepared,
            storePrepared = storePrepared,
            commitController = commitController,
            commitStore = commitStore,
            compensateController = compensateController,
            abortStore = abortStore,
        )
    }

    fun consumeResultHandoff(
        identity: RecognitionSceneIdentity,
        event: RecognitionResultHandoffEvent,
    ): RecognitionResultHandoffReceipt {
        val snapshot = sessionStore.snapshot?.takeIf { it.matches(attemptKey) }?.committedResultSnapshot
        val transaction = snapshot?.let {
            RecognitionResultHandoffTransaction.create(event, it.snapshotId, it.contentHash)
        }
        logOrchestratorEvent(
            eventName = "ORCHESTRATOR_EVENT_RECEIVED",
            identity = identity,
            substage = event.substage.name,
            eventSequence = event.eventSequence,
            eventTimestamp = event.monotonicTimestampMs,
            transactionId = transaction?.transactionId ?: "UNAVAILABLE",
            payloadHash = transaction?.payloadHash ?: "UNAVAILABLE",
            resultStatus = "RECEIVED",
        )
        val preflightRejection = when {
            !identityMatches(identity) || event.identity != identity -> "STALE_ATTEMPT"
            attemptDeadline?.isExpired(monotonicClock.uptimeMillis()) == true -> "ATTEMPT_DEADLINE_EXPIRED"
            else -> null
        }
        return resultHandoffConsumer.consume(
            attemptKey,
            event,
            sessionStore,
            controller,
            preflightRejection = preflightRejection,
        )
    }

    fun transferResultSceneOwner(
        identity: RecognitionSceneIdentity,
        receipt: RecognitionSceneOwnerTransferReceipt,
    ): Boolean {
        logOrchestratorEvent(
            eventName = "ORCHESTRATOR_EVENT_RECEIVED",
            identity = identity,
            substage = "SCENE_OWNER_TRANSFER",
            transactionId = receipt.receiptId,
            payloadHash = receipt.snapshotContentHash,
            resultStatus = "RECEIVED",
        )
        if (!identityMatches(identity) || receipt.attemptId != attemptKey.recognitionAttemptId ||
            receipt.recognitionSessionId != attemptKey.recognitionSessionId
        ) return false
        return resultHandoffConsumer.transferSceneOwner(attemptKey, receipt, sessionStore, controller)
    }

    fun retryCommittedGateOutbox(identity: RecognitionSceneIdentity): Int =
        if (identityMatches(identity)) controller.retryResultHandoffGateOutbox() else 0

    private fun identityMatches(identity: RecognitionSceneIdentity): Boolean =
        identity.sessionId == attemptKey.recognitionSessionId && identity.attemptId == attemptKey.recognitionAttemptId &&
            sessionStore.snapshot?.let { snapshot ->
                snapshot.recognitionSessionId == identity.sessionId && snapshot.recognitionAttemptId == identity.attemptId &&
                    snapshot.image?.let { image -> image.imageId == identity.imageId && image.photoSha256 == identity.photoSha256 } == true
            } == true

    private fun attemptIsCurrent(): Boolean = sessionStore.snapshot?.let { snapshot ->
        snapshot.recognitionSessionId == attemptKey.recognitionSessionId &&
            snapshot.recognitionAttemptId == attemptKey.recognitionAttemptId && snapshot.image != null
    } == true

    private fun pathIdentityMatches(identity: RecognitionSceneIdentity, path: RecognitionPathBindingIdentity): Boolean =
        path.recognitionSessionId == identity.sessionId && path.attemptId == identity.attemptId &&
            path.photoId == identity.imageId && path.photoIdentityHash == identity.photoSha256

    private fun logOrchestratorEvent(
        eventName: String,
        identity: RecognitionSceneIdentity?,
        substage: String,
        eventSequence: Long = 0L,
        eventTimestamp: Long = monotonicClock.uptimeMillis(),
        transactionId: String = "NONE",
        payloadHash: String = "NONE",
        resultStatus: String = "RECEIVED",
        rejectionReason: String = "NONE",
    ) {
        val active = identity ?: currentSceneIdentity()
        val sessionId = active?.sessionId ?: attemptKey.recognitionSessionId
        val attemptId = active?.attemptId ?: attemptKey.recognitionAttemptId
        val imageId = active?.imageId ?: "UNAVAILABLE"
        val photoSha256 = active?.photoSha256 ?: "UNAVAILABLE"
        val controllerRevision = controller.resultHandoffTransactionRevision()
        val storeRevision = sessionStore.resultHandoffTransactionRevision()
        logInfo(
            "event=$eventName sessionId=$sessionId attemptId=$attemptId imageId=$imageId " +
                "photoSha256=$photoSha256 eventSequence=$eventSequence substage=$substage " +
                "transactionId=$transactionId payloadHash=$payloadHash controllerRevision=$controllerRevision " +
                "storeRevision=$storeRevision eventTimestamp=$eventTimestamp resultStatus=$resultStatus " +
                "rejectionReason=$rejectionReason",
        )
    }

    private fun logDebug(message: String) {
        runCatching { Log.d(TAG, message) }
    }

    private fun logInfo(message: String) {
        runCatching { Log.i(TAG, message) }
    }

    private fun logWarning(message: String) {
        runCatching { Log.w(TAG, message) }
    }

    private fun logError(message: String, failure: Throwable) {
        runCatching { Log.e(TAG, message, failure) }
    }

    companion object {
        private const val TAG = "RecognitionOrchestrator"
    }
}

class StaleRecognitionAttemptException(message: String) : IllegalStateException(message)
