package com.yujian.ai.ui.recognition.reveal

import android.util.Log
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.FishDetectorEngine
import com.yujian.ai.ai.FishInputAssessment
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.RecognitionModelTensorReceipt
import com.yujian.ai.model.RecognitionPrediction
import com.yujian.ai.recognition.domain.RecognitionDeliveryMode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import com.yujian.ai.ui.waterlight.core.RecognitionGateId
import com.yujian.ai.ui.waterlight.core.RecognitionGateProducerEvent
import com.yujian.ai.ui.waterlight.core.RecognitionGateRunSnapshot
import com.yujian.ai.ui.waterlight.core.RecognitionGateRunStatus
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingCommitCoordinator
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingCommitReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneAnimationController
import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneOwnerTransferReceipt
import com.yujian.ai.ui.waterlight.core.SceneResourceState

enum class RecognitionModelBranch { MODEL_PIPELINE, DETECTOR, CLASSIFIER, VISION_ENCODER, SLIMSAM, DECODER }

enum class RecognitionModelBranchStatus { WAITING, RUNNING, READY, FAILED, TIMED_OUT }

/** Evidence that the real Detector output was accepted for one active photo Attempt. */
data class RecognitionDetectorAcceptedReceipt(
    val identity: RecognitionSceneIdentity,
    val detectorModelId: String,
    val detectorModelVersion: String,
    val detectorModelSha256: String,
    val bbox: NormalizedFishBox,
    val confidence: Float,
    val detectorOutputSha256: String,
    val acceptedAtUptimeMs: Long,
    val receiptId: String,
) {
    fun isValid(): Boolean = identity.sessionId.isNotBlank() && identity.attemptId.isNotBlank() &&
        identity.imageId.isNotBlank() && identity.photoSha256?.matches(SHA256) == true &&
        identity.photoIdentity?.let {
            it.isValid() && it.photoId == identity.imageId &&
                it.canonicalPixelSha256 == identity.photoSha256 &&
                it.photoContentVersion == identity.photoContentVersion
        } == true && detectorModelId.isNotBlank() && detectorModelVersion.isNotBlank() &&
        detectorModelSha256.matches(SHA256) && bbox.isValidNormalized() && confidence.isFinite() &&
        confidence in 0f..1f && detectorOutputSha256.matches(SHA256) && acceptedAtUptimeMs > 0L &&
        receiptId.isNotBlank()

    fun sameDetectorEvidence(other: RecognitionDetectorAcceptedReceipt): Boolean =
        identity == other.identity && detectorModelId == other.detectorModelId &&
            detectorModelVersion == other.detectorModelVersion && detectorModelSha256 == other.detectorModelSha256 &&
            bbox == other.bbox && confidence == other.confidence &&
            detectorOutputSha256 == other.detectorOutputSha256 && receiptId == other.receiptId

    private companion object {
        val SHA256 = Regex("(?i)^[a-f0-9]{64}$")
    }
}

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
    val snapshot: (RecognitionGateId) -> RecognitionGateRunSnapshot? = { null },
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
    private val modelBranchStatuses = java.util.concurrent.ConcurrentHashMap<
        RecognitionModelBranch,
        MutableStateFlow<RecognitionModelBranchStatus>,
    >()
    private val modelOutputEvidence = java.util.concurrent.ConcurrentHashMap<RecognitionModelBranch, RecognitionModelOutputEvidence>()
    @Volatile private var lastLoggedDeliveryMode: RecognitionDeliveryMode? = null

    init {
        val identity = currentSceneIdentity()
        logOrchestratorEvent("ORCHESTRATOR_CREATED", identity, "CREATED")
        logOrchestratorEvent("ORCHESTRATOR_ATTEMPT_BOUND", identity, "BOUND")
    }

    fun setGatePort(port: RecognitionOrchestratorGatePort?) {
        gatePort = port
        if (port != null) reconcileBusinessState("GATE_PORT_ATTACHED")
    }

    /** Re-evaluates one production Attempt after a state-owner event without copying its state. */
    fun reconcileBusinessState(
        trigger: String,
        decisionBefore: RecognitionRevealDecisionState? = null,
    ): RecognitionRevealDecisionState? {
        if (!mainThreadGuard.isMainThread() || !attemptIsCurrent()) return null
        val state = sessionStore.snapshot?.takeIf { it.matches(attemptKey) } ?: return null
        val decision = sessionStore.revealDecisionFor(attemptKey) ?: state.revealDecision
        val mode = when (decision) {
            RecognitionRevealDecisionState.FISH_FOCUS_READY -> RecognitionDeliveryMode.FULL_REVEAL
            RecognitionRevealDecisionState.ORB_ONLY_READY -> RecognitionDeliveryMode.ORB_ONLY
            RecognitionRevealDecisionState.STATIC_RESULT -> RecognitionDeliveryMode.STATIC_RESULT
            else -> null
        }
        if (mode != null && lastLoggedDeliveryMode != mode) {
            lastLoggedDeliveryMode = mode
            logOrchestratorEvent(
                eventName = "DELIVERY_MODE_SELECTED",
                identity = currentSceneIdentity(),
                substage = mode.name,
                resultStatus = "SELECTED",
                rejectionReason = state.pStarPathFailureReason ?: state.orbOnlyReturnPathFailureReason ?: "NONE",
                decisionBefore = decisionBefore,
                decisionAfter = decision,
            )
        }
        when (decision) {
            RecognitionRevealDecisionState.WAITING_PSTAR_PATH -> armGate(RecognitionGateId.MASK_CONTOUR_PSTAR)
            RecognitionRevealDecisionState.WAITING_ORB_ONLY_RETURN_PATH,
            RecognitionRevealDecisionState.ORB_ONLY_READY -> {
                ensureRevealDecisionGate(decision)
                val gateId = RecognitionGateId.ORB_ONLY_RETURN_PATH
                var run = gatePort?.snapshot?.invoke(gateId)
                if (run == null) {
                    armGate(gateId)
                    run = gatePort?.snapshot?.invoke(gateId)
                }
                val route = state.orbOnlyReturnPathSnapshot?.takeIf { candidate ->
                    candidate.isValid() && candidate.sessionId == attemptKey.recognitionSessionId &&
                        candidate.attemptId == attemptKey.recognitionAttemptId &&
                        candidate.imageId == state.image?.imageId &&
                        candidate.photoSha256 == state.image?.photoSha256 &&
                        candidate.photoIdentity == state.image?.photoIdentity
                }
                if (route != null && run?.status in setOf(RecognitionGateRunStatus.WAITING, RecognitionGateRunStatus.RETRYING)) {
                    val identity = currentSceneIdentity()
                    if (identity != null) satisfyGate(
                        RecognitionGateSatisfaction(
                            gateId = gateId,
                            sourceEventId = "ORB_ONLY_RETURN_PATH_VALIDATED:${route.pathId}",
                            stageId = "ORB_ONLY_RETURN_PATH",
                            keyframeId = "KF14",
                            geometryVersion = route.geometryVersion,
                            contentHash = route.calculateContentSha256(),
                            eventTimestampUptimeMs = monotonicClock.uptimeMillis(),
                        ),
                    )
                }
            }
            RecognitionRevealDecisionState.FISH_FOCUS_READY -> ensureRevealDecisionGate(decision)
            else -> Unit
        }
        logDebug("reconcile trigger=$trigger decision=$decision deliveryMode=$mode")
        return decision
    }

    /** Terminal Gate snapshots are the only authority for early branch fallback. */
    fun onGateTerminal(
        gateTerminal: RecognitionGateRunSnapshot,
        nowUptimeMs: Long = monotonicClock.uptimeMillis(),
    ): Boolean {
        if (!mainThreadGuard.isMainThread() || gateTerminal.identity.attemptId != attemptKey.recognitionAttemptId ||
            gateTerminal.status !in setOf(RecognitionGateRunStatus.EXPIRED, RecognitionGateRunStatus.FAILED)
        ) return false
        val changed = when (gateTerminal.gateId) {
            RecognitionGateId.MASK_CONTOUR_PSTAR -> sessionStore.markPStarTerminalUnavailable(
                attemptKey,
                gateTerminal,
                nowUptimeMs,
            )
            RecognitionGateId.ORB_ONLY_RETURN_PATH -> sessionStore.markOrbOnlyReturnPathTerminalUnavailable(
                attemptKey,
                gateTerminal,
                nowUptimeMs,
            )
            else -> false
        }
        if (changed) reconcileBusinessState("${gateTerminal.gateId.name}_${gateTerminal.status.name}")
        return changed
    }

    private fun ensureRevealDecisionGate(decision: RecognitionRevealDecisionState) {
        val port = gatePort ?: return
        val gateId = RecognitionGateId.REVEAL_DECISION
        var run = port.snapshot(gateId)
        if (run == null) {
            armGate(gateId)
            run = port.snapshot(gateId)
        }
        if (run?.status in setOf(RecognitionGateRunStatus.WAITING, RecognitionGateRunStatus.RETRYING)) {
            val identity = currentSceneIdentity() ?: return
            satisfyGate(
                RecognitionGateSatisfaction(
                    gateId = gateId,
                    sourceEventId = "REVEAL_BRANCH_DECIDED:${decision.name}",
                    stageId = "REVEAL_DECISION",
                    keyframeId = "KF09",
                    contentHash = identity.photoSha256,
                    eventTimestampUptimeMs = monotonicClock.uptimeMillis(),
                ),
            )
        }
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
        val decisionBefore = sessionStore.snapshot?.takeIf { it.matches(attemptKey) }?.revealDecision
        return try {
            operation().also {
                logDebug("event_dispatched name=$eventName session=${identity.sessionId} attempt=${identity.attemptId}")
                reconcileBusinessState(eventName, decisionBefore)
            }
        } catch (failure: Throwable) {
            logError("event_failed name=$eventName session=${identity.sessionId} attempt=${identity.attemptId}", failure)
            throw failure
        }
    }

    /** Atomically records real Detector evidence and accepts its Controller gate before downstream work starts. */
    fun acceptDetectorResultAndDispatch(
        identity: RecognitionSceneIdentity,
        detectorRun: FishDetectorEngine.DetectorRun,
        assessment: FishInputAssessment,
        acceptedAtUptimeMs: Long,
    ): RecognitionDetectorAcceptedReceipt? {
        val photoIdentity = identity.photoIdentity ?: return null
        val primary = assessment.primary ?: return null
        if (!assessment.isClassifierEligible || !identity.photoIdentityMatchesFields() || !photoIdentity.isValid() ||
            photoIdentity.photoId != identity.imageId || photoIdentity.canonicalPixelSha256 != identity.photoSha256 ||
            photoIdentity.photoContentVersion != identity.photoContentVersion ||
            detectorRun.modelVersion.isBlank() || !detectorRun.onnxSha256.matches(SHA256) ||
            !primary.box.isValidNormalized() || !primary.confidence.isFinite() || primary.confidence !in 0f..1f ||
            detectorRun.detections.none { it.matches(primary) }
        ) return null

        val outputSha256 = detectorRun.detections.canonicalSha256()
        val receipt = RecognitionDetectorAcceptedReceipt(
            identity = identity,
            detectorModelId = FishDetectorEngine.MODEL_FAMILY,
            detectorModelVersion = detectorRun.modelVersion,
            detectorModelSha256 = detectorRun.onnxSha256,
            bbox = primary.box,
            confidence = primary.confidence,
            detectorOutputSha256 = outputSha256,
            acceptedAtUptimeMs = acceptedAtUptimeMs,
            receiptId = "${identity.attemptId}:DETECTOR_ACCEPTED:${outputSha256.take(16)}",
        )
        if (!receipt.isValid()) return null
        val accepted = dispatchSceneEvent(identity, "DETECTOR_ACCEPTED") {
            if (!sessionStore.recordDetectorAcceptedReceipt(attemptKey, receipt)) {
                false
            } else {
                controller.onDetectorTargetAvailable(true, identity)
                controller.modelGates.detector == SceneResourceState.READY
            }
        } == true
        if (!accepted) return null
        val acceptedReceipt = sessionStore.snapshot?.detectorAcceptedReceipt
            ?.takeIf { it.sameDetectorEvidence(receipt) } ?: return null
        logInfo(
            "event=DETECTOR_ACCEPTED sessionId=${identity.sessionId} attemptId=${identity.attemptId} " +
                "imageId=${identity.imageId} photoSha256=${identity.photoSha256} receiptId=${acceptedReceipt.receiptId} " +
                "modelId=${acceptedReceipt.detectorModelId} modelVersion=${acceptedReceipt.detectorModelVersion} " +
                "modelSha256=${acceptedReceipt.detectorModelSha256} bbox=${acceptedReceipt.bbox} confidence=${acceptedReceipt.confidence} " +
                "outputSha256=${acceptedReceipt.detectorOutputSha256} acceptedAtUptimeMs=${acceptedReceipt.acceptedAtUptimeMs}",
        )
        return acceptedReceipt
    }

    fun <T> dispatchSessionStoreEvent(eventName: String, operation: () -> T): T? {
        logOrchestratorEvent("ORCHESTRATOR_EVENT_RECEIVED", currentSceneIdentity(), eventName)
        if (!mainThreadGuard.isMainThread() || !attemptIsCurrent()) {
            logWarning("store_event_rejected name=$eventName reason=STALE_ATTEMPT attempt=${attemptKey.recognitionAttemptId}")
            return null
        }
        val decisionBefore = sessionStore.snapshot?.takeIf { it.matches(attemptKey) }?.revealDecision
        return try {
            operation().also {
                logDebug("store_event_dispatched name=$eventName session=${attemptKey.recognitionSessionId} " +
                    "attempt=${attemptKey.recognitionAttemptId}")
                reconcileBusinessState(eventName, decisionBefore)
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
            setModelBranchStatus(RecognitionModelBranch.DECODER, RecognitionModelBranchStatus.FAILED)
            throw StaleRecognitionAttemptException("DECODER_PREREQUISITES_NOT_VALID:$rejection")
        }
        return executeModelBoundaryInternal(identity, RecognitionModelBranch.DECODER, decoderEvidenceValidated = true, operation)
    }

    fun modelBranchStatus(branch: RecognitionModelBranch): RecognitionModelBranchStatus =
        modelBranchStatusFlow(branch).value

    /** Waits for the independent Classifier and Encoder branches to finish before Decoder admission. */
    suspend fun awaitModelBranchesReady(
        identity: RecognitionSceneIdentity,
        branches: Set<RecognitionModelBranch>,
        timeoutMs: Long,
    ) {
        require(branches.isNotEmpty() && timeoutMs > 0L)
        if (!identityMatches(identity)) throw StaleRecognitionAttemptException("STALE_ATTEMPT_BEFORE_DECODER_BRANCH_WAIT")
        try {
            withTimeout(timeoutMs) {
                coroutineScope {
                    branches.map { branch ->
                        async {
                            val terminal = modelBranchStatusFlow(branch).first {
                                it == RecognitionModelBranchStatus.READY ||
                                    it == RecognitionModelBranchStatus.FAILED ||
                                    it == RecognitionModelBranchStatus.TIMED_OUT
                            }
                            if (terminal != RecognitionModelBranchStatus.READY) {
                                throw StaleRecognitionAttemptException(
                                    "DECODER_PREREQUISITE_BRANCH_NOT_READY:${branch.name}:${terminal.name}",
                                )
                            }
                        }
                    }.awaitAll()
                }
            }
        } catch (timeout: TimeoutCancellationException) {
            throw StaleRecognitionAttemptException("DECODER_PREREQUISITE_BRANCH_WAIT_TIMED_OUT")
        }
        if (!identityMatches(identity) || attemptDeadline?.isExpired(monotonicClock.uptimeMillis()) == true) {
            throw StaleRecognitionAttemptException("ATTEMPT_DEADLINE_EXPIRED_AFTER_DECODER_BRANCH_WAIT")
        }
    }

    /** Saves the real tensor receipt while its model branch is RUNNING. */
    fun recordModelOutputEvidence(
        branch: RecognitionModelBranch,
        evidence: RecognitionModelOutputEvidence,
    ): Boolean {
        if (branch !in setOf(RecognitionModelBranch.CLASSIFIER, RecognitionModelBranch.VISION_ENCODER) ||
            modelBranchStatus(branch) != RecognitionModelBranchStatus.RUNNING ||
            !identityMatches(evidence.identity) || !evidence.ready || evidence.modelId.isBlank() ||
            !evidence.modelSha256.isSha256() || !evidence.outputContentSha256.isSha256()
        ) return false
        modelOutputEvidence[branch] = evidence
        return true
    }

    fun modelOutputEvidence(
        branch: RecognitionModelBranch,
        identity: RecognitionSceneIdentity,
    ): RecognitionModelOutputEvidence? = modelOutputEvidence[branch]?.takeIf {
        it.identity == identity && identityMatches(identity) && it.ready &&
            it.modelSha256.isSha256() && it.outputContentSha256.isSha256()
    }

    private fun modelBranchStatusFlow(branch: RecognitionModelBranch): MutableStateFlow<RecognitionModelBranchStatus> =
        modelBranchStatuses.computeIfAbsent(branch) { MutableStateFlow(RecognitionModelBranchStatus.WAITING) }

    private fun setModelBranchStatus(branch: RecognitionModelBranch, status: RecognitionModelBranchStatus) {
        modelBranchStatusFlow(branch).value = status
    }

    private suspend fun <T> executeModelBoundaryInternal(
        identity: RecognitionSceneIdentity,
        branch: RecognitionModelBranch,
        decoderEvidenceValidated: Boolean,
        operation: suspend () -> T,
    ): T {
        logOrchestratorEvent("ORCHESTRATOR_EVENT_RECEIVED", identity, "MODEL_${branch.name}")
        if (!identityMatches(identity)) {
            setModelBranchStatus(branch, RecognitionModelBranchStatus.FAILED)
            throw StaleRecognitionAttemptException("STALE_ATTEMPT_BEFORE_${branch.name}")
        }
        if (branch in setOf(
                RecognitionModelBranch.CLASSIFIER,
                RecognitionModelBranch.VISION_ENCODER,
                RecognitionModelBranch.SLIMSAM,
                RecognitionModelBranch.DECODER,
            ) && controller.modelGates.detector != SceneResourceState.READY
        ) {
            setModelBranchStatus(branch, RecognitionModelBranchStatus.FAILED)
            throw StaleRecognitionAttemptException("DETECTOR_NOT_VALID_BEFORE_${branch.name}")
        }
        if (branch == RecognitionModelBranch.DECODER && !decoderEvidenceValidated) {
            setModelBranchStatus(branch, RecognitionModelBranchStatus.FAILED)
            throw StaleRecognitionAttemptException("DECODER_ADMISSION_EVIDENCE_REQUIRED")
        }
        if (attemptDeadline?.isExpired(monotonicClock.uptimeMillis()) == true) {
            setModelBranchStatus(branch, RecognitionModelBranchStatus.TIMED_OUT)
            throw StaleRecognitionAttemptException("ATTEMPT_DEADLINE_EXPIRED_BEFORE_${branch.name}")
        }
        val statusFlow = modelBranchStatusFlow(branch)
        val alreadyClaimed = synchronized(statusFlow) {
            val prior = statusFlow.value
            if (prior == RecognitionModelBranchStatus.WAITING) {
                statusFlow.value = RecognitionModelBranchStatus.RUNNING
                false
            } else {
                true
            }
        }
        if (alreadyClaimed) {
            throw StaleRecognitionAttemptException(
                "MODEL_BRANCH_ALREADY_CLAIMED:${branch.name}:${modelBranchStatus(branch).name}",
            )
        }
        return try {
            val result = modelExecutionBoundary?.execute(identity, branch, operation) ?: operation()
            if (branch == RecognitionModelBranch.CLASSIFIER && result is RecognitionPrediction) {
                check(recordClassifierOutputEvidence(identity, result)) {
                    "CLASSIFIER_OUTPUT_RECEIPT_INVALID_FOR_ACTIVE_ATTEMPT"
                }
            }
            if (!identityMatches(identity) || attemptDeadline?.isExpired(monotonicClock.uptimeMillis()) == true) {
                setModelBranchStatus(branch, RecognitionModelBranchStatus.TIMED_OUT)
                throw StaleRecognitionAttemptException("LATE_${branch.name}_RESULT_REJECTED")
            }
            setModelBranchStatus(branch, RecognitionModelBranchStatus.READY)
            result
        } catch (failure: Throwable) {
            setModelBranchStatus(branch, if (failure is TimeoutCancellationException ||
                attemptDeadline?.isExpired(monotonicClock.uptimeMillis()) == true
            ) RecognitionModelBranchStatus.TIMED_OUT else RecognitionModelBranchStatus.FAILED)
            throw failure
        }
    }

    private fun recordClassifierOutputEvidence(
        identity: RecognitionSceneIdentity,
        prediction: RecognitionPrediction,
    ): Boolean {
        val input = prediction.classifierInputReceipt ?: return false
        val output = prediction.classifierOutputReceipt ?: return false
        val canonicalPhotoSha256 = identity.photoSha256 ?: return false
        val exactReceiptIdentity = listOf(input, output).all { receipt ->
            receipt.isValid() && receipt.recognitionSessionId == identity.sessionId &&
                receipt.attemptId == identity.attemptId && receipt.photoId == identity.imageId &&
                receipt.canonicalPixelSha256 == canonicalPhotoSha256
        }
        if (!exactReceiptIdentity || input.inferenceId != output.inferenceId ||
            input.modelIdentity != output.modelIdentity ||
            prediction.modelSha256 != output.modelIdentity.runtimeVerifiedModelSha256 ||
            prediction.modelVersion != output.modelIdentity.modelId
        ) return false
        return recordModelOutputEvidence(
            RecognitionModelBranch.CLASSIFIER,
            RecognitionModelOutputEvidence(
                identity = identity,
                modelId = output.modelIdentity.modelId,
                modelSha256 = output.modelIdentity.runtimeVerifiedModelSha256,
                outputContentSha256 = output.contentHash,
                ready = true,
            ),
        )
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

    private fun List<FishDetection>.canonicalSha256(): String {
        val canonical = sortedWith(
            compareBy<FishDetection>({ it.className }, { it.box.x1 }, { it.box.y1 }, { it.box.x2 }, { it.box.y2 }, { it.confidence }),
        ).joinToString("|") { detection ->
            "${detection.className}:${detection.box.x1}:${detection.box.y1}:" +
                "${detection.box.x2}:${detection.box.y2}:${detection.confidence}"
        }
        return java.security.MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun FishDetection.matches(primary: FishDetection): Boolean =
        className.equals(primary.className, ignoreCase = true) &&
            kotlin.math.abs(box.x1 - primary.box.x1) <= DETECTOR_FLOAT_TOLERANCE &&
            kotlin.math.abs(box.y1 - primary.box.y1) <= DETECTOR_FLOAT_TOLERANCE &&
            kotlin.math.abs(box.x2 - primary.box.x2) <= DETECTOR_FLOAT_TOLERANCE &&
            kotlin.math.abs(box.y2 - primary.box.y2) <= DETECTOR_FLOAT_TOLERANCE &&
            kotlin.math.abs(confidence - primary.confidence) <= DETECTOR_FLOAT_TOLERANCE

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
        decisionBefore: RecognitionRevealDecisionState? = null,
        decisionAfter: RecognitionRevealDecisionState? = null,
    ) {
        val active = identity ?: currentSceneIdentity()
        val sessionId = active?.sessionId ?: attemptKey.recognitionSessionId
        val attemptId = active?.attemptId ?: attemptKey.recognitionAttemptId
        val imageId = active?.imageId ?: "UNAVAILABLE"
        val photoSha256 = active?.photoSha256 ?: "UNAVAILABLE"
        val controllerRevision = controller.resultHandoffTransactionRevision()
        val storeRevision = sessionStore.resultHandoffTransactionRevision()
        val state = sessionStore.snapshot?.takeIf { it.matches(attemptKey) }
        val mask = state?.subjectResult
        val contour = state?.subjectGeometry?.contour
        val pStarGate = gatePort?.snapshot?.invoke(RecognitionGateId.MASK_CONTOUR_PSTAR)
        val committed = state?.committedResultSnapshot
        logInfo(
            "event=$eventName sessionId=$sessionId attemptId=$attemptId imageId=$imageId " +
                "photoSha256=$photoSha256 eventSequence=$eventSequence substage=$substage " +
                "transactionId=$transactionId payloadHash=$payloadHash controllerRevision=$controllerRevision " +
                "storeRevision=$storeRevision eventTimestamp=$eventTimestamp resultStatus=$resultStatus " +
                "decisionBefore=${decisionBefore ?: state?.revealDecision} " +
                "decisionAfter=${decisionAfter ?: state?.revealDecision} deliveryMode=${state?.deliveryMode} " +
                "maskStatus=${mask?.status} maskSha256=${mask?.maskSha256} " +
                "contourStatus=${if (contour.isNullOrEmpty()) "UNAVAILABLE" else if (contour.last().closesContour) "CLOSED" else "OPEN"} " +
                "pStarState=${state?.pStarPathState} fishPathId=${state?.fishPathSnapshot?.fishPathId} " +
                "orbOnlyPathId=${state?.orbOnlyReturnPathSnapshot?.pathId} gateId=${pStarGate?.gateId} " +
                "gateStart=${pStarGate?.startedAtUptimeMs} gateDeadline=${pStarGate?.deadlineUptimeMs} " +
                "gateTerminalStatus=${pStarGate?.status} snapshotId=${committed?.snapshotId} " +
                "snapshotHash=${committed?.contentHash} " +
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
        private const val DETECTOR_FLOAT_TOLERANCE = 0.0001f
        private val SHA256 = Regex("(?i)^[a-f0-9]{64}$")
    }
}

class StaleRecognitionAttemptException(message: String) : IllegalStateException(message)
