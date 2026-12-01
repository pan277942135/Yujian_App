package com.yujian.ai.ui.waterlight.core

import com.yujian.ai.ai.RecognitionPhase
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphReadiness
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphReadinessContract
import com.yujian.ai.ui.recognition.reveal.RecognitionOrbCoreDissolveContract
import com.yujian.ai.ui.recognition.reveal.RecognitionOrbCoreDissolveReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffEvent
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffContract
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffTransaction
import com.yujian.ai.ui.recognition.reveal.RecognitionControllerResultPreparedToken
import com.yujian.ai.ui.recognition.reveal.RecognitionControllerSceneOwnerPreparedToken
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffEndpointState
import com.yujian.ai.ui.recognition.reveal.RecognitionResultInfoRenderContract
import com.yujian.ai.ui.recognition.reveal.RecognitionResultStableRenderContract
import com.yujian.ai.ui.recognition.reveal.RECOGNITION_RESULT_HANDOFF_EVENT_CONSUMER
import com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionGate
import java.security.MessageDigest

enum class EnergyEventRejectionReason {
    EVENT_CONTRACT_INVALID,
    EVENT_STAGE_MISMATCH,
    EVENT_SEQUENCE_MISMATCH,
    EVENT_TIMESTAMP_MISMATCH,
    EVENT_GEOMETRY_MISMATCH,
    EVENT_PATH_PENDING,
    EVENT_PATH_INVALID,
    EVENT_MASK_IDENTITY_MISMATCH,
    EVENT_PSTAR_BIND_MISMATCH,
    EVENT_DUPLICATE,
    EVENT_NOT_AT_STAGE_COMPLETION,
    EVENT_IDENTITY_MISMATCH,
    EVENT_INVALID,
    EVENT_RETURN_RENDER_RECEIPT_MISSING,
    EVENT_RETURN_RENDER_RECEIPT_MISMATCH,
}

data class EnergyEventAcceptanceResult(
    val accepted: Boolean,
    val rejectionReason: EnergyEventRejectionReason? = null,
)

data class EnergyEventRejectionDiagnostic(
    val event: EnergyEvent,
    val reason: EnergyEventRejectionReason,
    val stageProgress: Float,
    val modelGates: RecognitionSceneModelGates,
)

/**
 * The single owner of scene stage, stage-local time, playback controls and model/geometry gates.
 * Screens and renderers only sample frames from this controller; none of them infer a production
 * stage from an absolute elapsed timestamp.
 */
