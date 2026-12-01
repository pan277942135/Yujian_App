package com.yujian.ai.ui.recognition.reveal

import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.recognition.domain.RecognitionDeliveryMode
import com.yujian.ai.recognition.domain.RecognitionOutcome
import com.yujian.ai.ui.waterlight.core.RecognitionGateId
import com.yujian.ai.ui.waterlight.core.RecognitionGateRunSnapshot
import com.yujian.ai.ui.waterlight.core.RecognitionGateRunStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecognitionDeadlineRecoveryIntegrationTest {
    @Test
    fun d03_trustedMaskPStarTimeoutAutomaticallyCommitsStaticResult() {
        val fixture = RecognitionV12TestFixture.create(
            trustedMask = true,
            topConfidenceOverride = 0.91f,
            commitResultAtCreate = false,
        )
        val gates = RecognitionV12GateHarness(fixture)
        assertEquals(RecognitionRevealDecisionState.WAITING_PSTAR_PATH, fixture.store.snapshot?.revealDecision)
        val terminal = expireGate(fixture, gates, RecognitionGateId.MASK_CONTOUR_PSTAR)

        assertEquals(RecognitionGateRunStatus.EXPIRED, terminal.status)
        assertTrue(fixture.orchestrator.onGateTerminal(terminal, fixture.clock.get()))
        assertEquals(RecognitionRevealDecisionState.STATIC_RESULT, fixture.store.snapshot?.revealDecision)
        assertEquals(RecognitionDeliveryMode.STATIC_RESULT, fixture.store.snapshot?.deliveryMode)
        val handoff = fixture.store.completeAttempt(
            fixture.key,
            fixture.recognitionResult,
            highConfidenceResult = true,
            inferenceAsset = null,
            handoffTimestampUptimeMs = fixture.clock.get(),
        )
        val snapshot = fixture.store.snapshot?.committedResultSnapshot

        assertNotNull(handoff)
        assertEquals(RecognitionOutcome.STATIC_RESULT, snapshot?.recognitionOutcome)
        assertTrue(requireNotNull(snapshot).isValid())
        assertTrue(snapshot?.maskOutcome?.trusted == true)
        assertTrue(snapshot?.contourOutcome?.closed == true)
        assertTrue(fixture.attachCommittedResult())
        assertTrue(fixture.store.navigationAccepted(fixture.key))
    }

    @Test
    fun d04_orbOnlyReturnPathTimeoutFallsBackToStaticResult() {
        val fixture = RecognitionV12TestFixture.create(
            topConfidenceOverride = 0.92f,
            installOrbOnlyPathAtCreate = false,
            commitResultAtCreate = false,
        )
        val gates = RecognitionV12GateHarness(fixture)
        assertEquals(RecognitionRevealDecisionState.WAITING_ORB_ONLY_RETURN_PATH, fixture.store.snapshot?.revealDecision)
        val terminal = expireGate(fixture, gates, RecognitionGateId.ORB_ONLY_RETURN_PATH)

        assertEquals(RecognitionGateRunStatus.EXPIRED, terminal.status)
        assertTrue(fixture.orchestrator.onGateTerminal(terminal, fixture.clock.get()))
        assertEquals(RecognitionRevealDecisionState.STATIC_RESULT, fixture.store.snapshot?.revealDecision)
        val handoff = fixture.store.completeAttempt(
            fixture.key,
            fixture.recognitionResult,
            highConfidenceResult = true,
            inferenceAsset = null,
            handoffTimestampUptimeMs = fixture.clock.get(),
        )

        assertNotNull(handoff)
        assertEquals(RecognitionDeliveryMode.STATIC_RESULT, handoff?.deliveryMode)
        assertEquals(RecognitionOutcome.STATIC_RESULT, fixture.store.snapshot?.committedResultSnapshot?.recognitionOutcome)
        assertTrue(requireNotNull(fixture.store.snapshot?.committedResultSnapshot).isValid())
        assertTrue(fixture.attachCommittedResult())
        assertTrue(fixture.store.navigationAccepted(fixture.key))
    }

    @Test
    fun d06_orbOnlyRouteArrivingBeforeItsDeadlineSatisfiesTheGateAndCommits() {
        val fixture = RecognitionV12TestFixture.create(
            topConfidenceOverride = 0.93f,
            installOrbOnlyPathAtCreate = false,
            commitResultAtCreate = false,
        )
        val gates = RecognitionV12GateHarness(fixture)
        val originalGate = requireNotNull(gates.tracker.snapshot(fixture.clock.get()).gates[RecognitionGateId.ORB_ONLY_RETURN_PATH])
        val route = fixture.orbOnlyReturnPathSnapshot()

        assertTrue(fixture.orchestrator.dispatchSessionStoreEvent("TEST_FIXTURE_ORB_ONLY_ROUTE_READY") {
            fixture.store.updateOrbOnlyReturnPathSnapshot(fixture.key, route)
        } == true)
        assertTrue(gates.isSatisfied(RecognitionGateId.ORB_ONLY_RETURN_PATH))
        assertEquals(originalGate.startedAtUptimeMs, gates.tracker.snapshot(fixture.clock.get())
            .gates[RecognitionGateId.ORB_ONLY_RETURN_PATH]?.startedAtUptimeMs)
        assertEquals(originalGate.deadlineUptimeMs, gates.tracker.snapshot(fixture.clock.get())
            .gates[RecognitionGateId.ORB_ONLY_RETURN_PATH]?.deadlineUptimeMs)

        val handoff = fixture.store.completeAttempt(
            fixture.key,
            fixture.recognitionResult,
            highConfidenceResult = true,
            inferenceAsset = null,
            handoffTimestampUptimeMs = fixture.clock.get(),
        )
        assertNotNull(handoff)
        assertEquals(RecognitionDeliveryMode.ORB_ONLY, handoff?.deliveryMode)
        assertEquals(RecognitionOutcome.ORB_ONLY, fixture.store.snapshot?.committedResultSnapshot?.recognitionOutcome)
        assertTrue(requireNotNull(fixture.store.snapshot?.committedResultSnapshot).isValid())
        assertTrue(fixture.attachCommittedResult())
        assertTrue(fixture.store.navigationAccepted(fixture.key))
    }

    @Test
    fun d07_classifierFirstArmsPStarOnlyAfterSlimSamTerminalAndPhotoGeometry() {
        val fixture = pendingTrustedMaskFixture("classifier-first")
        val gates = RecognitionV12GateHarness(fixture)

        assertTrue(fixture.orchestrator.dispatchSessionStoreEvent("TEST_FIXTURE_CLASSIFIER_READY") {
            fixture.recordClassifierResult()
        } == true)
        assertEquals(RecognitionRevealDecisionState.WAITING_SLIMSAM, fixture.store.snapshot?.revealDecision)
        assertNull(gates.tracker.snapshot(fixture.clock.get()).gates[RecognitionGateId.MASK_CONTOUR_PSTAR])

        completeTrustedMask(fixture)

        assertEquals(RecognitionRevealDecisionState.WAITING_PSTAR_PATH, fixture.store.snapshot?.revealDecision)
        assertNotNull(gates.tracker.snapshot(fixture.clock.get()).gates[RecognitionGateId.MASK_CONTOUR_PSTAR])
    }

    @Test
    fun d08_slimSamFirstArmsTheSamePStarDeadlineAfterClassifierCompletion() {
        val fixture = pendingTrustedMaskFixture("slimsam-first")
        val gates = RecognitionV12GateHarness(fixture)

        completeTrustedMask(fixture)

        assertEquals(RecognitionRevealDecisionState.WAITING_CLASSIFIER, fixture.store.snapshot?.revealDecision)
        assertNull(gates.tracker.snapshot(fixture.clock.get()).gates[RecognitionGateId.MASK_CONTOUR_PSTAR])
        fixture.clock.addAndGet(425L)
        assertTrue(fixture.orchestrator.dispatchSessionStoreEvent("TEST_FIXTURE_CLASSIFIER_READY") {
            fixture.recordClassifierResult()
        } == true)

        val pStarRun = gates.tracker.snapshot(fixture.clock.get()).gates[RecognitionGateId.MASK_CONTOUR_PSTAR]
        assertEquals(RecognitionRevealDecisionState.WAITING_PSTAR_PATH, fixture.store.snapshot?.revealDecision)
        assertNotNull(pStarRun)
        assertEquals(fixture.clock.get(), pStarRun?.startedAtUptimeMs)
        assertEquals(fixture.clock.get() + 2_000L, pStarRun?.deadlineUptimeMs)
    }

    @Test
    fun d09_reconcileAndDuplicateCallbacksDoNotResetTheOriginalPStarDeadline() {
        val fixture = RecognitionV12TestFixture.create(trustedMask = true, commitResultAtCreate = false)
        val gates = RecognitionV12GateHarness(fixture)
        val original = requireNotNull(gates.tracker.snapshot(fixture.clock.get()).gates[RecognitionGateId.MASK_CONTOUR_PSTAR])

        repeat(5) { index ->
            fixture.orchestrator.reconcileBusinessState("TEST_FIXTURE_RECOMPOSE_$index")
            fixture.orchestrator.dispatchSessionStoreEvent("TEST_FIXTURE_DUPLICATE_CALLBACK_$index") { true }
        }
        val restored = gates.tracker.snapshot(fixture.clock.get()).gates[RecognitionGateId.MASK_CONTOUR_PSTAR]

        assertEquals(1, gates.tracker.snapshot(fixture.clock.get()).gates.keys.count {
            it == RecognitionGateId.MASK_CONTOUR_PSTAR
        })
        assertEquals(original.startedAtUptimeMs, restored?.startedAtUptimeMs)
        assertEquals(original.deadlineUptimeMs, restored?.deadlineUptimeMs)
    }

    @Test
    fun d10_pStarTimeoutTerminalSubmitsExactlyOnce() {
        val fixture = RecognitionV12TestFixture.create(trustedMask = true, commitResultAtCreate = false)
        val gates = RecognitionV12GateHarness(fixture)
        val terminal = expireGate(fixture, gates, RecognitionGateId.MASK_CONTOUR_PSTAR)

        assertTrue(fixture.orchestrator.onGateTerminal(terminal, fixture.clock.get()))
        assertFalse(fixture.orchestrator.onGateTerminal(terminal, fixture.clock.get()))
        assertEquals(RecognitionRevealDecisionState.STATIC_RESULT, fixture.store.snapshot?.revealDecision)
        assertEquals(RecognitionGateRunStatus.EXPIRED, gates.tracker.snapshot(fixture.clock.get())
            .gates[RecognitionGateId.MASK_CONTOUR_PSTAR]?.status)
    }

    @Test
    fun d11_lateOrbOnlyPathAfterStaticCommitIsRejectedWithoutChangingSnapshot() {
        val fixture = RecognitionV12TestFixture.create(
            topConfidenceOverride = 0.94f,
            installOrbOnlyPathAtCreate = false,
            commitResultAtCreate = false,
        )
        val gates = RecognitionV12GateHarness(fixture)
        val terminal = expireGate(fixture, gates, RecognitionGateId.ORB_ONLY_RETURN_PATH)
        assertTrue(fixture.orchestrator.onGateTerminal(terminal, fixture.clock.get()))
        assertNotNull(fixture.store.completeAttempt(
            fixture.key,
            fixture.recognitionResult,
            highConfidenceResult = true,
            inferenceAsset = null,
            handoffTimestampUptimeMs = fixture.clock.get(),
        ))
        val frozenSnapshot = requireNotNull(fixture.store.snapshot?.committedResultSnapshot)
        val frozenDecision = fixture.store.snapshot?.revealDecision

        assertFalse(fixture.store.updateOrbOnlyReturnPathSnapshot(fixture.key, fixture.orbOnlyReturnPathSnapshot()))
        assertNull(fixture.store.snapshot?.orbOnlyReturnPathSnapshot)
        assertSame(frozenSnapshot, fixture.store.snapshot?.committedResultSnapshot)
        assertEquals(frozenDecision, fixture.store.snapshot?.revealDecision)
    }

    @Test
    fun d12_sixtySecondAttemptDeadlineIsStableAndNewAttemptGetsAnIndependentClock() {
        val first = RecognitionV12TestFixture.create(now = 10_000L, commitResultAtCreate = false)
        val viewModel = RecognitionAttemptRuntimeViewModel()
        val firstRuntime = viewModel.runtimeFor(first.key, first.store)
        val firstDeadline = firstRuntime.attemptDeadline.deadlineUptimeMs
        val firstStart = firstRuntime.attemptDeadline.startedAtUptimeMs

        first.clock.set(firstStart + RecognitionAttemptDeadline.DEFAULT_TIMEOUT_MS - 1L)
        val restored = viewModel.runtimeFor(first.key, first.store)
        assertSame(firstRuntime, restored)
        assertEquals(firstStart, restored.attemptDeadline.startedAtUptimeMs)
        assertEquals(firstDeadline, restored.attemptDeadline.deadlineUptimeMs)
        assertFalse(restored.attemptDeadline.isExpired(first.clock.get()))
        first.clock.incrementAndGet()
        assertTrue(restored.attemptDeadline.isExpired(first.clock.get()))

        val nextNow = first.clock.get() + 101L
        val next = RecognitionV12TestFixture.create(
            now = nextNow,
            sessionId = first.key.recognitionSessionId,
            attemptId = "TEST_FIXTURE:next-attempt",
            sessionStore = first.store,
            commitResultAtCreate = false,
        )
        val nextRuntime = viewModel.runtimeFor(next.key, next.store)
        assertNotSame(firstRuntime, nextRuntime)
        assertEquals(next.store.snapshot?.attemptStartedUptimeMs, nextRuntime.attemptDeadline.startedAtUptimeMs)
        assertFalse(nextRuntime.attemptDeadline.isExpired(next.clock.get()))
    }

    private fun pendingTrustedMaskFixture(attemptSuffix: String): RecognitionV12TestFixture {
        val fixture = RecognitionV12TestFixture.create(
            now = 2_000L,
            attemptId = "TEST_FIXTURE:$attemptSuffix",
            trustedMask = true,
            recordClassifierAtCreate = false,
            installTrustedMaskAtCreate = false,
            commitResultAtCreate = false,
        )
        fixture.store.updateSubject(fixture.key, FishSubjectResult(SubjectStatus.PROCESSING), null)
        return fixture
    }

    private fun completeTrustedMask(fixture: RecognitionV12TestFixture) {
        val mask = requireNotNull(fixture.trustedMaskFixture)
        assertTrue(fixture.orchestrator.dispatchSessionStoreEvent("TEST_FIXTURE_SLIMSAM_TERMINAL") {
            fixture.store.updateSubject(fixture.key, mask.subject, mask.subjectGeometry)
            fixture.store.updateProcessingPhoto(fixture.key, mask.processingPhoto)
            true
        } == true)
    }

    private fun expireGate(
        fixture: RecognitionV12TestFixture,
        gates: RecognitionV12GateHarness,
        gateId: RecognitionGateId,
    ): RecognitionGateRunSnapshot {
        val current = requireNotNull(gates.tracker.snapshot(fixture.clock.get()).gates[gateId]) {
            "TEST_FIXTURE_EXPECTED_ARMED_GATE:$gateId"
        }
        fixture.clock.set(current.deadlineUptimeMs)
        gates.tracker.evaluateTimeouts(fixture.clock.get())
        return requireNotNull(gates.tracker.snapshot(fixture.clock.get()).gates[gateId])
    }
}
