package com.yujian.ai.ui.recognition.reveal

import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.recognition.domain.RecognitionDeliveryMode
import com.yujian.ai.recognition.domain.RecognitionOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecognitionDeliveryModeIntegrationTest {
    @Test
    fun d01_lowConfidenceWithRealTrustedClosedMaskAndNoPathCommitsStaticSnapshot() {
        val fixture = RecognitionV12TestFixture.create(
            trustedMask = true,
            topConfidenceOverride = 0.31f,
            commitResultAtCreate = false,
        )
        assertEquals(RecognitionRevealDecisionState.STATIC_RESULT, fixture.store.snapshot?.revealDecision)
        assertEquals(null, fixture.store.snapshot?.fishPathSnapshot)

        val handoff = fixture.store.completeAttempt(
            fixture.key,
            fixture.recognitionResult,
            highConfidenceResult = false,
            inferenceAsset = null,
            handoffTimestampUptimeMs = fixture.clock.get(),
        )
        val snapshot = fixture.store.snapshot?.committedResultSnapshot

        assertNotNull(handoff)
        assertEquals(RecognitionDeliveryMode.STATIC_RESULT, handoff?.deliveryMode)
        assertNotNull(snapshot)
        assertTrue(requireNotNull(snapshot).isValid())
        assertEquals(RecognitionOutcome.STATIC_RESULT, snapshot?.recognitionOutcome)
        assertTrue(snapshot?.maskOutcome?.trusted == true)
        assertEquals(fixture.trustedMaskFixture?.maskSha256, snapshot?.maskOutcome?.maskSha256)
        assertTrue(snapshot?.contourOutcome?.closed == true)
        assertEquals(null, snapshot?.fishPathSnapshotRef)
        val resultRoute = requireNotNull(fixture.store.resultSnapshot(fixture.key))
        assertEquals(resultRoute.prediction.top1.speciesKey, resultRoute.glyphSpeciesKey)
        assertEquals(resultRoute.prediction.top1.speciesName, resultRoute.glyphSpeciesName)
        assertEquals("测试鱼", resultRoute.glyphSpeciesName)
        assertTrue(fixture.controller.acceptedResultHandoffEventsSnapshot().isEmpty())
        assertTrue(fixture.store.snapshot?.resultHandoffState?.acceptedEvents.orEmpty().isEmpty())
        assertTrue("STATIC_RESULT should attach to the Result route", fixture.attachCommittedResult())
        assertTrue(fixture.store.navigationAccepted(fixture.key))
    }

    @Test
    fun d02_lowConfidenceWithPendingMaskCommitsWithoutWaitingForVisualPath() {
        val fixture = RecognitionV12TestFixture.create(
            topConfidenceOverride = 0.30f,
            installOrbOnlyPathAtCreate = false,
            commitResultAtCreate = false,
        )
        fixture.store.updateSubject(fixture.key, FishSubjectResult(SubjectStatus.PROCESSING), null)
        assertEquals(RecognitionRevealDecisionState.STATIC_RESULT, fixture.store.snapshot?.revealDecision)

        val handoff = fixture.store.completeAttempt(
            fixture.key,
            fixture.recognitionResult,
            highConfidenceResult = false,
            inferenceAsset = null,
            handoffTimestampUptimeMs = fixture.clock.get(),
        )
        val snapshot = fixture.store.snapshot?.committedResultSnapshot

        assertNotNull(handoff)
        assertEquals(RecognitionDeliveryMode.STATIC_RESULT, handoff?.deliveryMode)
        assertTrue(requireNotNull(snapshot).isValid())
        assertEquals(RecognitionOutcome.STATIC_RESULT, snapshot?.recognitionOutcome)
        assertEquals("PROCESSING", snapshot?.maskOutcome?.terminalStatus)
        assertEquals("PENDING", snapshot?.contourOutcome?.terminalStatus)
        assertTrue(fixture.controller.acceptedResultHandoffEventsSnapshot().isEmpty())
        assertTrue("pending-mask STATIC_RESULT should attach without visual receipts", fixture.attachCommittedResult())
        assertTrue(fixture.store.navigationAccepted(fixture.key))
    }

    @Test
    fun mediumConfidenceWithTrustedMaskUsesTheSameStaticResultContract() {
        val fixture = RecognitionV12TestFixture.create(
            trustedMask = true,
            topConfidenceOverride = 0.55f,
            secondConfidenceOverride = 0.48f,
            commitResultAtCreate = false,
        )
        assertFalse(fixture.highConfidenceResult)
        assertEquals(RecognitionRevealDecisionState.STATIC_RESULT, fixture.store.snapshot?.revealDecision)

        val handoff = fixture.store.completeAttempt(
            fixture.key,
            fixture.recognitionResult,
            highConfidenceResult = fixture.highConfidenceResult,
            inferenceAsset = null,
            handoffTimestampUptimeMs = fixture.clock.get(),
        )
        val snapshot = requireNotNull(fixture.store.snapshot?.committedResultSnapshot)

        assertNotNull(handoff)
        assertEquals(RecognitionDeliveryMode.STATIC_RESULT, handoff?.deliveryMode)
        assertEquals(RecognitionOutcome.STATIC_RESULT, snapshot.recognitionOutcome)
        assertTrue(snapshot.isValid())
        assertTrue(snapshot.maskOutcome.trusted)
        assertTrue(fixture.attachCommittedResult())
        assertTrue(fixture.store.navigationAccepted(fixture.key))
    }

    @Test
    fun d05_highConfidenceWithUntrustedMaskAndRealOrbPathCommitsOrbOnlySnapshot() {
        val fixture = RecognitionV12TestFixture.create(
            trustedMask = false,
            topConfidenceOverride = 0.91f,
            commitResultAtCreate = false,
        )
        assertEquals(RecognitionRevealDecisionState.ORB_ONLY_READY, fixture.store.snapshot?.revealDecision)
        assertNotNull(fixture.store.snapshot?.orbOnlyReturnPathSnapshot)

        val handoff = fixture.store.completeAttempt(
            fixture.key,
            fixture.recognitionResult,
            highConfidenceResult = true,
            inferenceAsset = null,
            handoffTimestampUptimeMs = fixture.clock.get(),
        )
        val snapshot = fixture.store.snapshot?.committedResultSnapshot

        assertNotNull(handoff)
        assertEquals(RecognitionDeliveryMode.ORB_ONLY, handoff?.deliveryMode)
        assertTrue(requireNotNull(snapshot).isValid())
        assertEquals(RecognitionOutcome.ORB_ONLY, snapshot?.recognitionOutcome)
        assertFalse(snapshot?.maskOutcome?.trusted == true)
        assertEquals("FAILED", snapshot?.maskOutcome?.terminalStatus)
        assertNull(snapshot?.fishPathSnapshotRef)
        assertTrue("ORB_ONLY should attach to the shared Result route", fixture.attachCommittedResult())
        assertTrue(fixture.store.navigationAccepted(fixture.key))
    }

    @Test
    fun classifierFailureCannotBeConvertedIntoStaticDelivery() {
        val decision = RecognitionRevealDecisionGate.decide(
            classifier = RecognitionClassifierTaskState.FAILED,
            subject = SubjectStatus.FAILED,
            maskTrusted = false,
            contourValid = false,
            orbOnlyReturnPathReady = true,
        )
        assertEquals(RecognitionRevealDecisionState.RECOGNITION_FAILED, decision)
        assertFalse(RecognitionRevealDecisionGate.isNavigable(decision))
    }
}
