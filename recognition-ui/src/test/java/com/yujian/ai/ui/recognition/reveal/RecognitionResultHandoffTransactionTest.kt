package com.yujian.ai.ui.recognition.reveal

import com.yujian.ai.ui.waterlight.core.RecognitionSceneOwnerTransferReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.SceneGeometryState
import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecognitionResultHandoffTransactionTest {
    @Test
    fun transactionIdAndPayloadHashAreStableForAnExactRetry() {
        val fixture = RecognitionV12TestFixture.create()
        val event = fixture.resultEvent()
        val snapshot = requireNotNull(fixture.store.snapshot?.committedResultSnapshot)
        val first = RecognitionResultHandoffTransaction.create(event, snapshot.snapshotId, snapshot.contentHash)
        val retry = RecognitionResultHandoffTransaction.create(event.copy(), snapshot.snapshotId, snapshot.contentHash)
        assertTrue(first.isValid())
        assertEquals(first.transactionId, retry.transactionId)
        assertEquals(first.payloadHash, retry.payloadHash)
    }

    @Test
    fun sameSequenceWithDifferentPayloadHasDifferentTransactionIdentity() {
        val fixture = RecognitionV12TestFixture.create()
        val event = fixture.resultEvent()
        val snapshot = requireNotNull(fixture.store.snapshot?.committedResultSnapshot)
        val first = RecognitionResultHandoffTransaction.create(event, snapshot.snapshotId, snapshot.contentHash)
        val changed = RecognitionResultHandoffTransaction.create(
            event.copy(feedback = "TEST_FIXTURE_DIFFERENT_PAYLOAD"),
            snapshot.snapshotId,
            snapshot.contentHash,
        )
        assertEquals(first.eventSequence, changed.eventSequence)
        assertFalse(first.payloadHash == changed.payloadHash)
        assertFalse(first.transactionId == changed.transactionId)
    }

    @Test
    fun realConsumerAndCoordinatorRejectPrepareWithoutMutatingAcceptedEndpointState() {
        val fixture = RecognitionV12TestFixture.create()
        val receipt = fixture.orchestrator.consumeResultHandoff(fixture.identity, fixture.resultEvent())
        assertFalse(receipt.accepted)
        assertNotNull(receipt.rejectionReason)
        val entry = fixture.orchestrator.resultHandoffConsumer.commitCoordinator.ledgerSnapshot().last()
        assertEquals("REJECTED", entry.resultStatus)
        assertNotNull(entry.rejectionReason)
        assertTrue(fixture.controller.resultHandoffEndpointStateSnapshot().acceptedEvents.isEmpty())
        assertTrue(fixture.store.resultHandoffEndpointStateSnapshot(fixture.key).acceptedEvents.isEmpty())
    }

    @Test
    fun repeatedConsumerAttemptKeepsTheSameTransactionIdAndNeverReportsPartialSuccess() {
        val fixture = RecognitionV12TestFixture.create()
        val event = fixture.resultEvent()
        val first = fixture.orchestrator.consumeResultHandoff(fixture.identity, event)
        val firstEntry = fixture.orchestrator.resultHandoffConsumer.commitCoordinator.ledgerSnapshot().last()
        val second = fixture.orchestrator.consumeResultHandoff(fixture.identity, event.copy())
        val secondEntry = fixture.orchestrator.resultHandoffConsumer.commitCoordinator.ledgerSnapshot().last()
        assertFalse(first.accepted)
        assertFalse(second.accepted)
        assertEquals(firstEntry.transactionId, secondEntry.transactionId)
        assertTrue(fixture.controller.resultHandoffEndpointStateSnapshot().acceptedEvents.isEmpty())
        assertTrue(fixture.store.resultHandoffEndpointStateSnapshot(fixture.key).acceptedEvents.isEmpty())
    }

    @Test
    fun sceneOwnerTransferWithoutACommittedHandoffAckIsRejected() {
        val fixture = RecognitionV12TestFixture.create()
        val receipt = RecognitionSceneOwnerTransferReceipt(
            receiptId = "TEST_FIXTURE:owner-transfer-without-ack",
            recognitionSessionId = fixture.key.recognitionSessionId,
            attemptId = fixture.key.recognitionAttemptId,
            photoId = fixture.identity.imageId,
            photoIdentityHash = requireNotNull(fixture.identity.photoSha256),
            snapshotId = requireNotNull(fixture.store.snapshot?.committedResultSnapshot).snapshotId,
            snapshotContentHash = requireNotNull(fixture.store.snapshot?.committedResultSnapshot).contentHash,
            handoffAckEventSequence = 0L,
            transferredAtUptimeMs = fixture.clock.get(),
        )
        assertFalse(fixture.orchestrator.transferResultSceneOwner(fixture.identity, receipt))
        assertEquals("RECOGNITION", fixture.store.snapshot?.sceneOwner?.name)
        assertEquals(null, fixture.controller.resultHandoffEndpointStateSnapshot().sceneOwnerReceiptId)
    }

    @Test
    fun productionConsumerCommitsAValidNameMilestoneToBothEndpoints() {
        val fixture = RecognitionV12TestFixture.create()
        val glyph = prepareNameStable(fixture)
        val event = fixture.resultEvent(
            glyphReadiness = glyph,
            stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
        )

        val receipt = fixture.orchestrator.consumeResultHandoff(fixture.identity, event)

        assertTrue("production Consumer should accept the valid TEST_FIXTURE milestone: ${receipt.rejectionReason}",
            receipt.accepted)
        val controller = fixture.controller.resultHandoffEndpointStateSnapshot()
        val store = fixture.store.resultHandoffEndpointStateSnapshot(fixture.key)
        assertEquals(listOf(event), controller.acceptedEvents)
        assertEquals(controller.acceptedEvents, store.acceptedEvents)
        assertEquals(controller.completedSubstages, store.completedSubstages)
        assertEquals(1L, controller.lastEventSequence)
        assertEquals(1L, store.lastEventSequence)
        assertEquals("COMMITTED", fixture.orchestrator.resultHandoffConsumer.commitCoordinator
            .ledgerSnapshot().last().resultStatus)
    }

    @Test
    fun controllerCommitFailureLeavesBothEndpointBusinessStatesUnchanged() {
        val fixture = RecognitionV12TestFixture.create(
            transactionFailures = object : RecognitionResultHandoffFailureInjector {
                override fun beforeControllerCommit(transaction: RecognitionResultHandoffTransaction) =
                    "TEST_FIXTURE_CONTROLLER_COMMIT_FAILED"
            },
        )
        val glyph = prepareNameStable(fixture)
        val beforeController = fixture.controller.resultHandoffEndpointStateSnapshot()
        val beforeStore = fixture.store.resultHandoffEndpointStateSnapshot(fixture.key)

        val receipt = fixture.orchestrator.consumeResultHandoff(
            fixture.identity,
            fixture.resultEvent(glyphReadiness = glyph, stage = RecognitionSceneStage.SPECIES_NAME_REVEAL),
        )

        assertFalse(receipt.accepted)
        assertEquals("TEST_FIXTURE_CONTROLLER_COMMIT_FAILED", receipt.rejectionReason)
        assertEquals(beforeController, fixture.controller.resultHandoffEndpointStateSnapshot())
        assertEquals(beforeStore, fixture.store.resultHandoffEndpointStateSnapshot(fixture.key))
    }

    @Test
    fun storeCommitFailureCompensatesControllerAndRestoresBothEndpoints() {
        val fixture = RecognitionV12TestFixture.create(
            transactionFailures = object : RecognitionResultHandoffFailureInjector {
                override fun beforeStoreCommit(transaction: RecognitionResultHandoffTransaction) =
                    "TEST_FIXTURE_STORE_COMMIT_FAILED"
            },
        )
        val glyph = prepareNameStable(fixture)
        val beforeController = fixture.controller.resultHandoffEndpointStateSnapshot()
        val beforeStore = fixture.store.resultHandoffEndpointStateSnapshot(fixture.key)

        val receipt = fixture.orchestrator.consumeResultHandoff(
            fixture.identity,
            fixture.resultEvent(glyphReadiness = glyph, stage = RecognitionSceneStage.SPECIES_NAME_REVEAL),
        )

        assertFalse(receipt.accepted)
        assertEquals("TEST_FIXTURE_STORE_COMMIT_FAILED", receipt.rejectionReason)
        assertEquals(beforeController, fixture.controller.resultHandoffEndpointStateSnapshot())
        assertEquals(beforeStore, fixture.store.resultHandoffEndpointStateSnapshot(fixture.key))
        assertFalse(fixture.controller.isResultTransactionInDoubt())
        assertFalse(fixture.store.isResultTransactionInDoubt(fixture.key))
    }

    @Test
    fun failedControllerCompensationMarksBothEndpointsTransactionInDoubt() {
        val fixture = RecognitionV12TestFixture.create(
            transactionFailures = object : RecognitionResultHandoffFailureInjector {
                override fun beforeStoreCommit(transaction: RecognitionResultHandoffTransaction) =
                    "TEST_FIXTURE_STORE_COMMIT_FAILED"

                override fun beforeControllerCompensation(transaction: RecognitionResultHandoffTransaction) =
                    "TEST_FIXTURE_COMPENSATION_FAILED"
            },
        )
        val glyph = prepareNameStable(fixture)
        val receipt = fixture.orchestrator.consumeResultHandoff(
            fixture.identity,
            fixture.resultEvent(glyphReadiness = glyph, stage = RecognitionSceneStage.SPECIES_NAME_REVEAL),
        )

        assertFalse(receipt.accepted)
        assertEquals("COMPENSATION_FAILED_TRANSACTION_IN_DOUBT", receipt.rejectionReason)
        assertTrue(fixture.controller.isResultTransactionInDoubt())
        assertTrue(fixture.store.isResultTransactionInDoubt(fixture.key))
        assertEquals("TRANSACTION_IN_DOUBT", fixture.orchestrator.resultHandoffConsumer.commitCoordinator
            .ledgerSnapshot().last().resultStatus)
    }

    @Test
    fun endpointCompensationCanBeRepeatedWithoutChangingTheRestoredState() {
        val fixture = RecognitionV12TestFixture.create()
        val glyph = prepareNameStable(fixture)
        val event = fixture.resultEvent(glyphReadiness = glyph, stage = RecognitionSceneStage.SPECIES_NAME_REVEAL)
        val result = requireNotNull(fixture.store.snapshot?.committedResultSnapshot)
        val transaction = RecognitionResultHandoffTransaction.create(event, result.snapshotId, result.contentHash)
        val controllerToken = requireNotNull(fixture.controller.prepareResultHandoffTransaction(transaction))
        val storeToken = requireNotNull(fixture.store.prepareResultHandoffTransaction(fixture.key, transaction))
        val beforeController = fixture.controller.resultHandoffEndpointStateSnapshot()
        val beforeStore = fixture.store.resultHandoffEndpointStateSnapshot(fixture.key)

        assertTrue(fixture.controller.commitPreparedResultHandoffTransaction(controllerToken).accepted)
        assertTrue(fixture.store.commitPreparedResultHandoffTransaction(storeToken).accepted)
        assertTrue(fixture.controller.compensateResultHandoffTransaction(controllerToken))
        assertTrue(fixture.controller.compensateResultHandoffTransaction(controllerToken))
        assertTrue(fixture.store.compensateResultHandoffTransaction(storeToken))
        assertTrue(fixture.store.compensateResultHandoffTransaction(storeToken))

        assertEquals(beforeController, fixture.controller.resultHandoffEndpointStateSnapshot())
        assertEquals(beforeStore, fixture.store.resultHandoffEndpointStateSnapshot(fixture.key))
    }

    @Test
    fun exactRetryIsIdempotentAndDifferentPayloadAtTheSameSequenceIsRejected() {
        val fixture = RecognitionV12TestFixture.create()
        val glyph = prepareNameStable(fixture)
        val event = fixture.resultEvent(glyphReadiness = glyph, stage = RecognitionSceneStage.SPECIES_NAME_REVEAL)
        assertTrue(fixture.orchestrator.consumeResultHandoff(fixture.identity, event).accepted)
        val accepted = fixture.controller.resultHandoffEndpointStateSnapshot()

        assertTrue(fixture.orchestrator.consumeResultHandoff(fixture.identity, event.copy()).accepted)
        val conflict = fixture.orchestrator.consumeResultHandoff(
            fixture.identity,
            event.copy(feedback = "TEST_FIXTURE_CHANGED_PAYLOAD"),
        )

        assertFalse(conflict.accepted)
        assertEquals("EVENT_SEQUENCE_PAYLOAD_CONFLICT", conflict.rejectionReason)
        assertEquals(accepted.acceptedEvents, fixture.controller.resultHandoffEndpointStateSnapshot().acceptedEvents)
        assertEquals(accepted.acceptedEvents, fixture.store.resultHandoffEndpointStateSnapshot(fixture.key).acceptedEvents)
    }

    @Test
    fun preparedEndpointTokensExpireWhenTheirSourceRevisionsChange() {
        val fixture = RecognitionV12TestFixture.create()
        val glyph = prepareNameStable(fixture)
        val event = fixture.resultEvent(glyphReadiness = glyph, stage = RecognitionSceneStage.SPECIES_NAME_REVEAL)
        val result = requireNotNull(fixture.store.snapshot?.committedResultSnapshot)
        val transaction = RecognitionResultHandoffTransaction.create(event, result.snapshotId, result.contentHash)
        val controllerToken = requireNotNull(fixture.controller.prepareResultHandoffTransaction(transaction))
        val storeToken = requireNotNull(fixture.store.prepareResultHandoffTransaction(fixture.key, transaction))

        fixture.controller.setResultGeometryState(
            SceneGeometryState.READY,
            nowMs = fixture.clock.get() + 1L,
            currentIdentity = fixture.identity,
            geometryVersions = setOf(8L),
        )
        assertTrue(fixture.store.updatePlaybackProgress(fixture.key, RecognitionSceneStage.SPECIES_NAME_REVEAL, 1f))

        assertFalse(fixture.controller.isPreparedResultHandoffCurrent(controllerToken))
        assertFalse(fixture.store.isPreparedResultHandoffCurrent(storeToken))
    }

    @Test
    fun ownerTransferSecondEndpointFailureCompensatesController() {
        val fixture = RecognitionV12TestFixture.create(
            transactionFailures = object : RecognitionResultHandoffFailureInjector {
                override fun beforeStoreOwnerCommit(receipt: RecognitionSceneOwnerTransferReceipt) =
                    "TEST_FIXTURE_STORE_OWNER_COMMIT_FAILED"
            },
        )
        val nameStable = prepareNameStable(fixture)
        val nameEvent = fixture.resultEvent(
            glyphReadiness = nameStable,
            stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
        )
        assertTrue(fixture.orchestrator.consumeResultHandoff(fixture.identity, nameEvent).accepted)
        assertTrue(fixture.orchestrator.dispatchSceneEvent(fixture.identity, "TEST_FIXTURE_ENTER_RESIDUE") {
            fixture.controller.beginStepPreview(RecognitionSceneStage.RESIDUE_SETTLE, fixture.clock.get() + 2L)
            fixture.controller.currentStage == RecognitionSceneStage.RESIDUE_SETTLE
        } == true)
        val stableGlyph = fixture.controller.resultHandoffEndpointStateSnapshot().glyphReadiness
        assertTrue(fixture.orchestrator.consumeResultHandoff(
            fixture.identity,
            fixture.resultEvent(
                substage = ResultHandoffSubstage.PHOTO_SETTLE,
                eventSequence = 2L,
                stage = RecognitionSceneStage.RESIDUE_SETTLE,
                timestampMs = fixture.clock.get() + 3L,
                glyphReadiness = stableGlyph,
            ),
        ).accepted)
        assertTrue(fixture.orchestrator.consumeResultHandoff(
            fixture.identity,
            fixture.resultEvent(
                substage = ResultHandoffSubstage.RESULT_SCENE_HANDOFF,
                eventSequence = 3L,
                stage = RecognitionSceneStage.RESIDUE_SETTLE,
                timestampMs = fixture.clock.get() + 4L,
                glyphReadiness = stableGlyph,
            ),
        ).accepted)
        val snapshot = requireNotNull(fixture.store.snapshot?.committedResultSnapshot)
        val receipt = RecognitionSceneOwnerTransferReceipt(
            receiptId = "TEST_FIXTURE:owner-transfer-compensated",
            recognitionSessionId = fixture.key.recognitionSessionId,
            attemptId = fixture.key.recognitionAttemptId,
            photoId = fixture.identity.imageId,
            photoIdentityHash = requireNotNull(fixture.identity.photoSha256),
            snapshotId = snapshot.snapshotId,
            snapshotContentHash = snapshot.contentHash,
            handoffAckEventSequence = 3L,
            transferredAtUptimeMs = fixture.clock.get() + 5L,
        )

        assertFalse(fixture.orchestrator.transferResultSceneOwner(fixture.identity, receipt))
        assertEquals(null, fixture.controller.resultHandoffEndpointStateSnapshot().sceneOwnerReceiptId)
        assertEquals(null, fixture.store.resultHandoffEndpointStateSnapshot(fixture.key).sceneOwnerReceiptId)
        assertFalse(fixture.controller.isResultTransactionInDoubt())
        assertFalse(fixture.store.isResultTransactionInDoubt(fixture.key))
    }

    private fun prepareNameStable(fixture: RecognitionV12TestFixture): RecognitionGlyphReadiness {
        val now = fixture.clock.get()
        assertTrue(fixture.orchestrator.dispatchSceneEvent(fixture.identity, "TEST_FIXTURE_PHOTO_FRAME") {
            fixture.controller.markPhotoFirstFrameCommitted(fixture.identity, now)
        } == true)
        assertTrue(fixture.orchestrator.dispatchSceneEvent(fixture.identity, "TEST_FIXTURE_RESULT_GEOMETRY") {
            fixture.controller.setResultGeometryState(
                state = SceneGeometryState.READY,
                nowMs = now + 1L,
                currentIdentity = fixture.identity,
                geometryVersions = setOf(7L),
            )
            true
        } == true)
        assertTrue(fixture.orchestrator.dispatchSceneEvent(fixture.identity, "TEST_FIXTURE_NAME_STAGE") {
            fixture.controller.beginStepPreview(RecognitionSceneStage.SPECIES_NAME_REVEAL, now + 1L)
            fixture.controller.currentStage == RecognitionSceneStage.SPECIES_NAME_REVEAL
        } == true)
        val descriptor = RecognitionGlyphPathDescriptor(
            identity = fixture.identity,
            speciesKey = "test_fixture_species",
            speciesName = "测试鱼",
            pathId = "TEST_FIXTURE:glyph:${fixture.identity.attemptId}",
            geometryVersion = 7L,
            expectedCharacterCount = 3,
            builtCharacterCount = 3,
            contourCount = 12,
            totalPathLengthPx = 250f,
            bounds = RecognitionGlyphBounds(0f, 0f, 90f, 36f),
        )
        val pathReady = RecognitionGlyphReadiness(
            speciesResultReady = true,
            glyphPathReady = true,
            descriptor = descriptor,
        )
        assertTrue(fixture.orchestrator.dispatchSceneEvent(fixture.identity, "TEST_FIXTURE_GLYPH_PATH") {
            fixture.controller.onGlyphPathReady(pathReady, now + 1L, fixture.identity)
            fixture.controller.currentStage == RecognitionSceneStage.SPECIES_NAME_REVEAL
        } == true)
        val rendered = pathReady.copy(
            glyphRevealRendered = true,
            renderReceipt = RecognitionGlyphDrawReceipt(
                identity = fixture.identity,
                speciesKey = descriptor.speciesKey,
                speciesName = descriptor.speciesName,
                pathId = descriptor.pathId,
                geometryVersion = descriptor.geometryVersion,
                renderedProgress = 1f,
                fillPathDrawn = true,
                contourPathDrawn = true,
                drawPassSequence = 1L,
            ),
            framePresentedReceipt = RecognitionFramePresentedReceipt(
                identity = fixture.identity,
                snapshotId = null,
                snapshotContentHash = null,
                renderer = "COMPOSE_TEXT_GLYPH",
                stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
                checkpointId = "KF18",
                frameSequence = 1L,
                geometryVersion = descriptor.geometryVersion,
                drawPassSequence = 1L,
                presentFenceSignalTimeNanos = 1L,
                observedAtUptimeMs = now + 2L,
            ),
        )
        assertTrue(fixture.orchestrator.submitRenderReceipt(fixture.identity, "TEST_FIXTURE_GLYPH_DRAW") {
            fixture.controller.onGlyphRevealRendered(rendered, fixture.identity)
        })
        assertTrue(fixture.store.claimPlayback(fixture.key))
        assertTrue(fixture.store.startPlayback(fixture.key))
        assertTrue(fixture.store.updatePlaybackProgress(
            fixture.key, RecognitionSceneStage.SPECIES_NAME_REVEAL, 1f,
        ))
        return rendered.copy(nameStable = true)
    }
}
