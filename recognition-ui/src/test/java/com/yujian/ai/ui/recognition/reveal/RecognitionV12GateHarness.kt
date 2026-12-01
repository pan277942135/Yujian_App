package com.yujian.ai.ui.recognition.reveal

import com.yujian.ai.ui.waterlight.core.RecognitionGateDeadlineTracker
import com.yujian.ai.ui.waterlight.core.RecognitionGateEvent
import com.yujian.ai.ui.waterlight.core.RecognitionGateId
import com.yujian.ai.ui.waterlight.core.RecognitionGateIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionGateProducerEvent
import com.yujian.ai.ui.waterlight.core.RecognitionGateReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionGateRunStatus
import com.yujian.ai.ui.waterlight.core.RecognitionSceneGateRequirements
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import java.util.concurrent.atomic.AtomicLong

/** Uses the real Gate tracker and production producer receipts with a deterministic JVM clock. */
internal class RecognitionV12GateHarness(
    private val fixture: RecognitionV12TestFixture,
    private val orchestrator: RecognitionFullFlowOrchestrator = fixture.orchestrator,
) {
    val tracker = RecognitionGateDeadlineTracker(fixture.identity.attemptId)
    private val sequence = AtomicLong(0L)

    init {
        orchestrator.setGatePort(
            RecognitionOrchestratorGatePort(
                arm = { id, blocks -> arm(id, blocks) },
                acceptProducerReceipt = ::acceptProducerReceipt,
                satisfy = ::satisfy,
                fail = { id, code ->
                    val now = fixture.clock.get()
                    tracker.markFailed(id, code, RecognitionGateEvent(code, sequence.incrementAndGet(), gateIdentity()), now)
                },
                snapshot = { id -> tracker.snapshot(fixture.clock.get()).gates[id] },
            ),
        )
        fixture.controller.setGateProducerObserver(orchestrator::publishGateProducerEvent)
        fixture.controller.setStageEventObserver { event ->
            if (event.action == com.yujian.ai.ui.waterlight.core.RecognitionSceneStageEventAction.ENTERED) {
                stageGate(event.stage)?.let { orchestrator.armGate(it) }
            }
        }
        fixture.controller.setStageAdvanceAuthorizer { stage, _ ->
            val required = RecognitionSceneGateRequirements.forStage(stage, fixture.controller.currentRevealDecision())
                ?: return@setStageAdvanceAuthorizer false
            tracker.authorizeAdvance(required)
        }
        tracker.setRuntimeContext(fixture.clock.get(), autoPlayback = false, modelRunning = false)
    }

    fun arm(id: RecognitionGateId, blocksAutoPlayback: Boolean = true): Boolean {
        val now = fixture.clock.get()
        val existing = tracker.snapshot(now).gates[id]
        if (existing != null) return existing.status in setOf(
            RecognitionGateRunStatus.WAITING,
            RecognitionGateRunStatus.RETRYING,
        )
        val identity = gateIdentity()
        if (tracker.armDisposition(id) != com.yujian.ai.ui.waterlight.core.RecognitionGateArmDisposition.READY) return false
        val spec = com.yujian.ai.ui.waterlight.core.RecognitionGateDeadlinePolicyV1.spec(id)
        val eventSequence = sequence.incrementAndGet()
        return tracker.armOnce(
            gateId = id,
            nowUptimeMs = now,
            identity = identity,
            startEvent = RecognitionGateEvent(spec.startEvent, eventSequence, identity),
            blocksAutoPlayback = blocksAutoPlayback,
        )?.status in setOf(RecognitionGateRunStatus.WAITING, RecognitionGateRunStatus.RETRYING)
    }

    fun satisfy(satisfaction: RecognitionGateSatisfaction): Boolean {
        val now = fixture.clock.get().coerceAtLeast(satisfaction.eventTimestampUptimeMs)
        val run = tracker.snapshot(now).gates[satisfaction.gateId] ?: return false
        val spec = com.yujian.ai.ui.waterlight.core.RecognitionGateDeadlinePolicyV1.spec(satisfaction.gateId)
        val seq = sequence.incrementAndGet()
        return tracker.acceptReceipt(
            RecognitionGateReceipt(
                receiptId = "TEST_FIXTURE:${fixture.identity.attemptId}:${satisfaction.gateId.name}:$seq",
                receiptType = "PRODUCTION_SUCCESS",
                gateId = satisfaction.gateId,
                producerId = spec.producerId,
                producerVersion = spec.producerVersion,
                recognitionSessionId = fixture.identity.sessionId,
                attemptId = fixture.identity.attemptId,
                photoId = fixture.identity.imageId,
                photoIdentityHash = fixture.identity.photoSha256.orEmpty(),
                snapshotId = satisfaction.snapshotId,
                snapshotContentHash = satisfaction.snapshotContentHash,
                sourceEventId = satisfaction.sourceEventId,
                eventSequence = seq,
                stageId = satisfaction.stageId,
                kfId = satisfaction.keyframeId,
                geometryVersion = satisfaction.geometryVersion,
                contentHash = satisfaction.contentHash,
                monotonicTimestampMs = now,
                resultStatus = satisfaction.resultStatus,
                measuredAtMonotonicMs = satisfaction.eventTimestampUptimeMs,
                acceptedAtMonotonicMs = now,
                gateStartedAtMonotonicMs = run.startedAtUptimeMs,
            ),
            now,
        )
    }

    fun isSatisfied(id: RecognitionGateId): Boolean = tracker.isSatisfied(id)

    private fun acceptProducerReceipt(event: RecognitionGateProducerEvent): Boolean {
        if (event.attemptId != fixture.identity.attemptId || event.recognitionSessionId != fixture.identity.sessionId ||
            event.photoId != fixture.identity.imageId || event.photoIdentityHash != fixture.identity.photoSha256
        ) return false
        val now = fixture.clock.get().coerceAtLeast(event.monotonicTimestampMs)
        val run = tracker.snapshot(now).gates[event.gateId] ?: return false
        if (run.status !in setOf(RecognitionGateRunStatus.WAITING, RecognitionGateRunStatus.RETRYING)) return false
        val seq = sequence.incrementAndGet()
        return tracker.acceptReceipt(
            RecognitionGateReceipt(
                receiptId = "TEST_FIXTURE:${fixture.identity.attemptId}:${event.gateId.name}:$seq",
                receiptType = "PRODUCTION_SUCCESS",
                gateId = event.gateId,
                measurementKind = event.measurementKind,
                producerId = event.producerId,
                producerVersion = event.producerVersion,
                recognitionSessionId = event.recognitionSessionId,
                attemptId = event.attemptId,
                photoId = event.photoId,
                photoIdentityHash = event.photoIdentityHash,
                snapshotId = event.snapshotId,
                snapshotContentHash = event.snapshotContentHash,
                sourceEventId = event.sourceEventId,
                eventSequence = seq,
                stageId = event.stageId,
                kfId = event.kfId,
                geometryVersion = event.geometryVersion,
                contentHash = event.contentHash,
                monotonicTimestampMs = now,
                resultStatus = event.resultStatus,
                viewportIdentity = event.viewportIdentity,
                measuredAtMonotonicMs = event.measuredAtMonotonicMs,
                acceptedAtMonotonicMs = now,
                gateStartedAtMonotonicMs = run.startedAtUptimeMs,
            ),
            now,
        )
    }

    private fun gateIdentity() = RecognitionGateIdentity(
        attemptId = fixture.identity.attemptId,
        photoIdentityHash = fixture.identity.photoSha256,
        recognitionSessionId = fixture.identity.sessionId,
        photoId = fixture.identity.imageId,
    )

    private fun stageGate(stage: RecognitionSceneStage): RecognitionGateId? = when (stage) {
        RecognitionSceneStage.ORB_WAKE -> RecognitionGateId.ORB_ANCHOR
        RecognitionSceneStage.ORB_RELEASE -> RecognitionGateId.RELEASE_RENDER
        RecognitionSceneStage.PERIMETER_ARRIVAL -> RecognitionGateId.PERIMETER_ARRIVAL_RENDER
        RecognitionSceneStage.CONTOUR_A -> RecognitionGateId.CONTOUR_RENDER
        RecognitionSceneStage.FISH_GOLD_PEAK -> RecognitionGateId.FISH_GOLD_RENDER
        RecognitionSceneStage.ORB_RETURN -> RecognitionGateId.RETURN_RENDER
        RecognitionSceneStage.ORB_TO_NAME -> RecognitionGateId.ORB_TO_GLYPH_RENDER
        RecognitionSceneStage.SPECIES_NAME_REVEAL -> RecognitionGateId.GLYPH_REVEAL_NAME_STABLE
        RecognitionSceneStage.RESIDUE_SETTLE -> RecognitionGateId.RESIDUE_SETTLE_RENDER
        else -> null
    }
}