class RecognitionSceneAnimationController(
    private val minVisibleMs: Map<RecognitionSceneStage, Long> = DEFAULT_MIN_VISIBLE_MS,
) {
    var mode: ScenePlaybackMode = ScenePlaybackMode.AUTO
        private set
    var paused: Boolean = false
        private set
    var currentStage: RecognitionSceneStage = RecognitionSceneStage.PHOTO_STABLE
        private set
    var previewCompleted: Boolean = false
        private set

    private var identity: RecognitionSceneIdentity? = null
    private var photoFirstFrameCommitted = false
    private var photoFirstFrameReceiptAccepted = false
    private var firstFrameCommittedTimestampMs: Long? = null
    private var sceneStartedAtMs = UNSET
    private var sceneElapsedBeforePauseMs = 0L
    private var sceneClockStartedAtMs: Long? = null
    private var stageStartedAtMs = UNSET
    private var stageElapsedBeforePauseMs = 0L
    private var previewStartedAtMs: Long? = null
    private var previewElapsedBeforePauseMs = 0L
    private var diagnosticAuto = false
    private var autoElapsedBeforePauseMs = 0L
    private var autoStartedAtMs: Long? = null
    private var resultGeometryVersions: Set<Long> = emptySet()
    private var eventSequence = 0L
    private var lastAcceptedEventSequence = 0L
    private var lastAcceptedEventTimestampMs = 0L
    private val acceptedEnergyEvents = mutableSetOf<String>()
    private val acceptedEnergyEventTrace = mutableListOf<EnergyEvent>()
    private val pendingEnergyPathRenderReceipts = linkedMapOf<String, Pair<EnergyEvent, RecognitionEnergyPathRenderReceipt>>()
    private val completedEnergyPathRenderEventIds = mutableSetOf<String>()
    private val acceptedResultHandoffEvents = mutableListOf<RecognitionResultHandoffEvent>()
    private val completedResultHandoffSubstages = mutableSetOf<ResultHandoffSubstage>()
    private var lastResultHandoffEventSequence = 0L
    private var lastResultHandoffTimestampMs = 0L
    private var resultTransactionRevision = 0L
    private var resultTransactionTokenSequence = 0L
    private var resultTransactionInDoubt = false
    private var committedResultSnapshotId: String? = null
    private var committedResultSnapshotContentHash: String? = null
    private val preparedResultTransactions = linkedMapOf<String, PendingResultTransaction>()
    private val acceptedResultTransactionPayloads = linkedMapOf<String, String>()
    private val resultGateReceiptOutbox = linkedMapOf<String, RecognitionGateProducerEvent>()
    private val publishedResultTransactions = mutableSetOf<String>()
    private val stageTimeline = mutableListOf<RecognitionSceneStageTraceEntry>()
    private var stageGateWaitStartedAtMs: Long? = null
    private var stageGateWaitReason: String? = null
    private var stageEventObserver: ((RecognitionSceneStageEvent) -> Unit)? = null
    private var gateProducerObserver: ((RecognitionGateProducerEvent) -> Boolean)? = null
    private var stageAdvanceAuthorizer: ((RecognitionSceneStage, Long) -> Boolean)? = null
    private var stageAdvanceBlockReasonProvider: ((RecognitionSceneStage, Long) -> String?)? = null
    private var lastObservedGeometryVersion = 0L
    var resultSceneStable: Boolean = false
        private set
    private var resultSceneOwnerTransferReceiptId: String? = null

    private enum class ResultTransactionPhase { PREPARED, COMMITTED, COMPENSATED, ABORTED }

    private data class ResultTransactionState(
        val acceptedEvents: List<RecognitionResultHandoffEvent>,
        val completedSubstages: Set<ResultHandoffSubstage>,
        val lastSequence: Long,
        val lastTimestampMs: Long,
        val glyphReadiness: RecognitionGlyphReadiness,
        val resultSceneStable: Boolean,
        val eventSequence: Long,
        val snapshotId: String?,
        val snapshotContentHash: String?,
    )

    private data class PendingResultTransaction(
        val token: RecognitionControllerResultPreparedToken,
        val transaction: RecognitionResultHandoffTransaction,
        val before: ResultTransactionState,
        var phase: ResultTransactionPhase = ResultTransactionPhase.PREPARED,
        var committedRevision: Long? = null,
        var stageClosed: Boolean = false,
    )

    private data class PendingSceneOwnerTransfer(
        val token: RecognitionControllerSceneOwnerPreparedToken,
        val receipt: RecognitionSceneOwnerTransferReceipt,
        val beforeReceiptId: String?,
        val beforeEventSequence: Long,
        var committedRevision: Long? = null,
        var compensated: Boolean = false,
    )

    private val preparedSceneOwnerTransfers = linkedMapOf<String, PendingSceneOwnerTransfer>()

    /** Immutable readout for integration evidence; only controller-accepted events are exposed. */
    fun acceptedEnergyEventsSnapshot(): List<EnergyEvent> = acceptedEnergyEventTrace.toList()
    fun acceptedResultHandoffEventsSnapshot(): List<RecognitionResultHandoffEvent> = acceptedResultHandoffEvents.toList()
    fun completedResultHandoffSubstagesSnapshot(): Set<ResultHandoffSubstage> = completedResultHandoffSubstages.toSet()
    fun stageTimelineSnapshot(): List<RecognitionSceneStageTraceEntry> = stageTimeline.toList()
    fun setStageEventObserver(observer: ((RecognitionSceneStageEvent) -> Unit)?) {
        stageEventObserver = observer
    }
    fun setGateProducerObserver(observer: ((RecognitionGateProducerEvent) -> Boolean)?) {
        gateProducerObserver = observer
    }
    fun setStageAdvanceAuthorizer(authorizer: ((RecognitionSceneStage, Long) -> Boolean)?) {
        stageAdvanceAuthorizer = authorizer
    }
    fun setStageAdvanceBlockReasonProvider(provider: ((RecognitionSceneStage, Long) -> String?)?) {
        stageAdvanceBlockReasonProvider = provider
    }

    /** A blocking Gate failure terminates the current production attempt; it never advances it. */
    fun onGateFailure(gateId: RecognitionGateId?, failureCode: String, nowMs: Long): Boolean {
        if (failureCode.isBlank() || failed) return false
        val spec = gateId?.let(RecognitionGateDeadlinePolicyV1.specs::get)
        if (spec?.action == RecognitionGateFailureAction.EVIDENCE_ONLY) return false
        failed = true
        emitStageEvent(
            action = RecognitionSceneStageEventAction.BLOCKED,
            stage = currentStage,
            nowMs = nowMs,
            progress = stageProgress(nowMs),
            waitingReason = failureCode,
        )
        return true
    }
    fun firstFrameCommittedTimestampMs(): Long? = firstFrameCommittedTimestampMs
    fun resultGeometryVersionsSnapshot(): Set<Long> = resultGeometryVersions.toSet()
    fun resultGeometryIsReady(): Boolean = resultGeometryState == SceneGeometryState.READY
    fun sceneComplete(): Boolean = RecognitionSceneCompletionContract.isComplete(
        opticalResidueComplete = residueSettleComplete,
        completedResultHandoffEvents = completedResultHandoffSubstages,
        resultSceneStable = resultSceneStable,
    )

    private var detectorReady = false
    private var classifierReady = false
    private var slimSamTerminal = false
    private var slimSamFailed = false
    private var maskTerminalState = RecognitionMaskTerminalState.PENDING
    private var maskTerminalSignature: String? = null
    private var maskTrusted = false
    private var contourValid = false
    private var contourClosed = false
    private var orbAnchorReady = false
    private var releasePathReady = false
    private var perimeterArrivalPresented = false
    private var perimeterArrivalPathReady = false
    private var perimeterArrivalPathId: String? = null
    private var perimeterArrivalGeometryVersion: Long? = null
    private var perimeterArrivalPathGeometry: WaterLightPathGeometry? = null
    private var photoTransformReady = false
    private var activePhotoGeometryVersion: Long? = null
    private var activePhotoViewportIdentity: String? = null
    private var cachedPhotoGeometry: CachedPhotoGeometry? = null
    private var cachedOrbAnchor: CachedOrbAnchor? = null
    private var acceptedPhotoGeometryContentHash: String? = null
    private var acceptedOrbAnchorContentHash: String? = null
    private var activeMaskSha256: String? = null
    private var activeMaskVersion: Long? = null
    private var activeMaskGeometryVersion: Long? = null
    private var activeMaskContactPointNormalizedSource: WaterLightPathPoint? = null
    private var activeFishContactPathId: String? = null
    private var fishContactPathId: String? = null
    private var fishPathSnapshot: RecognitionSnapshot? = null
    private var preparedFishPathSnapshot: RecognitionSnapshot? = null
    private var orbOnlyReturnPathSnapshot: RecognitionOrbOnlyReturnPathSnapshot? = null
    private var revealDecisionState = RecognitionRevealDecisionState.WAITING_BOTH
    private var fishContactPathReady = false
    private var fishPathBindingStatus = RecognitionFishPathBindingStatus.WAITING_FOR_PHOTO_GEOMETRY
    private val contourRenderReceipts = mutableMapOf<RecognitionSceneStage, RecognitionContourRenderReceipt>()
    private var lastContourDrawPassSequence = 0L
    private var fishGoldComplete = false
    private var orbReturnComplete = false
    private var orbReturnRenderReceipt: RecognitionOrbReturnRenderReceipt? = null
    private var orbToGlyphComplete = false
    private var orbCoreDissolveReceipt: RecognitionOrbCoreDissolveReceipt? = null
    private var glyphRevealComplete = false
    private var glyphReadiness = RecognitionGlyphReadiness()
    private var residueSettleComplete = false
    private var resultGeometryState = SceneGeometryState.PENDING
    private var residueRenderReceipt: RecognitionResidueRenderReceipt? = null
    private var failed = false

    private data class CachedPhotoGeometry(
        val identity: RecognitionSceneIdentity,
        val geometryVersion: Long,
        val measuredAtUptimeMs: Long,
        val sourceEventId: String,
        val viewportIdentity: String,
    )

    private data class CachedOrbAnchor(
        val identity: RecognitionSceneIdentity,
        val geometryVersion: Long,
        val centerX: Float,
        val centerY: Float,
        val radiusPx: Float,
        val viewportIdentity: String,
        val measuredAtUptimeMs: Long,
        val sourceEventId: String,
        val contentHash: String,
    )

    var lastRejectedEnergyEvent: EnergyEventRejectionDiagnostic? = null
        private set

    val modelGates: RecognitionSceneModelGates
        get() = RecognitionSceneModelGates(
            detector = when {
                detectorReady -> SceneResourceState.READY
                failed -> SceneResourceState.FAILED
                else -> SceneResourceState.WAITING
            },
            classifier = if (classifierReady) SceneResourceState.READY else if (failed) SceneResourceState.FAILED else SceneResourceState.WAITING,
            slimSam = when {
                maskTrusted -> SceneMaskState.TRUSTED
                maskTerminalState in setOf(
                    RecognitionMaskTerminalState.FAILED,
                    RecognitionMaskTerminalState.TIMED_OUT,
                    RecognitionMaskTerminalState.CANCELLED,
                ) -> SceneMaskState.FAILED
                maskTerminalState == RecognitionMaskTerminalState.READY_UNTRUSTED -> SceneMaskState.UNTRUSTED
                else -> SceneMaskState.PENDING
            },
            mask = when {
                maskTrusted -> SceneMaskState.TRUSTED
                maskTerminalState in setOf(
                    RecognitionMaskTerminalState.FAILED,
                    RecognitionMaskTerminalState.TIMED_OUT,
                    RecognitionMaskTerminalState.CANCELLED,
                ) -> SceneMaskState.FAILED
                maskTerminalState == RecognitionMaskTerminalState.READY_UNTRUSTED -> SceneMaskState.UNTRUSTED
                detectorReady -> SceneMaskState.PENDING
                else -> SceneMaskState.NONE
            },
            maskTerminalState = maskTerminalState,
            geometry = resultGeometryState,
            runState = when {
                failed -> SceneRunState.FAILED
                sceneComplete() -> SceneRunState.COMPLETE
                paused -> SceneRunState.PAUSED
                !photoFirstFrameCommitted -> SceneRunState.WAITING
                mode == ScenePlaybackMode.AUTO && waitingReason() != null -> SceneRunState.WAITING
                else -> SceneRunState.RUNNING
            },
            waitingReason = waitingReason(),
        )

    /** Begin a fresh PhotoSession timeline. Normal application sessions always use event-gated AUTO. */
    fun beginNewSession(
        identity: RecognitionSceneIdentity,
        @Suppress("UNUSED_PARAMETER") debugBuild: Boolean,
        nowMs: Long,
    ) {
        this.identity = identity
        resetClockState(nowMs)
        photoFirstFrameCommitted = false
        photoFirstFrameReceiptAccepted = false
        firstFrameCommittedTimestampMs = null
        sceneStartedAtMs = UNSET
        sceneElapsedBeforePauseMs = 0L
        sceneClockStartedAtMs = null
        stageStartedAtMs = UNSET
        mode = ScenePlaybackMode.AUTO
        currentStage = RecognitionSceneStage.PHOTO_STABLE
        paused = false
        previewCompleted = false
        diagnosticAuto = false
    }

    /** Compatibility reset for deterministic unit fixtures; production uses beginNewSession. */
    fun reset(nowMs: Long) {
        identity = null
        resetClockState(nowMs)
        photoFirstFrameCommitted = true
        photoFirstFrameReceiptAccepted = false
        firstFrameCommittedTimestampMs = nowMs
        sceneStartedAtMs = nowMs
        sceneClockStartedAtMs = nowMs.takeIf { !paused }
        stageStartedAtMs = nowMs
        mode = ScenePlaybackMode.AUTO
    }

    fun cancelSession() {
        identity = null
        resetClockState(0L)
        photoFirstFrameCommitted = false
        photoFirstFrameReceiptAccepted = false
        firstFrameCommittedTimestampMs = null
        sceneStartedAtMs = UNSET
        stageStartedAtMs = UNSET
        mode = ScenePlaybackMode.AUTO
    }

    /** Starts the scene clock after Android commits the current source-photo frame to its surface. */
    fun markPhotoFirstFrameCommitted(
        currentIdentity: RecognitionSceneIdentity,
        nowMs: Long,
    ): Boolean {
        if (!isCurrent(currentIdentity) || photoFirstFrameCommitted) return false
        photoFirstFrameCommitted = true
        firstFrameCommittedTimestampMs = nowMs
        sceneStartedAtMs = nowMs
        stageStartedAtMs = nowMs
        stageGateWaitStartedAtMs = null
        stageGateWaitReason = null
        previewStartedAtMs = nowMs.takeIf { mode == ScenePlaybackMode.MANUAL && !paused }
        if (!paused) sceneClockStartedAtMs = nowMs
        bumpEventSequence()
        emitStageEvent(
            action = RecognitionSceneStageEventAction.ENTERED,
            stage = RecognitionSceneStage.PHOTO_STABLE,
            nowMs = nowMs,
            progress = 0f,
            waitingReason = null,
        )
        photoFirstFrameReceiptAccepted = emitGateProducerReceipt(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            sourceEvent = "PHOTO_FRAME_COMMITTED",
            stage = RecognitionSceneStage.PHOTO_STABLE,
            kfId = "KF02",
            contentHash = currentIdentity.photoSha256,
            nowMs = nowMs,
        )
        return true
    }

    /** True only after the production Gate tracker accepts the real frame-commit receipt. */
    fun photoFirstFrameReceiptAccepted(): Boolean = photoFirstFrameReceiptAccepted

    /** Compatibility alias for older deterministic fixtures; production calls the commit API. */
    @Deprecated("Use markPhotoFirstFrameCommitted; draw submission is not physical presentation")
    fun markPhotoFirstFramePresented(
        currentIdentity: RecognitionSceneIdentity,
        nowMs: Long,
    ): Boolean = markPhotoFirstFrameCommitted(currentIdentity, nowMs)

    /** Prepare 01/13 without starting its local 3s until the real photo frame arrives. */
    fun prepareInitialStepPreview() {
        mode = ScenePlaybackMode.MANUAL
        currentStage = RecognitionSceneStage.PHOTO_STABLE
        paused = false
        previewCompleted = false
        previewStartedAtMs = null
        previewElapsedBeforePauseMs = 0L
        diagnosticAuto = false
        autoStartedAtMs = null
        autoElapsedBeforePauseMs = 0L
        resultGeometryVersions = emptySet()
        sceneClockStartedAtMs = null
        bumpEventSequence()
    }

    fun startPreparedStepPreview(nowMs: Long) {
        if (mode != ScenePlaybackMode.MANUAL || paused || previewCompleted || previewStartedAtMs != null) return
        if (!photoFirstFrameCommitted) return
        previewStartedAtMs = nowMs
        if (sceneStartedAtMs == UNSET) sceneStartedAtMs = nowMs
        if (stageStartedAtMs == UNSET) stageStartedAtMs = nowMs
    }

    fun onPipelinePhase(
        phase: RecognitionPhase,
        nowMs: Long,
        hasRealFishFocus: Boolean = false,
        currentIdentity: RecognitionSceneIdentity? = null,
    ) {
        if (!isCurrent(currentIdentity)) return
        when (phase) {
            RecognitionPhase.DETECTING -> detectorReady = detectorReady || hasRealFishFocus
            RecognitionPhase.OUTLINE,
            RecognitionPhase.CLASSIFYING -> detectorReady = detectorReady || hasRealFishFocus
            RecognitionPhase.RESULT -> {
                classifierReady = true
                detectorReady = detectorReady || hasRealFishFocus
            }
            RecognitionPhase.FAILURE -> failed = true
            RecognitionPhase.CAPTURED -> Unit
        }
        if (stageStartedAtMs == UNSET && photoFirstFrameCommitted) stageStartedAtMs = nowMs
    }

    fun onDetectorTargetAvailable(ready: Boolean, currentIdentity: RecognitionSceneIdentity? = null) {
        if (isCurrent(currentIdentity)) detectorReady = ready
    }

    fun onPhotoTransformAvailable(
        ready: Boolean,
        currentIdentity: RecognitionSceneIdentity? = null,
        geometryVersion: Long? = null,
        measuredAtUptimeMs: Long = lastNowMs,
        submittedAtUptimeMs: Long = lastNowMs,
        viewportIdentity: String? = null,
        sourceEventId: String? = null,
    ) {
        if (!isCurrent(currentIdentity)) return
        // Geometry versions use the positive fingerprint namespace; zero is unmeasured.
        val acceptedVersion = geometryVersion?.takeIf { it > 0L }
        val nextReady = ready && (geometryVersion == null || acceptedVersion != null)
        if (!nextReady) {
            photoTransformReady = false
            cachedPhotoGeometry = null
            cachedOrbAnchor = null
            acceptedPhotoGeometryContentHash = null
            acceptedOrbAnchorContentHash = null
            activePhotoViewportIdentity = null
            orbOnlyReturnPathSnapshot = null
            perimeterArrivalPathReady = false
            perimeterArrivalPathId = null
            perimeterArrivalPathGeometry = null
            perimeterArrivalGeometryVersion = null
            perimeterArrivalPresented = false
            if (activePhotoGeometryVersion != null) {
                activePhotoGeometryVersion = null
                invalidateMaskContactPath()
            }
            return
        }
        val normalizedViewportIdentity = viewportIdentity?.takeIf(String::isNotBlank)
        val geometryChanged = activePhotoGeometryVersion != acceptedVersion ||
            activePhotoViewportIdentity != normalizedViewportIdentity
        if (geometryChanged) {
            val priorAnchor = cachedOrbAnchor
            activePhotoGeometryVersion = acceptedVersion
            activePhotoViewportIdentity = normalizedViewportIdentity
            acceptedPhotoGeometryContentHash = null
            acceptedOrbAnchorContentHash = null
            cachedOrbAnchor = priorAnchor?.takeIf {
                it.geometryVersion == acceptedVersion &&
                    (normalizedViewportIdentity == null || it.viewportIdentity == normalizedViewportIdentity)
            }
            orbAnchorReady = false
            orbOnlyReturnPathSnapshot = null
            perimeterArrivalPathReady = false
            perimeterArrivalPathId = null
            perimeterArrivalPathGeometry = null
            perimeterArrivalGeometryVersion = null
            perimeterArrivalPresented = false
            invalidateMaskContactPath()
        }
        photoTransformReady = true
        val active = identity ?: return
        val geometryMeasurement = CachedPhotoGeometry(
            identity = active,
            geometryVersion = acceptedVersion ?: 0L,
            measuredAtUptimeMs = measuredAtUptimeMs.coerceAtLeast(0L),
            sourceEventId = sourceEventId?.takeIf(String::isNotBlank)
                ?: "PHOTO_TRANSFORM_MEASURED:${acceptedVersion ?: 0L}",
            viewportIdentity = normalizedViewportIdentity.orEmpty(),
        )
        cachedPhotoGeometry = geometryMeasurement
        // Layout may arrive before Android commits the first photo frame. Keep the measurement,
        // but never ARM or submit its receipt until PHOTO_FIRST_FRAME has been accepted.
        if (photoFirstFrameReceiptAccepted && acceptedVersion != null && normalizedViewportIdentity != null) {
            val geometryHash = sha256(
                "${active.sessionId}|${active.attemptId}|${active.imageId}|${active.photoSha256.orEmpty()}|" +
                    "$acceptedVersion|$normalizedViewportIdentity",
            )
            if (acceptedPhotoGeometryContentHash != geometryHash) {
                val accepted = emitGateProducerReceipt(
                    RecognitionGateId.PROCESSING_GEOMETRY,
                    sourceEvent = "${geometryMeasurement.sourceEventId}:MEASURED_AT:${geometryMeasurement.measuredAtUptimeMs}",
                    stage = currentStage,
                    kfId = "KF02",
                    geometryVersion = acceptedVersion,
                    contentHash = geometryHash,
                    viewportIdentity = normalizedViewportIdentity,
                    measurementKind = RecognitionGateMeasurementKind.LAYOUT_MEASUREMENT,
                    nowMs = submittedAtUptimeMs.coerceAtLeast(0L),
                    measuredAtMs = geometryMeasurement.measuredAtUptimeMs,
                )
                if (accepted) acceptedPhotoGeometryContentHash = geometryHash
            }
        }
        submitCachedOrbAnchorReceipt(submittedAtUptimeMs)
    }

    fun onOrbAnchorAvailable(
        ready: Boolean,
        currentIdentity: RecognitionSceneIdentity? = null,
        geometryVersion: Long? = activePhotoGeometryVersion,
        centerX: Float = Float.NaN,
        centerY: Float = Float.NaN,
        radiusPx: Float = Float.NaN,
        viewportIdentity: String? = null,
        measuredAtUptimeMs: Long = lastNowMs,
        submittedAtUptimeMs: Long = lastNowMs,
        sourceEventId: String? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity)) return false
        if (!ready) {
            cachedOrbAnchor = null
            orbAnchorReady = false
            return false
        }
        // Legacy deterministic fixtures have no production Gate observer. The real App always
        // installs one and therefore must provide a complete, geometry-bound measurement.
        if (gateProducerObserver == null) {
            orbAnchorReady = true
            return true
        }
        val active = identity ?: return false
        val normalizedViewport = viewportIdentity?.takeIf(String::isNotBlank) ?: return false
        if (geometryVersion == null || geometryVersion <= 0L ||
            (activePhotoGeometryVersion != null && geometryVersion != activePhotoGeometryVersion) ||
            (activePhotoViewportIdentity != null && activePhotoViewportIdentity != normalizedViewport) ||
            !centerX.isFinite() || !centerY.isFinite() || !radiusPx.isFinite() || radiusPx <= 0f
        ) {
            cachedOrbAnchor = null
            orbAnchorReady = false
            return false
        }
        val measuredAt = measuredAtUptimeMs.coerceAtLeast(0L)
        val origin = sourceEventId?.takeIf(String::isNotBlank)
            ?: "ORB_ANCHOR_LAYOUT_MEASURED:${active.attemptId}:$geometryVersion:$measuredAt"
        val contentHash = sha256(
            "${active.sessionId}|${active.attemptId}|${active.imageId}|${active.photoSha256.orEmpty()}|" +
                "$geometryVersion|${centerX.toRawBits()}|${centerY.toRawBits()}|${radiusPx.toRawBits()}|" +
                normalizedViewport,
        )
        cachedOrbAnchor = CachedOrbAnchor(
            identity = active,
            geometryVersion = geometryVersion,
            centerX = centerX,
            centerY = centerY,
            radiusPx = radiusPx,
            viewportIdentity = normalizedViewport,
            measuredAtUptimeMs = measuredAt,
            sourceEventId = origin,
            contentHash = contentHash,
        )
        return submitCachedOrbAnchorReceipt(submittedAtUptimeMs)
    }

    private fun submitCachedOrbAnchorReceipt(nowUptimeMs: Long): Boolean {
        if (currentStage != RecognitionSceneStage.ORB_WAKE || !photoTransformReady) return false
        if (gateProducerObserver == null) return orbAnchorReady
        val active = identity ?: return false
        val geometry = cachedPhotoGeometry ?: return false
        val anchor = cachedOrbAnchor ?: return false
        if (geometry.identity != active || anchor.identity != active ||
            geometry.geometryVersion <= 0L || geometry.geometryVersion != activePhotoGeometryVersion ||
            anchor.geometryVersion != geometry.geometryVersion ||
            geometry.viewportIdentity.isBlank() || anchor.viewportIdentity != geometry.viewportIdentity ||
            geometry.viewportIdentity != activePhotoViewportIdentity ||
            !anchor.centerX.isFinite() || !anchor.centerY.isFinite() ||
            !anchor.radiusPx.isFinite() || anchor.radiusPx <= 0f
        ) {
            orbAnchorReady = false
            return false
        }
        if (acceptedOrbAnchorContentHash == anchor.contentHash) {
            orbAnchorReady = true
            return true
        }
        val accepted = emitGateProducerReceipt(
            RecognitionGateId.ORB_ANCHOR,
            sourceEvent = "${anchor.sourceEventId}:MEASURED_AT:${anchor.measuredAtUptimeMs}",
            stage = RecognitionSceneStage.ORB_WAKE,
            kfId = "KF03",
            geometryVersion = anchor.geometryVersion,
            contentHash = anchor.contentHash,
            viewportIdentity = anchor.viewportIdentity,
            measurementKind = RecognitionGateMeasurementKind.LAYOUT_MEASUREMENT,
            nowMs = nowUptimeMs.coerceAtLeast(0L),
            measuredAtMs = anchor.measuredAtUptimeMs,
        )
        if (accepted) acceptedOrbAnchorContentHash = anchor.contentHash
        orbAnchorReady = accepted
        return accepted
    }

    fun onReleasePathAvailable(ready: Boolean, currentIdentity: RecognitionSceneIdentity? = null) {
        if (isCurrent(currentIdentity)) {
            releasePathReady = ready
        }
    }

    fun onPerimeterArrivalPresented(ready: Boolean, currentIdentity: RecognitionSceneIdentity? = null) {
        if (isCurrent(currentIdentity)) {
            perimeterArrivalPresented = ready
        }
    }

    /** Accept only a full-path frame that passed the GLES draw and EGL swap for this Attempt. */
    fun onEnergyPathRenderComplete(
        event: EnergyEvent,
        receipt: RecognitionEnergyPathRenderReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity)) return false
        val active = identity ?: return false
        if (currentStage != event.stage ||
            !RecognitionEnergyPathRenderContract.isComplete(active, event, receipt)
        ) return false
        if (event.eventId in completedEnergyPathRenderEventIds) return true
        if (event.eventId in acceptedEnergyEvents) return commitEnergyPathRenderReceipt(event, receipt)
        if (event.eventSequence != eventSequence) return false
        val previous = pendingEnergyPathRenderReceipts[event.eventId]
        if (previous != null && receipt.frameSequence <= previous.second.frameSequence) return false
        pendingEnergyPathRenderReceipts[event.eventId] = event to receipt
        return true
    }

    private fun commitEnergyPathRenderReceipt(
        event: EnergyEvent,
        receipt: RecognitionEnergyPathRenderReceipt,
    ): Boolean {
        if (event.eventId in completedEnergyPathRenderEventIds) return true
        if (acceptedEnergyEventTrace.none { it == event } ||
            !RecognitionEnergyPathRenderContract.isComplete(identity ?: return false, event, receipt)
        ) return false
        val gateId = when (event.feedback) {
            EnergyFeedback.RELEASE -> RecognitionGateId.RELEASE_RENDER
            EnergyFeedback.ARRIVE -> RecognitionGateId.PERIMETER_ARRIVAL_RENDER
            else -> return false
        }
        val accepted = emitGateProducerReceipt(
            gateId,
            sourceEvent = "${event.eventId}:EGL_SWAP:${receipt.frameSequence}",
            stage = event.stage,
            kfId = if (gateId == RecognitionGateId.RELEASE_RENDER) "KF04" else "KF09",
            geometryVersion = receipt.geometryVersion,
            contentHash = receipt.pathContentSha256,
            nowMs = receipt.observedAtUptimeMs,
        )
        if (accepted) completedEnergyPathRenderEventIds += event.eventId
        return accepted
    }

    fun onPerimeterArrivalPathAvailable(
        pathId: String?,
        pathGeometry: WaterLightPathGeometry?,
        geometryVersion: Long,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || !photoTransformReady || geometryVersion <= 0L ||
            geometryVersion != activePhotoGeometryVersion || pathId.isNullOrBlank() ||
            pathGeometry?.isValid() != true
        ) return false
        val existing = perimeterArrivalPathId
        if (existing != null && (existing != pathId || perimeterArrivalGeometryVersion != geometryVersion ||
                perimeterArrivalPathGeometry != pathGeometry)
        ) return false
        perimeterArrivalPathReady = true
        perimeterArrivalPathId = pathId
        perimeterArrivalGeometryVersion = geometryVersion
        perimeterArrivalPathGeometry = pathGeometry
        return true
    }

    fun onMaskProcessingStarted(currentIdentity: RecognitionSceneIdentity? = null): Boolean {
        if (!isCurrent(currentIdentity)) return false
        if (maskTerminalState == RecognitionMaskTerminalState.PENDING) {
            maskTerminalState = RecognitionMaskTerminalState.RUNNING
            return true
        }
        return maskTerminalState == RecognitionMaskTerminalState.RUNNING
    }

    /** Commits one SlimSAM validation terminal for this Attempt. Duplicate facts are idempotent. */
    fun onMaskTerminal(
        terminalState: RecognitionMaskTerminalState,
        contourValid: Boolean,
        contourClosed: Boolean,
        observedAtUptimeMs: Long,
        maskSha256: String? = null,
        maskVersion: Long? = null,
        geometryVersion: Long? = null,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || terminalState in setOf(
                RecognitionMaskTerminalState.PENDING,
                RecognitionMaskTerminalState.RUNNING,
            ) || observedAtUptimeMs < 0L
        ) return false
        val normalizedSha = maskSha256?.trim()?.lowercase()?.takeIf {
            it.matches(Regex("^[a-f0-9]{64}$"))
        }
        val trusted = terminalState == RecognitionMaskTerminalState.READY_TRUSTED &&
            normalizedSha != null && maskVersion != null && maskVersion >= 0L &&
            (geometryVersion == null || (geometryVersion > 0L &&
                (activePhotoGeometryVersion == null || geometryVersion == activePhotoGeometryVersion))) &&
            contourValid && contourClosed
        if (terminalState == RecognitionMaskTerminalState.READY_TRUSTED && !trusted) return false
        val signature = listOf(
            terminalState.name, normalizedSha.orEmpty(), maskVersion?.toString().orEmpty(),
            geometryVersion?.toString().orEmpty(), contourValid.toString(), contourClosed.toString(),
        ).joinToString("|")
        if (slimSamTerminal) return maskTerminalSignature == signature

        maskTerminalState = terminalState
        maskTerminalSignature = signature
        slimSamTerminal = true
        slimSamFailed = terminalState in setOf(
            RecognitionMaskTerminalState.FAILED,
            RecognitionMaskTerminalState.TIMED_OUT,
            RecognitionMaskTerminalState.CANCELLED,
        )
        activeMaskSha256 = normalizedSha.takeIf { trusted }
        activeMaskVersion = maskVersion.takeIf { trusted }
        activeMaskGeometryVersion = geometryVersion?.takeIf { trusted }
        maskTrusted = trusted
        this.contourValid = trusted && contourValid
        this.contourClosed = trusted && contourClosed
        if (!trusted) invalidateMaskContactPath()
        return true
    }

    /** Legacy deterministic fixture adapter. Production submits the explicit terminal enum above. */
    fun onMaskTerminal(
        trusted: Boolean,
        contourValid: Boolean,
        contourClosed: Boolean,
        failedTerminal: Boolean = false,
        currentIdentity: RecognitionSceneIdentity? = null,
    ) {
        if (!isCurrent(currentIdentity)) return
        val state = when {
            failedTerminal -> RecognitionMaskTerminalState.FAILED
            trusted -> RecognitionMaskTerminalState.READY_TRUSTED
            else -> RecognitionMaskTerminalState.READY_UNTRUSTED
        }
        if (state == RecognitionMaskTerminalState.READY_TRUSTED) {
            // Existing controller-only fixtures seed these fields through updateModelJoin.
            val sha = activeMaskSha256
            val version = activeMaskVersion
            val geometry = activePhotoGeometryVersion
            if (sha != null && version != null && geometry != null) {
                onMaskTerminal(state, contourValid, contourClosed, lastNowMs, sha, version, geometry, currentIdentity)
            }
        } else {
            onMaskTerminal(state, false, false, lastNowMs, currentIdentity = currentIdentity)
        }
    }

    fun onRevealDecisionReady(currentIdentity: RecognitionSceneIdentity? = null) {
        if (!isCurrent(currentIdentity)) return
        // Compatibility for deterministic controller fixtures. Production supplies the
        // explicit decision through onRevealDecision after validating the real P* path.
        revealDecisionState = if (maskTrusted && contourValid && contourClosed) {
            RecognitionRevealDecisionState.FISH_FOCUS_READY
        } else {
            RecognitionRevealDecisionState.ORB_ONLY_READY
        }
        revealDecisionReady = true
    }

    fun currentRevealDecision(): RecognitionRevealDecisionState = revealDecisionState

    fun onRevealDecision(
        decision: RecognitionRevealDecisionState,
        nowMs: Long = lastNowMs,
        currentIdentity: RecognitionSceneIdentity? = null,
    ) {
        if (!isCurrent(currentIdentity)) return
        revealDecisionState = decision
        revealDecisionReady = RecognitionRevealDecisionGate.isReady(decision)
        if (revealDecisionReady) emitGateProducerReceipt(
            RecognitionGateId.REVEAL_DECISION,
            sourceEvent = "REVEAL_BRANCH_${decision.name}",
            stage = currentStage,
            kfId = "KF09",
            contentHash = identity?.photoSha256,
            nowMs = nowMs,
        )
        if (decision == RecognitionRevealDecisionState.ORB_ONLY_READY &&
            currentStage in setOf(
                RecognitionSceneStage.CONTOUR_A,
                RecognitionSceneStage.CONTOUR_B,
                RecognitionSceneStage.CONTOUR_C,
                RecognitionSceneStage.FISH_GOLD_PEAK,
            )
        ) {
            // Terminate an invalidated contour route visibly without recording false stage exits.
            emitStageEvent(
                action = RecognitionSceneStageEventAction.BLOCKED,
                stage = currentStage,
                nowMs = nowMs,
                progress = stageProgress(nowMs),
                waitingReason = "FULL_REVEAL_PATH_INVALIDATED_OR_DOWNGRADED",
            )
            currentStage = RecognitionSceneStage.ORB_RETURN
            stageStartedAtMs = nowMs
            stageElapsedBeforePauseMs = 0L
            stageGateWaitStartedAtMs = null
            stageGateWaitReason = null
            bumpEventSequence()
            emitStageEvent(
                action = RecognitionSceneStageEventAction.ENTERED,
                stage = RecognitionSceneStage.ORB_RETURN,
                nowMs = nowMs,
                progress = 0f,
                waitingReason = null,
            )
        }
    }

    fun onFishPathBindingStatus(
        status: RecognitionFishPathBindingStatus,
        currentIdentity: RecognitionSceneIdentity? = null,
    ) {
        if (isCurrent(currentIdentity)) fishPathBindingStatus = status
    }

    private var revealDecisionReady = false

    fun onFishGoldRenderComplete(
        receipt: RecognitionFishGoldRenderReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || currentStage != RecognitionSceneStage.FISH_GOLD_PEAK) return false
        val activeIdentity = identity ?: return false
        val maskSha256 = activeMaskSha256 ?: return false
        val maskVersion = activeMaskVersion ?: return false
        val geometryVersion = activeMaskGeometryVersion ?: return false
        val pathId = activeFishContactPathId ?: return false
        if (!RecognitionFishGoldRenderContract.isComplete(
                identity = activeIdentity,
                maskSha256 = maskSha256,
                maskVersion = maskVersion,
                geometryVersion = geometryVersion,
                fishPathId = pathId,
                receipt = receipt,
            )
        ) return false
        fishGoldComplete = true
        emitGateProducerReceipt(
            RecognitionGateId.FISH_GOLD_RENDER,
            sourceEvent = "FISH_GOLD_RENDER_RECEIPT:${receipt.drawPassSequence}",
            stage = receipt.stage,
            kfId = "KF13",
            geometryVersion = receipt.geometryVersion,
            contentHash = receipt.maskSha256,
            nowMs = receipt.observedAtUptimeMs,
        )
        return true
    }

    fun onContourRenderComplete(
        receipt: RecognitionContourRenderReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || currentStage != receipt.stage ||
            receipt.identity != identity || !RecognitionContourRenderContract.isComplete(receipt)
        ) return false
        val activeMaskSha = activeMaskSha256 ?: return false
        val activeMaskVersion = activeMaskVersion ?: return false
        val activeGeometryVersion = activeMaskGeometryVersion ?: return false
        val activePathId = activeFishContactPathId ?: return false
        if (!maskTrusted || !contourValid || !contourClosed || receipt.maskSha256 != activeMaskSha ||
            receipt.maskVersion != activeMaskVersion || receipt.geometryVersion != activeGeometryVersion ||
            receipt.fishPathId != activePathId || receipt.drawPassSequence <= lastContourDrawPassSequence
        ) return false
        contourRenderReceipts[receipt.stage] = receipt
        lastContourDrawPassSequence = receipt.drawPassSequence
        bumpEventSequence()
        emitGateProducerReceipt(
            RecognitionGateId.CONTOUR_RENDER,
            sourceEvent = "CONTOUR_RENDER_RECEIPT:${receipt.drawPassSequence}",
            stage = receipt.stage,
            kfId = when (receipt.stage) {
                RecognitionSceneStage.CONTOUR_A -> "KF10"
                RecognitionSceneStage.CONTOUR_B -> "KF11"
                RecognitionSceneStage.CONTOUR_C -> "KF12"
                else -> null
            },
            geometryVersion = receipt.geometryVersion,
            contentHash = receipt.maskSha256,
            nowMs = receipt.observedAtUptimeMs,
        )
        return true
    }

    fun onGlyphAvailable(ready: Boolean, currentIdentity: RecognitionSceneIdentity? = null) {
        if (isCurrent(currentIdentity)) {
            glyphReadiness = if (ready) glyphReadiness.copy(speciesResultReady = true) else RecognitionGlyphReadiness()
            val active = identity
            glyphAvailable = active != null && RecognitionGlyphReadinessContract.isPathReady(
                active, glyphReadiness.descriptor?.speciesKey.orEmpty(),
                glyphReadiness.descriptor?.speciesName.orEmpty(), glyphReadiness,
            )
        }
    }

    fun onGlyphPathReady(
        readiness: RecognitionGlyphReadiness,
        observedAtUptimeMs: Long,
        currentIdentity: RecognitionSceneIdentity? = null,
    ) {
        if (!isCurrent(currentIdentity)) return
        if (observedAtUptimeMs < 0L) return
        val descriptor = readiness.descriptor
        val valid = descriptor != null &&
            RecognitionGlyphReadinessContract.isPathReady(descriptor.identity, descriptor.speciesKey, descriptor.speciesName, readiness) &&
            descriptor.identity == identity
        glyphReadiness = if (valid) readiness.copy(
            glyphRevealRendered = false,
            nameStable = false,
            renderReceipt = null,
        ) else RecognitionGlyphReadiness(speciesResultReady = readiness.speciesResultReady)
        glyphAvailable = valid
        glyphRevealComplete = false
        if (valid) emitGateProducerReceipt(
            RecognitionGateId.GLYPH_PATH,
            sourceEvent = "GLYPH_PATH_READY:${descriptor?.speciesKey.orEmpty()}",
            stage = currentStage,
            kfId = "KF15",
            contentHash = descriptor?.speciesKey,
            nowMs = observedAtUptimeMs,
        )
    }

    fun onGlyphRevealRendered(readiness: RecognitionGlyphReadiness, currentIdentity: RecognitionSceneIdentity? = null): Boolean {
        if (!isCurrent(currentIdentity)) return false
        if (currentStage != RecognitionSceneStage.SPECIES_NAME_REVEAL) return false
        val descriptor = glyphReadiness.descriptor ?: return false
        if (readiness.descriptor != descriptor ||
            !RecognitionGlyphReadinessContract.isRendered(
                descriptor.identity, descriptor.speciesKey, descriptor.speciesName, readiness,
            )
        ) return false
        glyphReadiness = readiness.copy(nameStable = false)
        glyphAvailable = true
        glyphRevealComplete = true
        bumpEventSequence()
        return true
    }

    private var glyphAvailable = false

    fun onOrbCoreDissolveRendered(receipt: RecognitionOrbCoreDissolveReceipt): Boolean {
        val active = identity ?: return false
        if (!isCurrent(receipt.identity) || currentStage != RecognitionSceneStage.ORB_TO_NAME ||
            !RecognitionOrbCoreDissolveContract.isComplete(active, receipt)
        ) return false
        orbCoreDissolveReceipt = receipt
        orbToGlyphComplete = true
        bumpEventSequence()
        emitGateProducerReceipt(
            RecognitionGateId.ORB_TO_GLYPH_RENDER,
            sourceEvent = "ORB_CORE_DISSOLVE_RENDERED:${receipt.drawPassSequence}",
            stage = currentStage,
            kfId = "KF15",
            geometryVersion = lastObservedGeometryVersion.takeIf { it > 0L },
            contentHash = receipt.identity.photoSha256,
            nowMs = receipt.observedAtUptimeMs,
        )
        return true
    }

    fun orbCoreDissolveReceiptSnapshot(): RecognitionOrbCoreDissolveReceipt? = orbCoreDissolveReceipt

    fun onSceneTransitionComplete(
        stage: RecognitionSceneStage,
        currentIdentity: RecognitionSceneIdentity? = null,
    ) {
        if (!isCurrent(currentIdentity)) return
        when (stage) {
            RecognitionSceneStage.ORB_TO_NAME -> Unit
            RecognitionSceneStage.SPECIES_NAME_REVEAL -> Unit
            RecognitionSceneStage.RESIDUE_SETTLE -> Unit
            else -> Unit
        }
    }

    fun onResidueRenderComplete(
        receipt: RecognitionResidueRenderReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || currentStage != RecognitionSceneStage.RESIDUE_SETTLE ||
            receipt.identity != identity || !RecognitionResidueRenderContract.isComplete(receipt)
        ) return false
        val existing = residueRenderReceipt
        if (existing != null && receipt.drawPassSequence <= existing.drawPassSequence) return false
        residueRenderReceipt = receipt
        residueSettleComplete = true
        bumpEventSequence()
        emitGateProducerReceipt(
            RecognitionGateId.RESIDUE_SETTLE_RENDER,
            sourceEvent = "RESIDUE_RENDER_RECEIPT:${receipt.drawPassSequence}",
            stage = receipt.stage,
            kfId = "KF24",
            contentHash = receipt.identity.photoSha256,
            nowMs = receipt.observedAtUptimeMs,
        )
        return true
    }

    /** Non-mutating preflight used by the Attempt-level SessionStore/Controller transaction. */
    fun canAcceptResultHandoffEvent(event: RecognitionResultHandoffEvent): String? {
        if (resultTransactionInDoubt) return "TRANSACTION_IN_DOUBT"
        val active = identity ?: return "SCENE_IDENTITY_MISSING"
        if (event.identity != active) return "STALE_OR_MISMATCHED_ATTEMPT"
        if (!RecognitionResultHandoffContract.isNextEventSequence(event.eventSequence, lastResultHandoffEventSequence)) {
            return "EVENT_SEQUENCE_NOT_CONTIGUOUS"
        }
        if (!RecognitionResultHandoffContract.hasStrictlyLaterTimestamp(event.monotonicTimestampMs, lastResultHandoffTimestampMs) ||
            event.geometryVersion <= 0L ||
            event.geometryVersion !in resultGeometryVersions || resultGeometryState != SceneGeometryState.READY
        ) return "RESULT_GEOMETRY_NOT_CURRENT"
        if (event.stage != currentStage || event.renderStatus != "READY" || event.progress < .999f ||
            !event.progress.isFinite() || event.eventProducer.isBlank() ||
            event.eventConsumer != RECOGNITION_RESULT_HANDOFF_EVENT_CONSUMER ||
            event.source.isBlank() || event.target.isBlank() || event.feedback.isBlank() || event.resultIdentity.isBlank()
        ) return "EVENT_NOT_COMPLETE_OR_STAGE_MISMATCH"
        if (event.identity.photoSha256.isNullOrBlank() || event.identity.photoContentVersion < 0L) {
            return "PHOTO_IDENTITY_INVALID"
        }
        val originalPath = fishPathSnapshot
        if (originalPath != null && (event.pathId != originalPath.returnPathId ||
                event.maskSha256 != originalPath.maskSha256 || event.maskVersion != originalPath.maskVersion ||
                event.pathGeometryVersion != originalPath.geometryVersion ||
                event.pStarNormalizedSource != originalPath.pStarNormalizedSource ||
                event.pathSegments != originalPath.returnPathSegments)
        ) return "PROCESSING_PATH_IDENTITY_MISMATCH"
        if (originalPath == null && (event.pathId != null || event.maskSha256 != null || event.maskVersion != null ||
                event.pathGeometryVersion != null || event.pStarNormalizedSource != null || event.pathSegments.isNotEmpty())
        ) {
            return "UNTRUSTED_PATH_MUST_NOT_BE_PROMOTED"
        }
        if (!RecognitionResultHandoffContract.isNext(event.substage, completedResultHandoffSubstages)) {
            return "RESULT_SUBSTAGE_OUT_OF_ORDER"
        }
        val descriptor = glyphReadiness.descriptor
            ?: return "GLYPH_PATH_NOT_READY"
        val expectedReadiness = glyphReadiness.copy(
            nameStable = event.substage == ResultHandoffSubstage.NAME_STABLE || glyphReadiness.nameStable,
        )
        if (event.glyphReadiness != expectedReadiness ||
            event.resultIdentity != descriptor.speciesKey ||
            !RecognitionGlyphReadinessContract.isRendered(
                active, descriptor.speciesKey, descriptor.speciesName, expectedReadiness,
            )
        ) return "GLYPH_PATH_OR_RENDER_IDENTITY_MISMATCH"
        if (event.substage == ResultHandoffSubstage.NAME_STABLE &&
            !RecognitionGlyphReadinessContract.isNameStableClaim(
                active, descriptor.speciesKey, descriptor.speciesName, expectedReadiness,
            )
        ) return "GLYPH_NOT_RENDERED"
        if (event.substage != ResultHandoffSubstage.NAME_STABLE && !glyphReadiness.nameStable) {
            return "NAME_STABLE_NOT_ACCEPTED"
        }
        val prerequisites = when (event.substage) {
            ResultHandoffSubstage.NAME_STABLE -> currentStage == RecognitionSceneStage.SPECIES_NAME_REVEAL &&
                event.stage == RecognitionSceneStage.SPECIES_NAME_REVEAL && event.progress >= .999f &&
                glyphAvailable && glyphRevealComplete
            ResultHandoffSubstage.PHOTO_SETTLE -> currentStage == RecognitionSceneStage.RESIDUE_SETTLE &&
                event.stage == RecognitionSceneStage.RESIDUE_SETTLE && event.progress >= .999f
            ResultHandoffSubstage.RESULT_SCENE_HANDOFF -> photoFirstFrameCommitted &&
                currentStage == RecognitionSceneStage.RESIDUE_SETTLE && event.stage == RecognitionSceneStage.RESIDUE_SETTLE &&
                ResultHandoffSubstage.PHOTO_SETTLE in completedResultHandoffSubstages
            ResultHandoffSubstage.RESULT_INFO_ARRIVAL ->
                currentStage == RecognitionSceneStage.RESIDUE_SETTLE && event.stage == RecognitionSceneStage.RESIDUE_SETTLE &&
                    ResultHandoffSubstage.RESULT_SCENE_HANDOFF in completedResultHandoffSubstages &&
                    RecognitionResultInfoRenderContract.isComplete(
                        active, event.resultIdentity, event.geometryVersion, event.resultInfoRenderReceipt,
                    )
            ResultHandoffSubstage.RESULT_SCENE_STABLE -> {
                val settleAccepted = acceptedEnergyEventTrace.any {
                    it.feedback == EnergyFeedback.SETTLE && it.stage == RecognitionSceneStage.RESIDUE_SETTLE
                }
                currentStage == RecognitionSceneStage.RESIDUE_SETTLE && event.stage == RecognitionSceneStage.RESIDUE_SETTLE &&
                    event.progress >= .999f && residueSettleComplete && settleAccepted &&
                    RecognitionResultStableRenderContract.isComplete(
                        active, event.resultIdentity, event.geometryVersion, event.resultStableRenderReceipt,
                    ) &&
                    completedResultHandoffSubstages.containsAll(
                        ResultHandoffSubstage.entries.dropLast(1).toSet(),
                    )
            }
        }
        if (!prerequisites) return "SUBSTAGE_PREREQUISITES_MISSING"
        return null
    }

    @Synchronized
    fun resultHandoffTransactionRevision(): Long = resultTransactionRevision

    @Synchronized
    fun resultHandoffEndpointStateSnapshot(): RecognitionResultHandoffEndpointState =
        RecognitionResultHandoffEndpointState(
            acceptedEvents = acceptedResultHandoffEvents.toList(),
            completedSubstages = completedResultHandoffSubstages.toSet(),
            lastEventSequence = lastResultHandoffEventSequence,
            lastEventTimestampMs = lastResultHandoffTimestampMs,
            glyphReadiness = glyphReadiness,
            resultSceneStable = resultSceneStable,
            stage = currentStage,
            sceneOwnerReceiptId = resultSceneOwnerTransferReceiptId,
        )

    @Synchronized
    fun acceptedResultTransactionPayload(transactionId: String): String? =
        acceptedResultTransactionPayloads[transactionId]

    @Synchronized
    fun isResultTransactionInDoubt(): Boolean = resultTransactionInDoubt

    @Synchronized
    fun markResultTransactionInDoubt() {
        resultTransactionInDoubt = true
        resultTransactionRevision += 1L
    }

    /** Read-only endpoint Prepare. The token expires on any scene or Result revision change. */
    @Synchronized
    fun prepareResultHandoffTransaction(
        transaction: RecognitionResultHandoffTransaction,
    ): RecognitionControllerResultPreparedToken? {
        if (resultTransactionInDoubt || !transaction.isValid()) return null
        val active = identity ?: return null
        if (transaction.event.identity != active ||
            (committedResultSnapshotId != null && committedResultSnapshotId != transaction.snapshotId) ||
            (committedResultSnapshotContentHash != null &&
                committedResultSnapshotContentHash != transaction.snapshotContentHash) ||
            canAcceptResultHandoffEvent(transaction.event) != null
        ) return null
        val existingSequence = acceptedResultHandoffEvents.firstOrNull {
            it.eventSequence == transaction.eventSequence
        }
        if (existingSequence != null) return null
        val token = RecognitionControllerResultPreparedToken(
            tokenId = "controller:${transaction.transactionId}:${resultTransactionRevision}:${++resultTransactionTokenSequence}",
            transactionId = transaction.transactionId,
            payloadHash = transaction.payloadHash,
            eventSequence = transaction.eventSequence,
            controllerRevision = resultTransactionRevision,
        )
        preparedResultTransactions[token.tokenId] = PendingResultTransaction(
            token = token,
            transaction = transaction,
            before = captureResultTransactionState(),
        )
        return token
    }

    @Synchronized
    fun isPreparedResultHandoffCurrent(token: RecognitionControllerResultPreparedToken): Boolean {
        val pending = preparedResultTransactions[token.tokenId] ?: return false
        return pending.token == token && pending.phase == ResultTransactionPhase.PREPARED &&
            token.controllerRevision == resultTransactionRevision && !resultTransactionInDoubt
    }

    @Synchronized
    fun commitPreparedResultHandoffTransaction(
        token: RecognitionControllerResultPreparedToken,
    ): RecognitionResultHandoffReceipt {
        val pending = preparedResultTransactions[token.tokenId]
            ?: return RecognitionResultHandoffReceipt(false, "CONTROLLER_PREPARE_TOKEN_MISSING", resultSceneStable)
        if (pending.token != token || pending.phase !in setOf(ResultTransactionPhase.PREPARED, ResultTransactionPhase.COMMITTED)) {
            return RecognitionResultHandoffReceipt(false, "CONTROLLER_PREPARE_TOKEN_INVALID", resultSceneStable)
        }
        if (pending.phase == ResultTransactionPhase.COMMITTED) {
            return RecognitionResultHandoffReceipt(true, resultSceneStable = resultSceneStable)
        }
        if (resultTransactionInDoubt || token.controllerRevision != resultTransactionRevision) {
            return RecognitionResultHandoffReceipt(false, "CONTROLLER_REVISION_CHANGED", resultSceneStable)
        }
        val transaction = pending.transaction
        if (!transaction.isValid() || transaction.transactionId != token.transactionId ||
            transaction.payloadHash != token.payloadHash
        ) return RecognitionResultHandoffReceipt(false, "CONTROLLER_PREPARE_TOKEN_CONTENT_MISMATCH", resultSceneStable)
        val rejection = canAcceptResultHandoffEvent(transaction.event)
        if (rejection != null) return RecognitionResultHandoffReceipt(false, rejection, resultSceneStable)

        val event = transaction.event
        completedResultHandoffSubstages += event.substage
        if (event.substage == ResultHandoffSubstage.NAME_STABLE) {
            glyphReadiness = glyphReadiness.copy(nameStable = true)
        }
        acceptedResultHandoffEvents += event
        lastResultHandoffEventSequence = event.eventSequence
        lastResultHandoffTimestampMs = event.monotonicTimestampMs
        if (event.substage == ResultHandoffSubstage.RESULT_SCENE_STABLE) resultSceneStable = true
        if (committedResultSnapshotId == null) {
            committedResultSnapshotId = transaction.snapshotId
            committedResultSnapshotContentHash = transaction.snapshotContentHash
        }
        acceptedResultTransactionPayloads[transaction.transactionId] = transaction.payloadHash
        resultTransactionRevision += 1L
        pending.phase = ResultTransactionPhase.COMMITTED
        pending.committedRevision = resultTransactionRevision
        return RecognitionResultHandoffReceipt(true, resultSceneStable = resultSceneStable)
    }

    /** Restores every Controller field changed by a Result transaction; safe to repeat. */
    @Synchronized
    fun compensateResultHandoffTransaction(token: RecognitionControllerResultPreparedToken): Boolean {
        val pending = preparedResultTransactions[token.tokenId] ?: return false
        if (pending.token != token) return false
        if (pending.phase == ResultTransactionPhase.COMPENSATED) return true
        if (pending.phase != ResultTransactionPhase.COMMITTED ||
            pending.committedRevision != resultTransactionRevision
        ) return false
        restoreResultTransactionState(pending.before)
        acceptedResultTransactionPayloads.remove(token.transactionId)
        resultGateReceiptOutbox.remove(token.transactionId)
        publishedResultTransactions.remove(token.transactionId)
        pending.phase = ResultTransactionPhase.COMPENSATED
        pending.committedRevision = null
        resultTransactionRevision += 1L
        return true
    }

    @Synchronized
    fun abortPreparedResultHandoffTransaction(token: RecognitionControllerResultPreparedToken): Boolean {
        val pending = preparedResultTransactions[token.tokenId] ?: return true
        if (pending.token != token) return false
        if (pending.phase == ResultTransactionPhase.ABORTED) return true
        if (pending.phase != ResultTransactionPhase.PREPARED) return false
        pending.phase = ResultTransactionPhase.ABORTED
        return true
    }

    /** Gate receipt publication happens only after both transaction endpoints have committed. */
    @Synchronized
    fun publishCommittedResultHandoffTransaction(transaction: RecognitionResultHandoffTransaction): Boolean {
        if (publishedResultTransactions.contains(transaction.transactionId)) return true
        if (resultTransactionInDoubt || acceptedResultTransactionPayloads[transaction.transactionId] != transaction.payloadHash) {
            return false
        }
        val pending = preparedResultTransactions.values.firstOrNull {
            it.transaction.transactionId == transaction.transactionId && it.phase == ResultTransactionPhase.COMMITTED
        } ?: return false
        val event = transaction.event
        if (event.substage == ResultHandoffSubstage.RESULT_SCENE_STABLE && !pending.stageClosed) {
            bumpEventSequence()
            closeCurrentStage(event.monotonicTimestampMs, eventSequence)
            pending.stageClosed = true
        }
        val gateEvent = resultGateReceiptOutbox.getOrPut(transaction.transactionId) {
            val active = identity ?: return false
            val gateId = resultHandoffGateId(event.substage)
            val spec = RecognitionGateDeadlinePolicyV1.spec(gateId)
            bumpEventSequence()
            RecognitionGateProducerEvent(
                gateId = gateId,
                producerId = spec.producerId,
                producerVersion = spec.producerVersion,
                recognitionSessionId = active.sessionId,
                attemptId = active.attemptId,
                photoId = active.imageId,
                photoIdentityHash = active.photoSha256.orEmpty(),
                snapshotId = transaction.snapshotId,
                snapshotContentHash = transaction.snapshotContentHash,
                sourceEventId = "${active.attemptId}:${gateId.name}:$eventSequence:RESULT_HANDOFF:${event.substage.name}:${event.eventSequence}:${transaction.transactionId}",
                stageId = event.stage.name,
                kfId = resultHandoffKfId(event.substage),
                geometryVersion = event.geometryVersion,
                contentHash = event.resultIdentity,
                monotonicTimestampMs = event.monotonicTimestampMs,
                resultStatus = "ACCEPTED",
                measuredAtMonotonicMs = event.monotonicTimestampMs,
            )
        }
        // Observer failures are retryable delivery failures: keep the outbox and the committed
        // transaction intact instead of turning a successful two-endpoint commit into an
        // exception that looks like a rejected handoff to the caller.
        val accepted = runCatching { gateProducerObserver?.invoke(gateEvent) == true }.getOrDefault(false)
        if (accepted) {
            resultGateReceiptOutbox.remove(transaction.transactionId)
            publishedResultTransactions += transaction.transactionId
        }
        return accepted
    }

    @Synchronized
    fun retryResultHandoffGateOutbox(): Int {
        val observer = gateProducerObserver ?: return 0
        val accepted = resultGateReceiptOutbox.entries
            .filter { (_, event) -> runCatching { observer(event) }.getOrDefault(false) }
            .map { it.key }
        accepted.forEach { transactionId ->
            resultGateReceiptOutbox.remove(transactionId)
            publishedResultTransactions += transactionId
        }
        return accepted.size
    }

    private fun captureResultTransactionState(): ResultTransactionState = ResultTransactionState(
        acceptedEvents = acceptedResultHandoffEvents.toList(),
        completedSubstages = completedResultHandoffSubstages.toSet(),
        lastSequence = lastResultHandoffEventSequence,
        lastTimestampMs = lastResultHandoffTimestampMs,
        glyphReadiness = glyphReadiness,
        resultSceneStable = resultSceneStable,
        eventSequence = eventSequence,
        snapshotId = committedResultSnapshotId,
        snapshotContentHash = committedResultSnapshotContentHash,
    )

    private fun restoreResultTransactionState(state: ResultTransactionState) {
        acceptedResultHandoffEvents.clear()
        acceptedResultHandoffEvents.addAll(state.acceptedEvents)
        completedResultHandoffSubstages.clear()
        completedResultHandoffSubstages.addAll(state.completedSubstages)
        lastResultHandoffEventSequence = state.lastSequence
        lastResultHandoffTimestampMs = state.lastTimestampMs
        glyphReadiness = state.glyphReadiness
        resultSceneStable = state.resultSceneStable
        eventSequence = state.eventSequence
        committedResultSnapshotId = state.snapshotId
        committedResultSnapshotContentHash = state.snapshotContentHash
    }

    private fun resultHandoffGateId(substage: ResultHandoffSubstage): RecognitionGateId = when (substage) {
        ResultHandoffSubstage.NAME_STABLE -> RecognitionGateId.GLYPH_REVEAL_NAME_STABLE
        ResultHandoffSubstage.PHOTO_SETTLE -> RecognitionGateId.PHOTO_SETTLE
        ResultHandoffSubstage.RESULT_SCENE_HANDOFF -> RecognitionGateId.HANDOFF_ACK
        ResultHandoffSubstage.RESULT_INFO_ARRIVAL -> RecognitionGateId.RESULT_INFO_ARRIVAL
        ResultHandoffSubstage.RESULT_SCENE_STABLE -> RecognitionGateId.RESULT_SCENE_STABLE
    }

    private fun resultHandoffKfId(substage: ResultHandoffSubstage): String = when (substage) {
        ResultHandoffSubstage.NAME_STABLE -> "KF18"
        ResultHandoffSubstage.PHOTO_SETTLE -> "KF21"
        ResultHandoffSubstage.RESULT_SCENE_HANDOFF -> "KF22"
        ResultHandoffSubstage.RESULT_INFO_ARRIVAL -> "KF23"
        ResultHandoffSubstage.RESULT_SCENE_STABLE -> "KF24"
    }

    @Synchronized
    fun prepareSceneOwnerTransfer(
        receipt: RecognitionSceneOwnerTransferReceipt,
    ): RecognitionControllerSceneOwnerPreparedToken? {
        if (resultTransactionInDoubt || !receipt.isValid()) return null
        val active = identity ?: return null
        if (receipt.recognitionSessionId != active.sessionId || receipt.attemptId != active.attemptId ||
            receipt.photoId != active.imageId || receipt.photoIdentityHash != active.photoSha256 ||
            receipt.snapshotId != committedResultSnapshotId ||
            receipt.snapshotContentHash != committedResultSnapshotContentHash ||
            resultSceneOwnerTransferReceiptId != null ||
            acceptedResultHandoffEvents.none {
                it.substage == ResultHandoffSubstage.RESULT_SCENE_HANDOFF &&
                    it.eventSequence == receipt.handoffAckEventSequence && it.identity == active
            }
        ) return null
        val token = RecognitionControllerSceneOwnerPreparedToken(
            tokenId = "controller-owner:${receipt.receiptId}:$resultTransactionRevision:${++resultTransactionTokenSequence}",
            receiptId = receipt.receiptId,
            controllerRevision = resultTransactionRevision,
        )
        preparedSceneOwnerTransfers[token.tokenId] = PendingSceneOwnerTransfer(
            token = token,
            receipt = receipt,
            beforeReceiptId = resultSceneOwnerTransferReceiptId,
            beforeEventSequence = eventSequence,
        )
        return token
    }

    @Synchronized
    fun isPreparedSceneOwnerTransferCurrent(token: RecognitionControllerSceneOwnerPreparedToken): Boolean {
        val pending = preparedSceneOwnerTransfers[token.tokenId] ?: return false
        return pending.token == token && pending.committedRevision == null && !pending.compensated &&
            token.controllerRevision == resultTransactionRevision && !resultTransactionInDoubt
    }

    @Synchronized
    fun commitPreparedSceneOwnerTransfer(token: RecognitionControllerSceneOwnerPreparedToken): Boolean {
        val pending = preparedSceneOwnerTransfers[token.tokenId] ?: return false
        if (pending.token != token || pending.compensated) return false
        if (pending.committedRevision != null) return resultSceneOwnerTransferReceiptId == token.receiptId
        if (resultTransactionInDoubt || token.controllerRevision != resultTransactionRevision ||
            resultSceneOwnerTransferReceiptId != pending.beforeReceiptId
        ) return false
        val receipt = pending.receipt
        val active = identity ?: return false
        if (receipt.snapshotId != committedResultSnapshotId ||
            receipt.snapshotContentHash != committedResultSnapshotContentHash ||
            receipt.recognitionSessionId != active.sessionId || receipt.attemptId != active.attemptId ||
            acceptedResultHandoffEvents.none {
                it.substage == ResultHandoffSubstage.RESULT_SCENE_HANDOFF &&
                    it.eventSequence == receipt.handoffAckEventSequence && it.identity == active
            }
        ) return false
        resultSceneOwnerTransferReceiptId = receipt.receiptId
        bumpEventSequence()
        pending.committedRevision = resultTransactionRevision
        return true
    }

    @Synchronized
    fun compensateSceneOwnerTransfer(token: RecognitionControllerSceneOwnerPreparedToken): Boolean {
        val pending = preparedSceneOwnerTransfers[token.tokenId] ?: return false
        if (pending.token != token) return false
        if (pending.compensated) return true
        if (pending.committedRevision == null || pending.committedRevision != resultTransactionRevision ||
            resultSceneOwnerTransferReceiptId != token.receiptId
        ) return false
        resultSceneOwnerTransferReceiptId = pending.beforeReceiptId
        eventSequence = pending.beforeEventSequence
        pending.committedRevision = null
        pending.compensated = true
        resultTransactionRevision += 1L
        return true
    }

    @Synchronized
    fun abortPreparedSceneOwnerTransfer(token: RecognitionControllerSceneOwnerPreparedToken): Boolean {
        val pending = preparedSceneOwnerTransfers[token.tokenId] ?: return true
        if (pending.token != token || pending.committedRevision != null) return false
        preparedSceneOwnerTransfers.remove(token.tokenId)
        return true
    }

    /** Commit Result ownership only after this Controller accepted the exact handoff ACK event. */
    fun transferResultSceneOwnership(receipt: RecognitionSceneOwnerTransferReceipt): Boolean {
        if (!receipt.isValid()) return false
        val active = identity ?: return false
        if (receipt.recognitionSessionId != active.sessionId || receipt.attemptId != active.attemptId ||
            receipt.photoId != active.imageId || receipt.photoIdentityHash != active.photoSha256 ||
            acceptedResultHandoffEvents.none {
                it.substage == ResultHandoffSubstage.RESULT_SCENE_HANDOFF &&
                    it.eventSequence == receipt.handoffAckEventSequence && it.identity == active
            }
        ) return false
        val existing = resultSceneOwnerTransferReceiptId
        if (existing != null) return existing == receipt.receiptId
        resultSceneOwnerTransferReceiptId = receipt.receiptId
        bumpEventSequence()
        return true
    }

    fun abortResultSceneOwnershipTransfer(receipt: RecognitionSceneOwnerTransferReceipt): Boolean {
        if (resultSceneOwnerTransferReceiptId != receipt.receiptId) return false
        resultSceneOwnerTransferReceiptId = null
        return true
    }

    fun resultSceneOwnerTransferReceiptId(): String? = resultSceneOwnerTransferReceiptId

    /** Result milestones are accepted only against this Attempt's measured geometry and path. */
    fun acceptResultHandoffEvent(event: RecognitionResultHandoffEvent): RecognitionResultHandoffReceipt {
        val rejection = canAcceptResultHandoffEvent(event)
        if (rejection != null) return RecognitionResultHandoffReceipt(false, rejection, resultSceneStable)
        val expectedReadiness = glyphReadiness.copy(
            nameStable = event.substage == ResultHandoffSubstage.NAME_STABLE || glyphReadiness.nameStable,
        )
        completedResultHandoffSubstages += event.substage
        if (event.substage == ResultHandoffSubstage.NAME_STABLE) glyphReadiness = expectedReadiness
        acceptedResultHandoffEvents += event
        lastResultHandoffEventSequence = event.eventSequence
        lastResultHandoffTimestampMs = event.monotonicTimestampMs
        if (event.substage == ResultHandoffSubstage.RESULT_SCENE_STABLE) {
            resultSceneStable = true
            bumpEventSequence()
            closeCurrentStage(event.monotonicTimestampMs, eventSequence)
        }
        val gateId = when (event.substage) {
            ResultHandoffSubstage.NAME_STABLE -> RecognitionGateId.GLYPH_REVEAL_NAME_STABLE
            ResultHandoffSubstage.PHOTO_SETTLE -> RecognitionGateId.PHOTO_SETTLE
            ResultHandoffSubstage.RESULT_SCENE_HANDOFF -> RecognitionGateId.HANDOFF_ACK
            ResultHandoffSubstage.RESULT_INFO_ARRIVAL -> RecognitionGateId.RESULT_INFO_ARRIVAL
            ResultHandoffSubstage.RESULT_SCENE_STABLE -> RecognitionGateId.RESULT_SCENE_STABLE
        }
        emitGateProducerReceipt(
            gateId,
            sourceEvent = "RESULT_HANDOFF:${event.substage.name}:${event.eventSequence}",
            stage = event.stage,
            kfId = when (event.substage) {
                ResultHandoffSubstage.NAME_STABLE -> "KF18"
                ResultHandoffSubstage.PHOTO_SETTLE -> "KF21"
                ResultHandoffSubstage.RESULT_SCENE_HANDOFF -> "KF22"
                ResultHandoffSubstage.RESULT_INFO_ARRIVAL -> "KF23"
                ResultHandoffSubstage.RESULT_SCENE_STABLE -> "KF24"
            },
            geometryVersion = event.geometryVersion,
            contentHash = event.resultIdentity,
            snapshotId = null,
            nowMs = event.monotonicTimestampMs,
        )
        return RecognitionResultHandoffReceipt(true, resultSceneStable = resultSceneStable)
    }

    /** Update asynchronous Result geometry without changing recognition playback or its SceneClock. */
    fun setResultGeometryState(
        state: SceneGeometryState,
        nowMs: Long,
        currentIdentity: RecognitionSceneIdentity? = null,
        geometryVersions: Set<Long> = emptySet(),
    ) {
        if (!isCurrent(currentIdentity)) return
        val acceptedVersions = geometryVersions.takeIf { state == SceneGeometryState.READY }.orEmpty()
        val versionChanged = state == SceneGeometryState.READY && resultGeometryVersions != acceptedVersions
        if (state == resultGeometryState && !versionChanged) return
        // Result geometry is asynchronous presentation data. It cannot freeze or extend the
        // recognition SceneClock, nor invalidate a Processing-path RETURN receipt.
        resultTransactionRevision += 1L
        resultGeometryVersions = acceptedVersions
        resultGeometryState = state
        if (state == SceneGeometryState.READY && acceptedVersions.isNotEmpty()) emitGateProducerReceipt(
            RecognitionGateId.RESULT_HOST_GEOMETRY,
            sourceEvent = "RESULT_HOST_GEOMETRY_READY:${acceptedVersions.sorted().joinToString(",")}",
            stage = currentStage,
            kfId = "KF18",
            geometryVersion = acceptedVersions.maxOrNull(),
            contentHash = acceptedVersions.sorted().joinToString(","),
            nowMs = nowMs,
        )
    }

    /** Accept one current, non-duplicate event and use it to unlock the next semantic state. */
    fun recordEnergyEvent(
        frame: RecognitionSceneFrame,
        event: EnergyEvent,
    ): Boolean = recordEnergyEventWithReason(frame, event).accepted

    fun recordEnergyEventWithReason(
        frame: RecognitionSceneFrame,
        event: EnergyEvent,
    ): EnergyEventAcceptanceResult {
        fun reject(reason: EnergyEventRejectionReason): EnergyEventAcceptanceResult {
            pendingEnergyPathRenderReceipts.remove(event.eventId)
            lastRejectedEnergyEvent = EnergyEventRejectionDiagnostic(event, reason, frame.stageProgress, modelGates)
            return EnergyEventAcceptanceResult(false, reason)
        }
        val active = identity
        if (!frame.isIdentityValid || (active != null && frame.identity != active)) {
            return reject(EnergyEventRejectionReason.EVENT_IDENTITY_MISMATCH)
        }
        if (!event.hasValidContract()) return reject(EnergyEventRejectionReason.EVENT_CONTRACT_INVALID)
        val eventKey = event.eventId
        if (eventKey in acceptedEnergyEvents) return reject(EnergyEventRejectionReason.EVENT_DUPLICATE)
        if (event.stage != frame.stage || currentStage != frame.stage) {
            return reject(EnergyEventRejectionReason.EVENT_STAGE_MISMATCH)
        }
        if (frame.stageProgress < .999f) return reject(EnergyEventRejectionReason.EVENT_NOT_AT_STAGE_COMPLETION)
        if (event.eventSequence != frame.eventSequence || event.eventSequence != eventSequence ||
            event.eventSequence <= lastAcceptedEventSequence
        ) return reject(EnergyEventRejectionReason.EVENT_SEQUENCE_MISMATCH)
        if (event.sessionId != frame.identity.sessionId || event.attemptId != frame.identity.attemptId ||
            event.imageId != frame.identity.imageId || event.photoSha256 != frame.identity.photoSha256 ||
            event.photoContentVersion != frame.identity.photoContentVersion
        ) return reject(EnergyEventRejectionReason.EVENT_IDENTITY_MISMATCH)
        if (event.monotonicTimestampMs < 0L || event.monotonicTimestampMs > frame.monotonicTimestampMs ||
            event.monotonicTimestampMs != frame.monotonicTimestampMs ||
            event.referenceMs != frame.opticalReferenceElapsedMs ||
            event.monotonicTimestampMs < lastAcceptedEventTimestampMs
        ) return reject(EnergyEventRejectionReason.EVENT_TIMESTAMP_MISMATCH)
        if (event.geometryVersion != frame.geometryVersion) {
            return reject(EnergyEventRejectionReason.EVENT_GEOMETRY_MISMATCH)
        }
        if (event.pathId.isNullOrBlank() || event.renderStatus in setOf("PENDING", "PATH_PENDING")) {
            return reject(EnergyEventRejectionReason.EVENT_PATH_PENDING)
        }
        if (event.sourceHost != event.source.name || event.targetHost != event.target.name ||
            event.renderStatus != "READY" || !event.hasRenderablePath()
        ) return reject(EnergyEventRejectionReason.EVENT_PATH_INVALID)
        if (!event.level.isFinite() || event.level <= 0f || event.level > 1f) {
            return reject(EnergyEventRejectionReason.EVENT_INVALID)
        }
        if (event.feedback == EnergyFeedback.ARRIVE && event.stage == RecognitionSceneStage.PERIMETER_ARRIVAL) {
            if (!perimeterArrivalPathReady || perimeterArrivalPathId == null) {
                return reject(EnergyEventRejectionReason.EVENT_PATH_PENDING)
            }
            if (event.pathId != perimeterArrivalPathId ||
                event.geometryVersion != perimeterArrivalGeometryVersion ||
                event.pathGeometry != perimeterArrivalPathGeometry
            ) return reject(EnergyEventRejectionReason.EVENT_PATH_INVALID)
        }
        if (event.feedback == EnergyFeedback.ABSORB && event.stage in setOf(
                RecognitionSceneStage.PATH_TO_FISH,
                RecognitionSceneStage.CONTOUR_A,
                RecognitionSceneStage.CONTOUR_B,
                RecognitionSceneStage.CONTOUR_C,
            )
        ) {
            if (revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY ||
                !maskTrusted || event.pathId != activeFishContactPathId ||
                activeMaskGeometryVersion != frame.geometryVersion
            ) return reject(EnergyEventRejectionReason.EVENT_MASK_IDENTITY_MISMATCH)
            if (activeMaskContactPointNormalizedSource == null ||
                (event.pathMaskSha256 != null && event.pathMaskSha256 != activeMaskSha256) ||
                (event.pathMaskVersion != null && event.pathMaskVersion != activeMaskVersion) ||
                (event.pathContactPointNormalizedSource != null &&
                    event.pathContactPointNormalizedSource != activeMaskContactPointNormalizedSource)
            ) return reject(EnergyEventRejectionReason.EVENT_PSTAR_BIND_MISMATCH)
            val acceptedPathId = fishContactPathId
            if (acceptedPathId != null && acceptedPathId != event.pathId) {
                return reject(EnergyEventRejectionReason.EVENT_MASK_IDENTITY_MISMATCH)
            }
        }
        if (event.feedback == EnergyFeedback.RETURN && event.source == EnergyAnchor.FISH_CONTOUR) {
            val snapshot = fishPathSnapshot
                ?: return reject(EnergyEventRejectionReason.EVENT_PSTAR_BIND_MISMATCH)
            if (event.pathId != fishContactPathId || event.pathId != snapshot.returnPathId ||
                event.pathSegments != snapshot.returnPathSegments ||
                event.pathMaskSha256 != snapshot.maskSha256 ||
                event.pathMaskVersion != snapshot.maskVersion ||
                event.pathGeometryVersion != snapshot.geometryVersion ||
                event.pathContactPointNormalizedSource != snapshot.pStarNormalizedSource
            ) return reject(EnergyEventRejectionReason.EVENT_PSTAR_BIND_MISMATCH)
        }
        if (event.feedback == EnergyFeedback.RETURN && event.source == EnergyAnchor.PHOTO_PERIMETER &&
            revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY
        ) {
            val route = orbOnlyReturnPathSnapshot
                ?: return reject(EnergyEventRejectionReason.EVENT_PATH_PENDING)
            if (event.pathId != route.pathId || event.pathGeometryVersion != route.geometryVersion ||
                event.pathMaskSha256 != null || event.pathMaskVersion != null ||
                event.pathContactPointNormalizedSource != null || event.pathSegments.isNotEmpty() ||
                event.pathGeometry?.isValid() != true
            ) return reject(EnergyEventRejectionReason.EVENT_PATH_INVALID)
        }
        if (event.feedback == EnergyFeedback.RETURN) {
            val receipt = orbReturnRenderReceipt
                ?: return reject(EnergyEventRejectionReason.EVENT_RETURN_RENDER_RECEIPT_MISSING)
            if (receipt.identity != frame.identity || receipt.stage != event.stage ||
                receipt.pathId != event.pathId || receipt.resultGeometryVersion != event.geometryVersion ||
                receipt.pathGeometry != event.pathGeometry || receipt.pathSegments != event.pathSegments ||
                receipt.maskSha256 != event.pathMaskSha256 || receipt.maskVersion != event.pathMaskVersion ||
                receipt.pathGeometryVersion != event.pathGeometryVersion || receipt.renderedProgress < .999f ||
                receipt.renderedSegmentCount != (if (
                    revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY &&
                    fishPathSnapshot != null
                ) 3 else 1)
            ) return reject(EnergyEventRejectionReason.EVENT_RETURN_RENDER_RECEIPT_MISMATCH)
        }
        if (!acceptedEnergyEvents.add(eventKey)) return reject(EnergyEventRejectionReason.EVENT_DUPLICATE)
        if (event.feedback == EnergyFeedback.ABSORB && event.stage in setOf(
                RecognitionSceneStage.PATH_TO_FISH,
                RecognitionSceneStage.CONTOUR_A,
                RecognitionSceneStage.CONTOUR_B,
                RecognitionSceneStage.CONTOUR_C,
            )
        ) {
            fishContactPathId = event.pathId
            fishContactPathReady = true
        }
        acceptedEnergyEventTrace += event
        lastAcceptedEventSequence = event.eventSequence
        lastAcceptedEventTimestampMs = event.monotonicTimestampMs
        when (event.feedback) {
            EnergyFeedback.RELEASE -> {
                releasePathReady = event.stage == RecognitionSceneStage.ORB_RELEASE &&
                    event.source == EnergyAnchor.ORB_RIBBON && event.target == EnergyAnchor.PHOTO_PERIMETER
            }
            EnergyFeedback.ARRIVE -> perimeterArrivalPresented = event.stage == RecognitionSceneStage.PERIMETER_ARRIVAL &&
                event.source == EnergyAnchor.PHOTO_PERIMETER && event.target == EnergyAnchor.PHOTO_PATH
            EnergyFeedback.ABSORB -> if (maskTrusted && event.source == EnergyAnchor.PHOTO_PATH &&
                event.target == EnergyAnchor.FISH_CONTOUR
            ) contourValid = true
            EnergyFeedback.RETURN -> orbReturnComplete = event.stage == RecognitionSceneStage.ORB_RETURN &&
                event.target == EnergyAnchor.ORB_CORE && event.source in setOf(EnergyAnchor.FISH_CONTOUR, EnergyAnchor.PHOTO_PERIMETER)
            EnergyFeedback.TRANSLATE -> Unit
            EnergyFeedback.REVEAL -> Unit
            EnergyFeedback.SETTLE -> Unit // Optical completion requires a Canvas render receipt.
        }
        bumpEventSequence()
        val pendingRender = pendingEnergyPathRenderReceipts.remove(event.eventId)
        if (pendingRender?.first == event) commitEnergyPathRenderReceipt(event, pendingRender.second)
        return EnergyEventAcceptanceResult(true)
    }

    fun updateModelJoin(
        detectorReady: Boolean,
        classifierReady: Boolean,
        currentIdentity: RecognitionSceneIdentity? = null,
    ) {
        if (!isCurrent(currentIdentity)) return
        this.detectorReady = detectorReady
        this.classifierReady = classifierReady
    }

    /** Compatibility adapter for existing controller-only unit fixtures; production does not call it. */
    fun updateModelJoin(
        detectorReady: Boolean,
        classifierReady: Boolean,
        slimSamTerminal: Boolean,
        maskTrusted: Boolean,
        contourValid: Boolean,
        contourClosed: Boolean,
        slimSamFailed: Boolean = false,
        currentIdentity: RecognitionSceneIdentity? = null,
        maskSha256: String = "",
        maskVersion: Long = -1L,
    ) {
        if (!isCurrent(currentIdentity)) return
        this.detectorReady = detectorReady
        this.classifierReady = classifierReady
        this.slimSamTerminal = slimSamTerminal
        this.slimSamFailed = slimSamFailed && slimSamTerminal
        this.maskTerminalState = when {
            !slimSamTerminal -> RecognitionMaskTerminalState.PENDING
            slimSamFailed -> RecognitionMaskTerminalState.FAILED
            maskTrusted -> RecognitionMaskTerminalState.READY_TRUSTED
            else -> RecognitionMaskTerminalState.READY_UNTRUSTED
        }
        val suppliedMaskSha = maskSha256.trim()
        val nextMaskSha = suppliedMaskSha.takeIf {
            maskTrusted && slimSamTerminal && maskVersion >= 0L &&
                it.matches(Regex("(?i)^[a-f0-9]{64}$"))
        }?.lowercase()
        val nextMaskVersion = nextMaskSha?.let { maskVersion }
        if (nextMaskSha != activeMaskSha256 || nextMaskVersion != activeMaskVersion) {
            activeMaskSha256 = nextMaskSha
            activeMaskVersion = nextMaskVersion
            invalidateMaskContactPath()
        }
        this.maskTrusted = maskTrusted && slimSamTerminal && nextMaskSha != null && nextMaskVersion != null
        this.contourValid = this.maskTrusted && contourValid
        this.contourClosed = this.maskTrusted && contourClosed
    }

    /**
     * Bind the rendered Stage-05 P* route to the exact trusted Mask and current photo-transform
     * fingerprint. The path ID must be the deterministic ID emitted by WaterLightPathLedger.
     */
    fun onFishContactPathAvailable(
        pathId: String?,
        maskSha256: String,
        maskVersion: Long,
        geometryVersion: Long,
        contactPointNormalizedSource: WaterLightPathPoint,
        observedAtUptimeMs: Long,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || observedAtUptimeMs < 0L) return false
        if (revealDecisionState in setOf(
                RecognitionRevealDecisionState.ORB_ONLY_READY,
                RecognitionRevealDecisionState.STATIC_RESULT,
                RecognitionRevealDecisionState.RECOGNITION_FAILED,
                RecognitionRevealDecisionState.CANCELLED,
            )
        ) return false
        val activeIdentity = identity ?: return false
        val suppliedMaskSha = maskSha256.trim()
        val normalizedMaskSha = suppliedMaskSha.takeIf {
            it.matches(Regex("(?i)^[a-f0-9]{64}$"))
        }?.lowercase() ?: return false
        if (!maskTrusted || activeMaskSha256 != normalizedMaskSha || activeMaskVersion != maskVersion ||
            maskVersion < 0L || geometryVersion <= 0L || !photoTransformReady ||
            activePhotoGeometryVersion != geometryVersion ||
            !contactPointNormalizedSource.isValid() ||
            contactPointNormalizedSource.x !in 0f..1f ||
            contactPointNormalizedSource.y !in 0f..1f
        ) return false
        val expectedPathId = "waterlight:${activeIdentity.sessionId}:${activeIdentity.attemptId}:${activeIdentity.imageId}:" +
            "${activeIdentity.photoContentVersion}:$geometryVersion:mask:${suppliedMaskSha.take(16)}:$maskVersion:" +
            "${String.format(java.util.Locale.US, "%.6f", contactPointNormalizedSource.x)}:" +
            String.format(java.util.Locale.US, "%.6f", contactPointNormalizedSource.y)
        if (pathId.isNullOrBlank() || pathId != expectedPathId) return false
        val existingPathId = activeFishContactPathId
        val existingPoint = activeMaskContactPointNormalizedSource
        if ((existingPathId != null && existingPathId != pathId) ||
            (existingPoint != null && existingPoint != contactPointNormalizedSource)
        ) return false
        activeMaskGeometryVersion = geometryVersion
        activeMaskContactPointNormalizedSource = contactPointNormalizedSource
        activeFishContactPathId = pathId
        emitGateProducerReceipt(
            RecognitionGateId.MASK_CONTOUR_PSTAR,
            sourceEvent = "PSTAR_PATH_VALIDATED:$pathId",
            stage = currentStage,
            kfId = "KF10",
            geometryVersion = geometryVersion,
            contentHash = normalizedMaskSha,
            nowMs = observedAtUptimeMs,
        )
        return true
    }

    /** Validate the Controller endpoint without publishing a downstream-visible binding. */
    fun prepareFishPathSnapshot(
        snapshot: RecognitionSnapshot,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || !snapshot.isValid()) return false
        val active = identity ?: return false
        if (snapshot.sessionId != active.sessionId ||
            snapshot.attemptId != active.attemptId || snapshot.imageId != active.imageId ||
            snapshot.photoSha256 != active.photoSha256 || snapshot.photoContentVersion != active.photoContentVersion ||
            !maskTrusted || snapshot.maskSha256 != activeMaskSha256 || snapshot.maskVersion != activeMaskVersion ||
            snapshot.geometryVersion != activeMaskGeometryVersion ||
            snapshot.pStarNormalizedSource != activeMaskContactPointNormalizedSource ||
            snapshot.fishPathId != activeFishContactPathId || snapshot.fishPathId != fishContactPathId ||
            snapshot.returnPathId != fishContactPathId
        ) return false
        val current = fishPathSnapshot
        if (current != null && current != snapshot) return false
        val prepared = preparedFishPathSnapshot
        if (prepared != null && prepared != snapshot) return false
        preparedFishPathSnapshot = snapshot
        return true
    }

    /** Controller commits only the exact immutable snapshot named by the shared coordinator receipt. */
    fun commitFishPathBinding(
        receipt: RecognitionPathBindingCommitReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!receipt.isValid() || !isCurrent(currentIdentity)) return false
        val active = identity ?: return false
        val candidate = preparedFishPathSnapshot ?: fishPathSnapshot ?: return false
        val expectedHash = candidate.calculateContentSha256()
        val pathIdentity = receipt.identity
        if (pathIdentity.recognitionSessionId != active.sessionId || pathIdentity.attemptId != active.attemptId ||
            pathIdentity.photoId != active.imageId || pathIdentity.photoIdentityHash != active.photoSha256 ||
            pathIdentity.pathSnapshotContentHash != expectedHash || pathIdentity.fishPathId != candidate.fishPathId ||
            pathIdentity.maskSha256 != candidate.maskSha256 || pathIdentity.maskVersion != candidate.maskVersion ||
            pathIdentity.geometryVersion != candidate.geometryVersion
        ) return false
        if (fishPathSnapshot != null && fishPathSnapshot != candidate) return false
        fishPathSnapshot = candidate
        preparedFishPathSnapshot = null
        bumpEventSequence()
        return true
    }

    /** Compensation is valid only before the caller publishes the shared commit receipt. */
    fun abortFishPathBinding(receipt: RecognitionPathBindingCommitReceipt): Boolean {
        val current = identity ?: return false
        if (receipt.identity.attemptId != current.attemptId ||
            receipt.identity.recognitionSessionId != current.sessionId
        ) return false
        val candidate = preparedFishPathSnapshot ?: fishPathSnapshot ?: return false
        if (candidate.calculateContentSha256() != receipt.identity.pathSnapshotContentHash) return false
        preparedFishPathSnapshot = null
        if (fishPathSnapshot == candidate) fishPathSnapshot = null
        return true
    }

    /** Compatibility path for controller-only fixtures; production uses the shared coordinator. */
    fun onFishPathSnapshot(
        snapshot: RecognitionSnapshot,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!prepareFishPathSnapshot(snapshot, currentIdentity)) return false
        val active = identity ?: return false
        val receipt = RecognitionPathBindingCommitReceipt(
            receiptId = "controller-fixture:${active.attemptId}:${snapshot.calculateContentSha256()}",
            identity = RecognitionPathBindingIdentity(
                recognitionSessionId = snapshot.sessionId,
                attemptId = snapshot.attemptId,
                photoId = snapshot.imageId,
                photoIdentityHash = snapshot.photoSha256,
                pathSnapshotContentHash = snapshot.calculateContentSha256(),
                fishPathId = snapshot.fishPathId,
                maskSha256 = snapshot.maskSha256,
                maskVersion = snapshot.maskVersion,
                geometryVersion = snapshot.geometryVersion,
            ),
            committedAtUptimeMs = snapshot.creationTimestampMonotonicMs,
        )
        return commitFishPathBinding(receipt, currentIdentity)
    }

    /** Stores only the real Processing ledger route used by the ORB_ONLY_READY branch. */
    fun onOrbOnlyReturnPathAvailable(
        snapshot: RecognitionOrbOnlyReturnPathSnapshot,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || !snapshot.isValid()) return false
        val active = identity ?: return false
        if (snapshot.sessionId != active.sessionId || snapshot.attemptId != active.attemptId ||
            snapshot.imageId != active.imageId || snapshot.photoSha256 != active.photoSha256 ||
            snapshot.photoContentVersion != active.photoContentVersion
        ) return false
        val current = orbOnlyReturnPathSnapshot
        if (current != null && current != snapshot) return false
        orbOnlyReturnPathSnapshot = snapshot
        return true
    }

    /** Accepts only a Canvas receipt for the current Result-host RETURN route. */
    fun onOrbReturnRenderComplete(
        receipt: RecognitionOrbReturnRenderReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || currentStage != RecognitionSceneStage.ORB_RETURN) return false
        val active = identity ?: return false
        if (!RecognitionOrbReturnRenderContract.isComplete(
                identity = active,
                snapshot = fishPathSnapshot.takeIf {
                    revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY
                },
                resultGeometryVersion = receipt.resultGeometryVersion,
                receipt = receipt,
                orbOnlySnapshot = orbOnlyReturnPathSnapshot.takeIf {
                    revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY
                },
            )
        ) return false
        val previous = orbReturnRenderReceipt
        if (previous != null && receipt.drawPassSequence <= previous.drawPassSequence) return false
        orbReturnRenderReceipt = receipt
        bumpEventSequence()
        emitGateProducerReceipt(
            RecognitionGateId.RETURN_RENDER,
            sourceEvent = "ORB_RETURN_RENDER_RECEIPT:${receipt.drawPassSequence}",
            stage = receipt.stage,
            kfId = "KF14",
            geometryVersion = receipt.resultGeometryVersion,
            contentHash = receipt.pathId,
            snapshotId = fishPathSnapshot?.fishPathId,
            snapshotContentHash = fishPathSnapshot?.calculateContentSha256(),
            nowMs = receipt.observedAtUptimeMs,
        )
        return true
    }

    fun orbReturnRenderReceiptReady(): Boolean = orbReturnRenderReceipt != null

    fun orbReturnComplete(): Boolean = orbReturnComplete

    /** Samples and advances at most one event-gated stage. MANUAL never advances here. */
    /** Pure stage read. Time advancement is an explicit command through [advanceSceneStage]. */
    fun currentSceneStage(
        @Suppress("UNUSED_PARAMETER") nowMs: Long,
        @Suppress("UNUSED_PARAMETER") trustedMask: Boolean = false,
        @Suppress("UNUSED_PARAMETER") subjectTerminal: Boolean = false,
        @Suppress("UNUSED_PARAMETER") successfulRevealAllowed: Boolean = true,
    ): RecognitionSceneStage = currentStage

    /** Samples and advances at most one event-gated stage. MANUAL never advances here. */
    fun advanceSceneStage(
        nowMs: Long,
        trustedMask: Boolean = false,
        subjectTerminal: Boolean = false,
        successfulRevealAllowed: Boolean = true,
    ): RecognitionSceneStage {
        @Suppress("UNUSED_VARIABLE") val ignoredLegacyStageSignals = trustedMask to subjectTerminal
        if (mode == ScenePlaybackMode.MANUAL) {
            updatePreviewCompletion(nowMs)
            return currentStage
        }
        if (!photoFirstFrameCommitted || paused || failed) return currentStage
        val elapsed = stageElapsedMs(nowMs)
        val progress = stageProgress(nowMs)
        val required = if (diagnosticAuto) maxOf(DIAGNOSTIC_STEP_DURATION_MS, minimum(currentStage)) else minimum(currentStage)
        if (elapsed < required) return currentStage
        if (!canAdvance(currentStage, successfulRevealAllowed)) {
            val nextWaitReason = waitingReason() ?: modelGates.waitingReason ?: "WAITING_FOR_STAGE_EVENT_OR_MODEL_GATE"
            if (stageGateWaitStartedAtMs == null || stageGateWaitReason != nextWaitReason) {
                stageGateWaitStartedAtMs = nowMs
                stageGateWaitReason = nextWaitReason
                emitStageEvent(
                    action = RecognitionSceneStageEventAction.BLOCKED,
                    stage = currentStage,
                    nowMs = nowMs,
                    progress = progress,
                    waitingReason = nextWaitReason,
                )
            }
            return currentStage
        }
        if (!isStageAdvanceAuthorized(currentStage, nowMs)) {
            val nextWaitReason = stageAdvanceBlockReasonProvider?.invoke(currentStage, nowMs)
                ?.takeIf(String::isNotBlank)
                ?: "WAITING_FOR_STAGE_ADVANCE_AUTHORIZATION"
            if (stageGateWaitStartedAtMs == null || stageGateWaitReason != nextWaitReason) {
                stageGateWaitStartedAtMs = nowMs
                stageGateWaitReason = nextWaitReason
                emitStageEvent(
                    action = RecognitionSceneStageEventAction.BLOCKED,
                    stage = currentStage,
                    nowMs = nowMs,
                    progress = progress,
                    waitingReason = nextWaitReason,
                )
            }
            return currentStage
        }
        val next = next(currentStage, successfulRevealAllowed)
        if (next == currentStage) return currentStage
        val previousStage = currentStage
        bumpEventSequence()
        closeStage(
            stage = previousStage,
            endedAtMs = nowMs,
            sequence = eventSequence,
        )
        currentStage = next
        stageStartedAtMs = nowMs
        stageGateWaitStartedAtMs = null
        stageGateWaitReason = null
        lastObservedGeometryVersion = 0L
        stageElapsedBeforePauseMs = 0L
        autoElapsedBeforePauseMs = 0L
        autoStartedAtMs = nowMs.takeIf { diagnosticAuto }
        previewCompleted = false
        emitStageEvent(
            action = RecognitionSceneStageEventAction.ENTERED,
            stage = next,
            nowMs = nowMs,
            progress = 0f,
            waitingReason = null,
        )
        if (next == RecognitionSceneStage.ORB_WAKE) submitCachedOrbAnchorReceipt(nowMs)
        return currentStage
    }

    fun presentedStage(): RecognitionSceneStage = currentStage

    fun presentedPhase(): RecognitionPhase = if (failed) RecognitionPhase.FAILURE else currentStage.toRecognitionPhase()

    fun phaseElapsedMs(nowMs: Long): Long = stageElapsedMs(nowMs)

    fun stageElapsedMs(nowMs: Long): Long {
        if (mode == ScenePlaybackMode.MANUAL) return previewElapsedMsWithoutUpdate(nowMs)
        if (diagnosticAuto) return autoStageElapsedMs(nowMs)
        if (paused) return stageElapsedBeforePauseMs
        return if (stageStartedAtMs == UNSET) 0L else (nowMs - stageStartedAtMs).coerceAtLeast(0L)
    }

    fun stageProgress(nowMs: Long): Float {
        val duration = if (mode == ScenePlaybackMode.MANUAL || diagnosticAuto) DIAGNOSTIC_STEP_DURATION_MS else minimum(currentStage)
        if (duration <= 0L) return if (currentStage == RecognitionSceneStage.PHOTO_STABLE) 1f else 0f
        return (stageElapsedMs(nowMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    }

    fun opticalReferenceElapsedMs(
        nowMs: Long,
        @Suppress("UNUSED_PARAMETER") trustedMask: Boolean = false,
        @Suppress("UNUSED_PARAMETER") subjectTerminal: Boolean = false,
    ): Long = sceneElapsedMs(nowMs)

    fun currentFrame(
        currentIdentity: RecognitionSceneIdentity,
        nowMs: Long,
        geometryVersion: Long,
        reducedMotion: Boolean = false,
        energyEvent: EnergyEvent? = null,
    ): RecognitionSceneFrame {
        val elapsed = stageElapsedMs(nowMs)
        val progress = stageProgress(nowMs)
        val reference = opticalReferenceElapsedMs(nowMs)
        val sceneElapsed = sceneElapsedMs(nowMs)
        val gates = modelGates
        lastObservedGeometryVersion = geometryVersion
        val resultSubstage = acceptedResultHandoffEvents.lastOrNull()?.substage
        return RecognitionSceneCoordinator.frameForStage(
            identity = currentIdentity,
            sceneElapsedMs = sceneElapsed,
            opticalReferenceElapsedMs = reference,
            geometryVersion = geometryVersion,
            stage = currentStage,
            stageElapsedMs = elapsed,
            stageProgress = progress,
            playbackMode = mode,
            paused = paused,
            reducedMotion = reducedMotion,
            modelGates = gates,
            eventSequence = eventSequence,
            monotonicTimestampMs = nowMs.coerceAtLeast(0L),
            energyEvent = energyEvent,
            stageEventComplete = stageEventComplete(currentStage, nowMs),
            resultHandoffSubstage = resultSubstage,
            resultInfoArrivalProgress = if (ResultHandoffSubstage.RESULT_INFO_ARRIVAL in completedResultHandoffSubstages || resultSceneStable) 1f else 0f,
            resultSceneStable = resultSceneStable,
            taskEnergyMerged = orbReturnComplete,
            orbToGlyphAccepted = orbToGlyphComplete,
        )
    }

    /** Compatibility accessor projects the selected reveal stage into its stage-local time domain. */
    fun revealElapsedMs(nowMs: Long): Long = if (currentStage.ordinal >= RecognitionSceneStage.ORB_RETURN.ordinal) {
        (minimum(currentStage) * stageProgress(nowMs)).toLong()
    } else 0L

    fun fishPathSnapshotReady(): Boolean = fishPathSnapshot != null

    /** Result can mount at Stage 10; Result geometry, Glyph, RETURN render and event gates complete there. */
    fun resultVisualReady(nowMs: Long): Boolean = !failed && photoFirstFrameCommitted &&
        currentStage == RecognitionSceneStage.ORB_RETURN && classifierReady && slimSamTerminal &&
        revealDecisionReady && orbAnchorReady &&
        (!maskTrusted || revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY ||
            (contourValid && fishPathSnapshot != null)) &&
        stageElapsedMs(nowMs) >= 0L

    /** Read-only AUTO gate evidence. Conditions mirror canAdvance; no receipt or state is synthesized. */
    fun gateSnapshot(nowMs: Long, successfulRevealAllowed: Boolean = true): Map<String, Any?> {
        val missing = mutableListOf<String>()
        fun requireGate(name: String, ready: Boolean) { if (!ready) missing += name }
        when (currentStage) {
            RecognitionSceneStage.PHOTO_STABLE -> {
                requireGate("photoFirstFrameCommitted", photoFirstFrameCommitted)
                requireGate("photoTransformReady", photoTransformReady)
            }
            RecognitionSceneStage.ORB_WAKE -> {
                requireGate("photoTransformReady", photoTransformReady)
                requireGate("orbAnchorReady", orbAnchorReady)
            }
            RecognitionSceneStage.ORB_RELEASE -> {
                requireGate("releasePathReady", releasePathReady); requireGate("orbAnchorReady", orbAnchorReady)
                requireGate("photoTransformReady", photoTransformReady)
            }
            RecognitionSceneStage.PERIMETER_ARRIVAL -> {
                requireGate("detectorReady", detectorReady); requireGate("photoTransformReady", photoTransformReady)
                requireGate("perimeterArrivalPathReady", perimeterArrivalPathReady)
                requireGate("perimeterArrivalPresented", perimeterArrivalPresented)
            }
            RecognitionSceneStage.PATH_TO_FISH -> {
                requireGate("detectorReady", detectorReady); requireGate("photoTransformReady", photoTransformReady)
                requireGate("classifierReady", classifierReady); requireGate("slimSamTerminal", slimSamTerminal)
                requireGate("revealDecisionReady", revealDecisionReady)
                requireGate("revealDecisionState", revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY ||
                    revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY)
                if (revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY) {
                    requireGate("maskTrusted", maskTrusted); requireGate("fishContactPathReady", fishContactPathReady)
                }
            }
            RecognitionSceneStage.CONTOUR_A, RecognitionSceneStage.CONTOUR_B, RecognitionSceneStage.CONTOUR_C -> {
                requireGate("fishFocusDecision", revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY)
                requireGate("maskTrusted", maskTrusted); requireGate("fishContactPathReady", fishContactPathReady)
                requireGate("contourValid", contourValid); requireGate("contourClosed", contourClosed)
            }
            RecognitionSceneStage.FISH_GOLD_PEAK -> {
                requireGate("fishFocusDecision", revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY)
                requireGate("maskTrusted", maskTrusted); requireGate("fishContactPathReady", fishContactPathReady)
                requireGate("contourValid", contourValid); requireGate("contourClosed", contourClosed)
                requireGate("fishGoldComplete", fishGoldComplete); requireGate("classifierReady", classifierReady)
                requireGate("revealDecisionReady", revealDecisionReady)
            }
            RecognitionSceneStage.ORB_RETURN, RecognitionSceneStage.ORB_TO_NAME,
            RecognitionSceneStage.SPECIES_NAME_REVEAL, RecognitionSceneStage.RESIDUE_SETTLE -> {
                requireGate("successfulRevealAllowed", successfulRevealAllowed)
                requireGate("revealDecisionState", revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY ||
                    revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY)
                when (currentStage) {
                    RecognitionSceneStage.ORB_RETURN -> {
                        requireGate("fishPathSnapshotReady", !maskTrusted ||
                            revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY || fishPathSnapshot != null)
                        requireGate("orbReturnRenderReceiptReady", orbReturnRenderReceipt != null)
                        requireGate("orbReturnComplete", orbReturnComplete); requireGate("orbAnchorReady", orbAnchorReady)
                    }
                    RecognitionSceneStage.ORB_TO_NAME -> {
                        requireGate("orbToGlyphComplete", orbToGlyphComplete); requireGate("glyphAvailable", glyphAvailable)
                    }
                    RecognitionSceneStage.SPECIES_NAME_REVEAL -> {
                        requireGate("glyphRevealComplete", glyphRevealComplete); requireGate("glyphAvailable", glyphAvailable)
                        requireGate("nameStable", ResultHandoffSubstage.NAME_STABLE in completedResultHandoffSubstages)
                    }
                    else -> requireGate("residueSettleComplete", residueSettleComplete)
                }
            }
        }
        return linkedMapOf(
            "stage" to currentStage.name, "stageElapsedMs" to stageElapsedMs(nowMs),
            "sceneElapsedMs" to sceneElapsedMs(nowMs), "minVisibleMs" to minimum(currentStage),
            "modelTerminal" to (classifierReady && slimSamTerminal), "classifierReady" to classifierReady,
            "slimSamTerminal" to slimSamTerminal, "revealDecisionReady" to revealDecisionReady,
            "revealDecisionState" to revealDecisionState.name, "maskTrusted" to maskTrusted,
            "contourValid" to contourValid, "contourClosed" to contourClosed,
            "photoGeometryVersion" to activePhotoGeometryVersion, "maskGeometryVersion" to activeMaskGeometryVersion,
            "maskSha256" to activeMaskSha256, "maskVersion" to activeMaskVersion,
            "fishContactPathReady" to fishContactPathReady, "fishPathSnapshotReady" to (fishPathSnapshot != null),
            "fishPathId" to activeFishContactPathId, "fishGoldComplete" to fishGoldComplete,
            "orbReturnComplete" to orbReturnComplete, "orbAnchorReady" to orbAnchorReady,
            "glyphAvailable" to glyphAvailable, "orbToGlyphComplete" to orbToGlyphComplete,
            "glyphRevealComplete" to glyphRevealComplete, "residueSettleComplete" to residueSettleComplete,
            "resultGeometryState" to resultGeometryState.name, "eventSequence" to eventSequence,
            "lastAcceptedEventSequence" to lastAcceptedEventSequence,
            "lastRejectedEvent" to lastRejectedEnergyEvent?.reason?.name,
            "unmetConditions" to missing.toList(),
        )
    }

    fun sample(authoritativeReferenceMs: Long, nowMs: Long): Long {
        @Suppress("UNUSED_VARIABLE") val compatibilityReference = authoritativeReferenceMs.coerceAtLeast(0L)
        if (mode == ScenePlaybackMode.MANUAL) {
            updatePreviewCompletion(nowMs)
            return sceneElapsedMs(nowMs)
        }
        return opticalReferenceElapsedMs(nowMs)
    }

    fun prepareInitialStepPreviewForPhoto(identity: RecognitionSceneIdentity, debugBuild: Boolean, nowMs: Long) =
        beginNewSession(identity, debugBuild, nowMs)

    fun beginStepPreview(
        stage: RecognitionSceneStage,
        nowMs: Long,
        startImmediately: Boolean = true,
    ) {
        if (stage.ordinal > currentStage.ordinal && stageAdvanceAuthorizer != null) {
            if (stage.ordinal != currentStage.ordinal + 1 ||
                !canAdvance(currentStage, successfulRevealAllowed = true) ||
                !isStageAdvanceAuthorized(currentStage, nowMs)
            ) return
        }
        mode = ScenePlaybackMode.MANUAL
        currentStage = stage
        paused = !startImmediately
        previewCompleted = false
        previewElapsedBeforePauseMs = 0L
        previewStartedAtMs = nowMs.takeIf { startImmediately && photoFirstFrameCommitted }
        if (startImmediately && photoFirstFrameCommitted) startSceneClock(nowMs)
        diagnosticAuto = false
        autoStartedAtMs = null
        autoElapsedBeforePauseMs = 0L
        if (photoFirstFrameCommitted && stageStartedAtMs == UNSET) stageStartedAtMs = nowMs
        bumpEventSequence()
    }

    fun advanceToNextStage(nowMs: Long): RecognitionSceneStage? {
        if (mode != ScenePlaybackMode.MANUAL || !photoFirstFrameCommitted ||
            currentStage == RecognitionSceneStage.entries.last()
        ) return null
        if (stageAdvanceAuthorizer != null &&
            (!canAdvance(currentStage, successfulRevealAllowed = true) ||
                !isStageAdvanceAuthorized(currentStage, nowMs))
        ) return null
        val next = RecognitionSceneStage.entries[currentStage.ordinal + 1]
        beginStepPreview(next, nowMs)
        return next
    }

    fun returnToPreviousStage(nowMs: Long): RecognitionSceneStage? {
        if (mode != ScenePlaybackMode.MANUAL || !photoFirstFrameCommitted ||
            currentStage == RecognitionSceneStage.entries.first()
        ) return null
        val previous = RecognitionSceneStage.entries[currentStage.ordinal - 1]
        beginStepPreview(previous, nowMs)
        return previous
    }

    fun restartCurrentStage(nowMs: Long) = beginStepPreview(currentStage, nowMs)

    fun previewElapsedMs(nowMs: Long): Long {
        updatePreviewCompletion(nowMs)
        return previewElapsedMsWithoutUpdate(nowMs)
    }

    fun previewProgress(nowMs: Long): Float =
        (previewElapsedMs(nowMs).toFloat() / DIAGNOSTIC_STEP_DURATION_MS).coerceIn(0f, 1f)

    fun previewRemainingMs(nowMs: Long): Long =
        (DIAGNOSTIC_STEP_DURATION_MS - previewElapsedMs(nowMs)).coerceAtLeast(0L)

    fun seek(stage: RecognitionSceneStage, nowMs: Long) = beginStepPreview(stage, nowMs)

    fun step(delta: Int, @Suppress("UNUSED_PARAMETER") currentStage: RecognitionSceneStage, nowMs: Long) {
        val nextIndex = (this.currentStage.ordinal + delta).coerceIn(0, RecognitionSceneStage.entries.lastIndex)
        beginStepPreview(RecognitionSceneStage.entries[nextIndex], nowMs)
    }

    fun pause(@Suppress("UNUSED_PARAMETER") authoritativeReferenceMs: Long, nowMs: Long) {
        if (paused) return
        if (mode == ScenePlaybackMode.MANUAL) {
            previewElapsedBeforePauseMs = previewElapsedMsWithoutUpdate(nowMs)
            previewStartedAtMs = null
            previewCompleted = previewElapsedBeforePauseMs >= DIAGNOSTIC_STEP_DURATION_MS
        } else if (diagnosticAuto) {
            autoElapsedBeforePauseMs = autoStageElapsedMs(nowMs).coerceAtMost(DIAGNOSTIC_STEP_DURATION_MS)
            autoStartedAtMs = null
        } else {
            stageElapsedBeforePauseMs = stageElapsedMs(nowMs)
            stageStartedAtMs = UNSET
        }
        paused = true
        stopSceneClock(nowMs)
    }

    fun resume(@Suppress("UNUSED_PARAMETER") authoritativeReferenceMs: Long, nowMs: Long) {
        if (!paused || previewCompleted) return
        if (mode == ScenePlaybackMode.MANUAL) previewStartedAtMs = nowMs
        else if (diagnosticAuto) autoStartedAtMs = nowMs
        else stageStartedAtMs = nowMs - stageElapsedBeforePauseMs
        paused = false
        startSceneClock(nowMs)
    }

    fun playAuto(authoritativeReferenceMs: Long, nowMs: Long) = playProductionTimeline(authoritativeReferenceMs, nowMs)

    /** Switch to production pace while retaining the selected stage and its current visual progress. */
    fun playProductionTimeline(@Suppress("UNUSED_PARAMETER") authoritativeReferenceMs: Long, nowMs: Long) {
        val progress = stageProgress(nowMs)
        val elapsed = (minimum(currentStage) * progress).toLong()
        mode = ScenePlaybackMode.AUTO
        diagnosticAuto = false
        paused = false
        previewCompleted = false
        previewStartedAtMs = null
        previewElapsedBeforePauseMs = 0L
        stageElapsedBeforePauseMs = elapsed
        stageStartedAtMs = if (photoFirstFrameCommitted) nowMs - elapsed else UNSET
        if (photoFirstFrameCommitted) startSceneClock(nowMs)
        autoStartedAtMs = null
        autoElapsedBeforePauseMs = 0L
    }

    /** Debug AUTO uses the same stage and event gates with a 3s minimum per stage. */
    fun playDiagnosticAuto(@Suppress("UNUSED_PARAMETER") authoritativeReferenceMs: Long, nowMs: Long) {
        val elapsed = previewElapsedMsWithoutUpdate(nowMs)
        mode = ScenePlaybackMode.AUTO
        diagnosticAuto = true
        paused = false
        previewCompleted = false
        previewStartedAtMs = null
        previewElapsedBeforePauseMs = 0L
        autoElapsedBeforePauseMs = elapsed
        autoStartedAtMs = nowMs.takeIf { photoFirstFrameCommitted }
        if (photoFirstFrameCommitted) startSceneClock(nowMs)
    }

    fun switchToStepDiagnostic(@Suppress("UNUSED_PARAMETER") authoritativeReferenceMs: Long, nowMs: Long) {
        val progress = stageProgress(nowMs)
        beginStepPreview(currentStage, nowMs, startImmediately = photoFirstFrameCommitted)
        previewElapsedBeforePauseMs = (progress * DIAGNOSTIC_STEP_DURATION_MS).toLong()
    }

    /** Compatibility no-op; Result geometry never controls the recognition SceneClock. */
    @Deprecated("Result geometry must not control SceneClock")
    fun holdCurrentPreviewAtStart() {
    }

    fun canControl(): Boolean = photoFirstFrameCommitted

    fun sceneElapsedMs(nowMs: Long): Long {
        val startedAt = sceneClockStartedAtMs ?: return sceneElapsedBeforePauseMs.coerceAtLeast(0L)
        return (sceneElapsedBeforePauseMs + (nowMs - startedAt).coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    private fun canAdvance(stage: RecognitionSceneStage, successfulRevealAllowed: Boolean): Boolean = when (stage) {
        RecognitionSceneStage.PHOTO_STABLE -> photoFirstFrameCommitted && photoTransformReady
        RecognitionSceneStage.ORB_WAKE -> photoTransformReady && orbAnchorReady
        RecognitionSceneStage.ORB_RELEASE -> releasePathReady && orbAnchorReady && photoTransformReady
        RecognitionSceneStage.PERIMETER_ARRIVAL -> detectorReady && photoTransformReady &&
            perimeterArrivalPathReady && perimeterArrivalPresented
        RecognitionSceneStage.PATH_TO_FISH -> detectorReady && photoTransformReady && classifierReady &&
            slimSamTerminal && revealDecisionReady && when (revealDecisionState) {
                RecognitionRevealDecisionState.FISH_FOCUS_READY -> maskTrusted && fishContactPathReady
                RecognitionRevealDecisionState.ORB_ONLY_READY -> true
                else -> false
            }
        RecognitionSceneStage.CONTOUR_A -> revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY &&
            maskTrusted && fishContactPathReady && contourValid && contourClosed && hasContourReceipt(stage)
        RecognitionSceneStage.CONTOUR_B -> revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY &&
            maskTrusted && fishContactPathReady && contourValid && contourClosed && hasContourReceipt(stage)
        RecognitionSceneStage.CONTOUR_C -> revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY &&
            maskTrusted && fishContactPathReady && contourValid && contourClosed && hasContourReceipt(stage)
        RecognitionSceneStage.FISH_GOLD_PEAK -> revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY &&
            maskTrusted && fishContactPathReady && contourValid && contourClosed &&
            fishGoldComplete && classifierReady && revealDecisionReady
        RecognitionSceneStage.ORB_RETURN -> successfulRevealAllowed &&
            revealDecisionState in setOf(RecognitionRevealDecisionState.FISH_FOCUS_READY, RecognitionRevealDecisionState.ORB_ONLY_READY) &&
            (!maskTrusted || revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY || fishPathSnapshot != null) &&
            orbReturnRenderReceipt != null && orbReturnComplete && orbAnchorReady
        RecognitionSceneStage.ORB_TO_NAME -> successfulRevealAllowed &&
            revealDecisionState in setOf(RecognitionRevealDecisionState.FISH_FOCUS_READY, RecognitionRevealDecisionState.ORB_ONLY_READY) &&
            orbToGlyphComplete
        RecognitionSceneStage.SPECIES_NAME_REVEAL -> successfulRevealAllowed &&
            revealDecisionState in setOf(RecognitionRevealDecisionState.FISH_FOCUS_READY, RecognitionRevealDecisionState.ORB_ONLY_READY) &&
            glyphRevealComplete && glyphAvailable &&
            ResultHandoffSubstage.NAME_STABLE in completedResultHandoffSubstages
        RecognitionSceneStage.RESIDUE_SETTLE -> successfulRevealAllowed &&
            revealDecisionState in setOf(RecognitionRevealDecisionState.FISH_FOCUS_READY, RecognitionRevealDecisionState.ORB_ONLY_READY) &&
            residueSettleComplete
    }

    /** One predicate owns both AUTO transition authorization and the emitted stage-complete flag. */
    private fun stageEventComplete(stage: RecognitionSceneStage, nowMs: Long): Boolean =
        canAdvance(stage, successfulRevealAllowed = true) && isStageAdvanceAuthorized(stage, nowMs)

    private fun isStageAdvanceAuthorized(stage: RecognitionSceneStage, nowMs: Long): Boolean =
        stageAdvanceAuthorizer?.invoke(stage, nowMs) != false

    private fun hasContourReceipt(stage: RecognitionSceneStage): Boolean =
        contourRenderReceipts[stage]?.let(RecognitionContourRenderContract::isComplete) == true

    private fun next(stage: RecognitionSceneStage, successfulRevealAllowed: Boolean): RecognitionSceneStage = when (stage) {
        RecognitionSceneStage.PHOTO_STABLE -> RecognitionSceneStage.ORB_WAKE
        RecognitionSceneStage.ORB_WAKE -> RecognitionSceneStage.ORB_RELEASE
        RecognitionSceneStage.ORB_RELEASE -> RecognitionSceneStage.PERIMETER_ARRIVAL
        RecognitionSceneStage.PERIMETER_ARRIVAL -> RecognitionSceneStage.PATH_TO_FISH
        RecognitionSceneStage.PATH_TO_FISH -> if (revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY) {
            RecognitionSceneStage.ORB_RETURN
        } else RecognitionSceneStage.CONTOUR_A
        RecognitionSceneStage.CONTOUR_A -> RecognitionSceneStage.CONTOUR_B
        RecognitionSceneStage.CONTOUR_B -> RecognitionSceneStage.CONTOUR_C
        RecognitionSceneStage.CONTOUR_C -> if (successfulRevealAllowed) RecognitionSceneStage.FISH_GOLD_PEAK else RecognitionSceneStage.ORB_RETURN
        RecognitionSceneStage.FISH_GOLD_PEAK -> RecognitionSceneStage.ORB_RETURN
        RecognitionSceneStage.ORB_RETURN -> RecognitionSceneStage.ORB_TO_NAME
        RecognitionSceneStage.ORB_TO_NAME -> RecognitionSceneStage.SPECIES_NAME_REVEAL
        RecognitionSceneStage.SPECIES_NAME_REVEAL -> RecognitionSceneStage.RESIDUE_SETTLE
        RecognitionSceneStage.RESIDUE_SETTLE -> RecognitionSceneStage.RESIDUE_SETTLE
    }

    private fun minimum(stage: RecognitionSceneStage): Long = minVisibleMs[stage] ?: DEFAULT_MIN_VISIBLE_MS[stage] ?: 0L

    private fun waitingReason(): String? {
        if (failed) return "MODEL_OR_ATTEMPT_FAILED"
        if (!photoFirstFrameCommitted) return "WAITING_FOR_PHOTO_FIRST_FRAME"
        if (mode == ScenePlaybackMode.MANUAL) return when (currentStage) {
            RecognitionSceneStage.PHOTO_STABLE -> null
            RecognitionSceneStage.ORB_WAKE -> if (!orbAnchorReady) "WAITING_FOR_ORB_ANCHOR" else null
            RecognitionSceneStage.ORB_RELEASE -> when {
                !orbAnchorReady -> "WAITING_FOR_ORB_ANCHOR"
                !photoTransformReady -> "WAITING_FOR_PHOTO_TRANSFORM"
                !releasePathReady -> "WAITING_FOR_RENDERED_RELEASE_EVENT"
                else -> null
            }
            RecognitionSceneStage.PERIMETER_ARRIVAL -> when {
                !detectorReady -> "WAITING_FOR_DETECTOR_TARGET"
                !photoTransformReady -> "WAITING_FOR_PHOTO_TRANSFORM"
                !perimeterArrivalPathReady -> "WAITING_FOR_PERIMETER_ARRIVAL_PATH"
                !perimeterArrivalPresented -> "WAITING_FOR_PERIMETER_ARRIVAL_EVENT"
                else -> null
            }
            RecognitionSceneStage.PATH_TO_FISH -> when {
                !detectorReady -> "WAITING_FOR_DETECTOR_TARGET"
                !photoTransformReady -> "WAITING_FOR_PHOTO_TRANSFORM"
                !classifierReady -> "WAITING_FOR_CLASSIFIER"
                !slimSamTerminal -> "WAITING_FOR_SLIMSAM_TERMINAL"
                revealDecisionState == RecognitionRevealDecisionState.WAITING_PSTAR_PATH -> fishPathBindingStatus.name
                revealDecisionState == RecognitionRevealDecisionState.STATIC_RESULT -> "WAITING_FOR_STATIC_RESULT_NAVIGATION"
                !revealDecisionReady -> "WAITING_FOR_REVEAL_BRANCH_DECISION"
                revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY && !fishContactPathReady ->
                    "WAITING_FOR_MASK_BOUND_PSTAR_ABSORB_EVENT"
                else -> null
            }
            RecognitionSceneStage.CONTOUR_A,
            RecognitionSceneStage.CONTOUR_B,
            RecognitionSceneStage.CONTOUR_C,
            RecognitionSceneStage.FISH_GOLD_PEAK -> when {
                !classifierReady -> "WAITING_FOR_CLASSIFIER"
                !slimSamTerminal -> "WAITING_FOR_SLIMSAM_TERMINAL"
                !maskTrusted -> "WAITING_FOR_TRUSTED_MASK"
                !fishContactPathReady -> "WAITING_FOR_MASK_BOUND_PSTAR_ABSORB_EVENT"
                !contourValid -> "WAITING_FOR_REAL_MASK_CONTOUR"
                !contourClosed -> "CONTOUR_NOT_CLOSED"
                !activeMaskGeometryVersion.let { it != null && it == activePhotoGeometryVersion } -> "MASK_GEOMETRY_INVALID"
                currentStage == RecognitionSceneStage.FISH_GOLD_PEAK && !fishGoldComplete -> "WAITING_FOR_FISH_GOLD_EVENT"
                else -> null
            }
            RecognitionSceneStage.ORB_RETURN -> when {
                !classifierReady || !slimSamTerminal -> "WAITING_FOR_MODEL_JOIN"
                !revealDecisionReady -> "WAITING_FOR_REVEAL_BRANCH_DECISION"
                !orbAnchorReady -> "WAITING_FOR_ORB_ANCHOR"
                maskTrusted && !contourValid -> "WAITING_FOR_TRUSTED_CONTOUR"
                !orbReturnComplete -> "WAITING_FOR_RETURN_ENERGY_EVENT"
                else -> null
            }
            RecognitionSceneStage.ORB_TO_NAME -> when {
                !orbReturnComplete -> "WAITING_FOR_ORB_ENERGY_RECEIVE_EVENT"
                !orbToGlyphComplete -> "WAITING_FOR_ORB_TO_GLYPH_COMPLETION"
                else -> null
            }
            RecognitionSceneStage.SPECIES_NAME_REVEAL -> when {
                !glyphAvailable -> "WAITING_FOR_REAL_CLASSIFIER_GLYPH"
                !glyphRevealComplete -> "WAITING_FOR_GLYPH_REVEAL_COMPLETION"
                else -> null
            }
            RecognitionSceneStage.RESIDUE_SETTLE -> when {
                !glyphAvailable -> "WAITING_FOR_REAL_CLASSIFIER_GLYPH"
                !residueSettleComplete -> "WAITING_FOR_RESIDUE_SETTLE_COMPLETION"
                else -> null
            }
        }
        if (stageElapsedBeforePauseMs >= minimum(currentStage) || stageElapsedMs(lastNowMs) >= minimum(currentStage)) {
            if (!canAdvance(currentStage, successfulRevealAllowed = classifierReady && revealDecisionReady)) {
                return when (currentStage) {
                    RecognitionSceneStage.PHOTO_STABLE -> if (!photoTransformReady) {
                        "WAITING_FOR_PROCESSING_GEOMETRY"
                    } else "WAITING_FOR_PHOTO_FIRST_FRAME_AND_GEOMETRY_GATES"
                    RecognitionSceneStage.ORB_WAKE -> when {
                        !photoTransformReady -> "WAITING_FOR_PROCESSING_GEOMETRY"
                        !orbAnchorReady -> "WAITING_FOR_ORB_ANCHOR"
                        else -> "WAITING_FOR_GEOMETRY_AND_ORB_ANCHOR_GATES"
                    }
                    RecognitionSceneStage.ORB_RELEASE -> when {
                        !photoTransformReady -> "WAITING_FOR_PHOTO_TRANSFORM"
                        !releasePathReady -> "WAITING_FOR_RENDERED_RELEASE_EVENT"
                        else -> "WAITING_FOR_RELEASE_PATH_AND_PERIMETER_ARRIVAL"
                    }
                    RecognitionSceneStage.PERIMETER_ARRIVAL -> when {
                        !detectorReady -> "WAITING_FOR_DETECTOR_TARGET"
                        !photoTransformReady -> "WAITING_FOR_PHOTO_TRANSFORM"
                        !perimeterArrivalPathReady -> "WAITING_FOR_PERIMETER_ARRIVAL_PATH"
                        else -> "WAITING_FOR_PERIMETER_ARRIVAL_EVENT"
                    }
                    RecognitionSceneStage.PATH_TO_FISH -> when {
                        !classifierReady -> "WAITING_FOR_CLASSIFIER"
                        !slimSamTerminal -> "WAITING_FOR_SLIMSAM_TERMINAL"
                        revealDecisionState == RecognitionRevealDecisionState.WAITING_PSTAR_PATH -> "WAITING_FOR_PSTAR_PATH"
                        revealDecisionState == RecognitionRevealDecisionState.STATIC_RESULT ->
                            "WAITING_FOR_STATIC_RESULT_NAVIGATION"
                        !revealDecisionReady -> "WAITING_FOR_REVEAL_BRANCH_DECISION"
                        revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY && !fishContactPathReady ->
                            "WAITING_FOR_MASK_BOUND_PSTAR_ABSORB_EVENT"
                        else -> null
                    }
                    RecognitionSceneStage.CONTOUR_A,
                    RecognitionSceneStage.CONTOUR_B,
                    RecognitionSceneStage.CONTOUR_C,
                    RecognitionSceneStage.FISH_GOLD_PEAK -> when {
                        !maskTrusted -> "WAITING_FOR_TRUSTED_MASK"
                        !contourValid -> "WAITING_FOR_REAL_MASK_CONTOUR"
                        !contourClosed -> "CONTOUR_NOT_CLOSED"
                        !fishContactPathReady -> "WAITING_FOR_MASK_BOUND_PSTAR_ABSORB_EVENT"
                        else -> "MASK_GEOMETRY_INVALID"
                    }
                    RecognitionSceneStage.ORB_RETURN -> "WAITING_FOR_RETURN_RENDER_RECEIPT_OR_COMPLETION"
                    RecognitionSceneStage.ORB_TO_NAME -> "WAITING_FOR_ORB_TO_GLYPH_COMPLETION"
                    RecognitionSceneStage.SPECIES_NAME_REVEAL -> "WAITING_FOR_GLYPH_REVEAL_COMPLETION"
                    RecognitionSceneStage.RESIDUE_SETTLE -> "WAITING_FOR_RESIDUE_SETTLE_COMPLETION"
                    else -> null
                }
            }
        }
        return null
    }

    private var lastNowMs: Long = 0L

    private fun matchesActiveMaskPathId(pathId: String?, geometryVersion: Long): Boolean =
        !pathId.isNullOrBlank() &&
            pathId == activeFishContactPathId &&
            activeMaskGeometryVersion == geometryVersion &&
            activePhotoGeometryVersion == geometryVersion &&
            activeMaskContactPointNormalizedSource != null

    private fun invalidateMaskContactPath() {
        val routeWasActive = revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY &&
            currentStage in setOf(
                RecognitionSceneStage.CONTOUR_A,
                RecognitionSceneStage.CONTOUR_B,
                RecognitionSceneStage.CONTOUR_C,
                RecognitionSceneStage.FISH_GOLD_PEAK,
            )
        activeMaskGeometryVersion = null
        activeMaskContactPointNormalizedSource = null
        activeFishContactPathId = null
        fishContactPathId = null
        fishPathSnapshot = null
        preparedFishPathSnapshot = null
        fishContactPathReady = false
        fishPathBindingStatus = RecognitionFishPathBindingStatus.WAITING_FOR_PHOTO_GEOMETRY
        contourRenderReceipts.clear()
        lastContourDrawPassSequence = 0L
        fishGoldComplete = false
        orbReturnComplete = false
        orbReturnRenderReceipt = null
        orbToGlyphComplete = false
        orbCoreDissolveReceipt = null
        glyphRevealComplete = false
        glyphReadiness = RecognitionGlyphReadiness()
        glyphAvailable = false
        residueSettleComplete = false
        residueRenderReceipt = null
        if (routeWasActive) onRevealDecision(RecognitionRevealDecisionState.ORB_ONLY_READY, lastNowMs, identity)
    }

    private fun isCurrent(candidate: RecognitionSceneIdentity?): Boolean =
        if (identity == null) candidate == null else candidate == identity

    private fun resetClockState(nowMs: Long) {
        currentStage = RecognitionSceneStage.PHOTO_STABLE
        paused = false
        previewCompleted = false
        previewStartedAtMs = null
        sceneElapsedBeforePauseMs = 0L
        sceneClockStartedAtMs = null
        previewElapsedBeforePauseMs = 0L
        diagnosticAuto = false
        autoElapsedBeforePauseMs = 0L
        autoStartedAtMs = null
        resultGeometryVersions = emptySet()
        stageStartedAtMs = nowMs
        sceneStartedAtMs = nowMs
        stageElapsedBeforePauseMs = 0L
        eventSequence = 1L
        lastAcceptedEventSequence = 0L
        lastAcceptedEventTimestampMs = 0L
        acceptedEnergyEvents.clear()
        acceptedEnergyEventTrace.clear()
        pendingEnergyPathRenderReceipts.clear()
        completedEnergyPathRenderEventIds.clear()
        acceptedResultHandoffEvents.clear()
        completedResultHandoffSubstages.clear()
        lastResultHandoffEventSequence = 0L
        lastResultHandoffTimestampMs = 0L
        resultTransactionRevision += 1L
        resultTransactionTokenSequence = 0L
        resultTransactionInDoubt = false
        committedResultSnapshotId = null
        committedResultSnapshotContentHash = null
        preparedResultTransactions.clear()
        acceptedResultTransactionPayloads.clear()
        resultGateReceiptOutbox.clear()
        publishedResultTransactions.clear()
        preparedSceneOwnerTransfers.clear()
        stageTimeline.clear()
        stageGateWaitStartedAtMs = null
        stageGateWaitReason = null
        photoFirstFrameReceiptAccepted = false
        lastObservedGeometryVersion = 0L
        resultSceneStable = false
        resultSceneOwnerTransferReceiptId = null
        detectorReady = false
        classifierReady = false
        slimSamTerminal = false
        slimSamFailed = false
        maskTerminalState = RecognitionMaskTerminalState.PENDING
        maskTerminalSignature = null
        maskTrusted = false
        contourValid = false
        contourClosed = false
        orbAnchorReady = false
        releasePathReady = false
        perimeterArrivalPresented = false
        perimeterArrivalPathReady = false
        perimeterArrivalPathId = null
        perimeterArrivalPathGeometry = null
        perimeterArrivalGeometryVersion = null
        photoTransformReady = false
        activePhotoGeometryVersion = null
        activePhotoViewportIdentity = null
        cachedPhotoGeometry = null
        acceptedPhotoGeometryContentHash = null
        acceptedOrbAnchorContentHash = null
        cachedOrbAnchor = null
        activeMaskSha256 = null
        activeMaskVersion = null
        activeMaskGeometryVersion = null
        activeMaskContactPointNormalizedSource = null
        activeFishContactPathId = null
        fishContactPathId = null
        fishPathSnapshot = null
        orbOnlyReturnPathSnapshot = null
        revealDecisionState = RecognitionRevealDecisionState.WAITING_BOTH
        contourRenderReceipts.clear()
        lastContourDrawPassSequence = 0L
        revealDecisionReady = false
        lastRejectedEnergyEvent = null
        fishContactPathReady = false
        fishGoldComplete = false
        orbReturnComplete = false
        orbReturnRenderReceipt = null
        orbToGlyphComplete = false
        orbCoreDissolveReceipt = null
        glyphRevealComplete = false
        residueSettleComplete = false
        glyphAvailable = false
        revealDecisionReady = false
        resultGeometryState = SceneGeometryState.PENDING
        residueRenderReceipt = null
        failed = false
        lastNowMs = nowMs
    }

    private fun bumpEventSequence() {
        eventSequence += 1L
        resultTransactionRevision += 1L
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }

    private fun emitGateProducerReceipt(
        gateId: RecognitionGateId,
        sourceEvent: String,
        stage: RecognitionSceneStage,
        kfId: String? = null,
        geometryVersion: Long? = null,
        contentHash: String? = null,
        viewportIdentity: String? = null,
        measurementKind: RecognitionGateMeasurementKind = RecognitionGateMeasurementKind.GATE_OUTPUT,
        snapshotId: String? = null,
        snapshotContentHash: String? = null,
        nowMs: Long,
        measuredAtMs: Long = nowMs,
        resultStatus: String = "ACCEPTED",
    ): Boolean {
        if (nowMs < 0L || measuredAtMs < 0L || measuredAtMs > nowMs) return false
        val active = identity ?: return false
        val observer = gateProducerObserver ?: return false
        val spec = RecognitionGateDeadlinePolicyV1.spec(gateId)
        bumpEventSequence()
        return observer(
            RecognitionGateProducerEvent(
                gateId = gateId,
                measurementKind = measurementKind,
                producerId = spec.producerId,
                producerVersion = spec.producerVersion,
                recognitionSessionId = active.sessionId,
                attemptId = active.attemptId,
                photoId = active.imageId,
                photoIdentityHash = active.photoSha256.orEmpty(),
                snapshotId = snapshotId,
                snapshotContentHash = snapshotContentHash,
                sourceEventId = "${active.attemptId}:${gateId.name}:${eventSequence}:$sourceEvent",
                stageId = stage.name,
                kfId = kfId,
                geometryVersion = geometryVersion,
                contentHash = contentHash,
                viewportIdentity = viewportIdentity,
                monotonicTimestampMs = nowMs,
                resultStatus = resultStatus,
                measuredAtMonotonicMs = measuredAtMs,
            ),
        )
    }

    private fun closeCurrentStage(endedAtMs: Long, sequence: Long) {
        closeStage(currentStage, endedAtMs, sequence)
    }

    private fun closeStage(stage: RecognitionSceneStage, endedAtMs: Long, sequence: Long) {
        if (stageTimeline.lastOrNull()?.stage == stage) return
        val activeIdentity = identity ?: return
        val start = stageStartedAtMs.takeIf { it != UNSET } ?: endedAtMs
        val duration = (endedAtMs - start).coerceAtLeast(0L)
        val gateWait = stageGateWaitStartedAtMs?.let { (endedAtMs - it).coerceAtLeast(0L) }
            ?.coerceAtMost(duration) ?: 0L
        stageTimeline += RecognitionSceneStageTraceEntry(
            stage = stage,
            stageOrdinal = stage.ordinal,
            stageStartTimestampMs = start,
            stageEndTimestampMs = endedAtMs,
            stageDurationMs = duration,
            requiredDurationMs = minimum(stage),
            gateWaitDurationMs = gateWait,
            gateWaitReason = stageGateWaitReason,
            localProgress = 1f,
            sessionId = activeIdentity.sessionId,
            attemptId = activeIdentity.attemptId,
            eventSequence = sequence,
        )
        emitStageEvent(
            action = RecognitionSceneStageEventAction.EXITED,
            stage = stage,
            nowMs = endedAtMs,
            elapsedMs = duration,
            progress = 1f,
            waitingReason = null,
            sequence = sequence,
        )
    }

    private fun emitStageEvent(
        action: RecognitionSceneStageEventAction,
        stage: RecognitionSceneStage,
        nowMs: Long,
        progress: Float,
        waitingReason: String?,
        elapsedMs: Long = if (stage == currentStage) stageElapsedMs(nowMs) else 0L,
        sequence: Long = eventSequence,
    ) {
        val activeIdentity = identity ?: return
        stageEventObserver?.invoke(
            RecognitionSceneStageEvent(
                action = action,
                stage = stage,
                sceneElapsedMs = sceneElapsedMs(nowMs),
                stageElapsedMs = elapsedMs.coerceAtLeast(0L),
                stageProgress = progress.coerceIn(0f, 1f),
                geometryVersion = lastObservedGeometryVersion,
                playbackMode = mode,
                modelGates = modelGates,
                waitingReason = waitingReason,
                eventSequence = sequence,
                sessionId = activeIdentity.sessionId,
                attemptId = activeIdentity.attemptId,
            ),
        )
    }

    private fun stopSceneClock(nowMs: Long) {
        sceneElapsedBeforePauseMs = sceneElapsedMs(nowMs)
        sceneClockStartedAtMs = null
    }

    private fun startSceneClock(nowMs: Long) {
        if (photoFirstFrameCommitted && sceneClockStartedAtMs == null && !paused) {
            sceneClockStartedAtMs = nowMs
        }
    }

    private fun updatePreviewCompletion(nowMs: Long) {
        lastNowMs = nowMs
        if (mode != ScenePlaybackMode.MANUAL || paused || previewCompleted || previewStartedAtMs == null) return
        if (previewElapsedMsWithoutUpdate(nowMs) >= DIAGNOSTIC_STEP_DURATION_MS) {
            previewElapsedBeforePauseMs = DIAGNOSTIC_STEP_DURATION_MS
            previewStartedAtMs = null
            paused = true
            previewCompleted = true
            stopSceneClock(nowMs)
        }
    }

    private fun autoStageElapsedMs(nowMs: Long): Long {
        lastNowMs = nowMs
        if (paused) return autoElapsedBeforePauseMs
        val startedAt = autoStartedAtMs ?: return autoElapsedBeforePauseMs
        return (autoElapsedBeforePauseMs + (nowMs - startedAt).coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    private fun previewElapsedMsWithoutUpdate(nowMs: Long): Long {
        lastNowMs = nowMs
        if (mode != ScenePlaybackMode.MANUAL || paused || previewCompleted) {
            return previewElapsedBeforePauseMs.coerceIn(0L, DIAGNOSTIC_STEP_DURATION_MS)
        }
        val startedAt = previewStartedAtMs ?: return previewElapsedBeforePauseMs.coerceIn(0L, DIAGNOSTIC_STEP_DURATION_MS)
        return (previewElapsedBeforePauseMs + (nowMs - startedAt).coerceAtLeast(0L)).coerceIn(0L, DIAGNOSTIC_STEP_DURATION_MS)
    }

    private fun RecognitionSceneStage.toRecognitionPhase(): RecognitionPhase = when (this) {
        RecognitionSceneStage.PHOTO_STABLE -> RecognitionPhase.CAPTURED
        RecognitionSceneStage.ORB_WAKE,
        RecognitionSceneStage.ORB_RELEASE,
        RecognitionSceneStage.PERIMETER_ARRIVAL,
        RecognitionSceneStage.PATH_TO_FISH -> RecognitionPhase.DETECTING
        RecognitionSceneStage.CONTOUR_A,
        RecognitionSceneStage.CONTOUR_B,
        RecognitionSceneStage.CONTOUR_C -> RecognitionPhase.OUTLINE
        RecognitionSceneStage.FISH_GOLD_PEAK,
        RecognitionSceneStage.ORB_RETURN -> RecognitionPhase.CLASSIFYING
        RecognitionSceneStage.ORB_TO_NAME,
        RecognitionSceneStage.SPECIES_NAME_REVEAL,
        RecognitionSceneStage.RESIDUE_SETTLE -> RecognitionPhase.RESULT
    }

    companion object {
        const val PHOTO_STABLE_MIN_MS = 0L
        const val ORB_WAKE_MIN_MS = 350L
        const val ORB_RELEASE_MIN_MS = 600L
        const val PERIMETER_ARRIVAL_MIN_MS = 125L
        const val PATH_TO_FISH_MIN_MS = 125L
        const val CONTOUR_STAGE_MIN_MS = 450L
        const val GOLD_PEAK_HOLD_MS = 1_000L
        const val ORB_RETURN_MIN_MS = 350L
        const val ORB_TO_NAME_MIN_MS = 850L
        const val NAME_REVEAL_MIN_MS = 800L
        const val RESIDUE_SETTLE_MIN_MS = 450L
        private const val UNSET = Long.MIN_VALUE

        val DEFAULT_MIN_VISIBLE_MS = mapOf(
            RecognitionSceneStage.PHOTO_STABLE to PHOTO_STABLE_MIN_MS,
            RecognitionSceneStage.ORB_WAKE to ORB_WAKE_MIN_MS,
            RecognitionSceneStage.ORB_RELEASE to ORB_RELEASE_MIN_MS,
            RecognitionSceneStage.PERIMETER_ARRIVAL to PERIMETER_ARRIVAL_MIN_MS,
            RecognitionSceneStage.PATH_TO_FISH to PATH_TO_FISH_MIN_MS,
            RecognitionSceneStage.CONTOUR_A to CONTOUR_STAGE_MIN_MS,
            RecognitionSceneStage.CONTOUR_B to CONTOUR_STAGE_MIN_MS,
            RecognitionSceneStage.CONTOUR_C to CONTOUR_STAGE_MIN_MS,
            RecognitionSceneStage.FISH_GOLD_PEAK to GOLD_PEAK_HOLD_MS,
            RecognitionSceneStage.ORB_RETURN to ORB_RETURN_MIN_MS,
            RecognitionSceneStage.ORB_TO_NAME to ORB_TO_NAME_MIN_MS,
            RecognitionSceneStage.SPECIES_NAME_REVEAL to NAME_REVEAL_MIN_MS,
            RecognitionSceneStage.RESIDUE_SETTLE to RESIDUE_SETTLE_MIN_MS,
        )
    }
}

private fun EnergyEvent.hasRenderablePath(): Boolean =
    (pathGeometry?.isValid() == true || pathSegments.any(WaterLightPathGeometry::isValid)) && level.isFinite() && level >= 0f
