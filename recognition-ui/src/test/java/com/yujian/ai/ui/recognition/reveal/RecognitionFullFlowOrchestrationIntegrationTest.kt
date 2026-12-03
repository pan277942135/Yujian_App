package com.yujian.ai.ui.recognition.reveal

import android.graphics.Path
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.RecognitionPhase
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.ui.screens.toFishSubjectFailureResult
import com.yujian.ai.ui.waterlight.core.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecognitionFullFlowOrchestrationIntegrationTest {
    @Test
    fun productionDetectorAcceptanceRecordsReceiptAndOpensControllerGate() {
        val fixture = RecognitionV12TestFixture.create(
            commitResultAtCreate = false,
            recordClassifierAtCreate = false,
            detectorAcceptedAtCreate = false,
        )
        assertEquals(null, fixture.store.snapshot?.detectorAcceptedReceipt)
        val receipt = acceptDetector(fixture, acceptedAtUptimeMs = 1_000L)
        assertNotNull(receipt)
        assertEquals(receipt, acceptDetector(fixture, acceptedAtUptimeMs = 1_001L))
        assertEquals(receipt, fixture.store.snapshot?.detectorAcceptedReceipt)
        assertEquals(true, receipt?.isValid())
        assertEquals("READY", fixture.controller.modelGates.detector.name)
        assertEquals(RecognitionV12TestFixture.SESSION, fixture.store.snapshot?.recognitionSessionId)
        assertEquals(RecognitionV12TestFixture.ATTEMPT, fixture.store.snapshot?.recognitionAttemptId)
    }

    @Test
    fun detectorAcceptanceRejectsStaleAttemptAndUnmatchedRawBoxWithoutChangingOwners() {
        val fixture = RecognitionV12TestFixture.create(detectorAcceptedAtCreate = false)
        val result = fixture.recognitionResult
        val stale = fixture.orchestrator.acceptDetectorResultAndDispatch(
            identity = fixture.identity.copy(attemptId = "TEST_FIXTURE:stale-attempt"),
            detectorRun = result.detectorRun,
            assessment = result.assessment,
            acceptedAtUptimeMs = 1_000L,
        )
        val rawOutputMismatch = fixture.orchestrator.acceptDetectorResultAndDispatch(
            identity = fixture.identity,
            detectorRun = result.detectorRun.copy(detections = emptyList()),
            assessment = result.assessment,
            acceptedAtUptimeMs = 1_001L,
        )

        assertEquals(null, stale)
        assertEquals(null, rawOutputMismatch)
        assertEquals(null, fixture.store.snapshot?.detectorAcceptedReceipt)
        assertEquals(SceneResourceState.WAITING, fixture.controller.modelGates.detector)
    }

    @Test
    fun slimSamFailureEvidenceRetainsTheOriginalExceptionCauseAndStack() {
        val root = IllegalArgumentException("TEST_FIXTURE_INVALID_TENSOR")
        val failure = IllegalStateException("TEST_FIXTURE_DECODER_RUN_FAILED", root)
            .toFishSubjectFailureResult()

        assertEquals(SubjectStatus.FAILED, failure.status)
        assertEquals("MODEL_INFERENCE_FAILED", failure.errorCode)
        assertEquals(IllegalStateException::class.java.name, failure.exceptionClass)
        assertTrue(failure.rootCause.orEmpty().contains("TEST_FIXTURE_INVALID_TENSOR"))
        assertTrue(failure.errorStackTrace.orEmpty().contains("TEST_FIXTURE_DECODER_RUN_FAILED"))
        assertTrue(failure.errorStackTrace.orEmpty().contains("TEST_FIXTURE_INVALID_TENSOR"))
    }

    @Test
    fun classifierAndEncoderAdaptersCanOverlapAfterAValidDetectorBoundary() = runBlocking {
        val fixture = RecognitionV12TestFixture.create()
        assertDetectorReady(fixture)
        val bothEntered = CountDownLatch(2)
        val release = CountDownLatch(1)
        val active = AtomicInteger()
        val maxActive = AtomicInteger()
        val branchIntervals = ConcurrentHashMap<RecognitionModelBranch, Pair<Long, Long>>()
        suspend fun branch(branch: RecognitionModelBranch): String = fixture.orchestrator.executeModelBoundary(
            fixture.identity,
            branch,
        ) {
            val startedAtNs = System.nanoTime()
            val count = active.incrementAndGet()
            maxActive.updateAndGet { maxOf(it, count) }
            bothEntered.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            branchIntervals[branch] = startedAtNs to System.nanoTime()
            active.decrementAndGet()
            "TEST_FIXTURE:${branch.name}"
        }
        val classifier = async(Dispatchers.IO) { branch(RecognitionModelBranch.CLASSIFIER) }
        val encoder = async(Dispatchers.IO) { branch(RecognitionModelBranch.VISION_ENCODER) }
        assertTrue("both production model-boundary calls should overlap", bothEntered.await(5, TimeUnit.SECONDS))
        release.countDown()
        assertEquals("TEST_FIXTURE:CLASSIFIER", classifier.await())
        assertEquals("TEST_FIXTURE:VISION_ENCODER", encoder.await())
        assertTrue(maxActive.get() >= 2)
        val classifierInterval = requireNotNull(branchIntervals[RecognitionModelBranch.CLASSIFIER])
        val encoderInterval = requireNotNull(branchIntervals[RecognitionModelBranch.VISION_ENCODER])
        assertTrue(
            "branch monotonic intervals must overlap",
            maxOf(classifierInterval.first, encoderInterval.first) < minOf(classifierInterval.second, encoderInterval.second),
        )
        assertEquals(RecognitionModelBranchStatus.READY, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.CLASSIFIER))
        assertEquals(RecognitionModelBranchStatus.READY, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.VISION_ENCODER))
        val decoder = fixture.orchestrator.executeDecoderBoundary(
            fixture.identity,
            decoderAdmissionEvidence(fixture),
        ) { "TEST_FIXTURE_DECODER_AFTER_EMBEDDING_AND_PROMPT" }
        assertEquals("TEST_FIXTURE_DECODER_AFTER_EMBEDDING_AND_PROMPT", decoder)
        assertEquals(RecognitionModelBranchStatus.READY, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.DECODER))
    }

    @Test
    fun decoderBoundaryWaitsUntilBothParallelBranchesAreReady() = runBlocking {
        val fixture = RecognitionV12TestFixture.create()
        assertDetectorReady(fixture)
        val classifierEntered = CompletableDeferred<Unit>()
        val encoderEntered = CompletableDeferred<Unit>()
        val classifierRelease = CompletableDeferred<Unit>()
        val encoderRelease = CompletableDeferred<Unit>()
        val classifier = async(Dispatchers.IO) {
            fixture.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.CLASSIFIER) {
                classifierEntered.complete(Unit)
                classifierRelease.await()
            }
        }
        val encoder = async(Dispatchers.IO) {
            fixture.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.VISION_ENCODER) {
                encoderEntered.complete(Unit)
                encoderRelease.await()
            }
        }
        classifierEntered.await()
        encoderEntered.await()

        var decoderStarted = false
        val decoder = async {
            fixture.orchestrator.awaitModelBranchesReady(
                identity = fixture.identity,
                branches = setOf(RecognitionModelBranch.CLASSIFIER, RecognitionModelBranch.VISION_ENCODER),
                timeoutMs = 2_000L,
            )
            fixture.orchestrator.executeDecoderBoundary(
                fixture.identity,
                decoderAdmissionEvidence(fixture),
            ) {
                decoderStarted = true
                "TEST_FIXTURE_DECODER_AFTER_BOTH_BRANCHES"
            }
        }

        delay(25L)
        assertFalse("Decoder must wait while either prerequisite branch is RUNNING", decoderStarted)
        classifierRelease.complete(Unit)
        classifier.await()
        delay(25L)
        assertFalse("Decoder must still wait for the Encoder output", decoderStarted)
        encoderRelease.complete(Unit)
        encoder.await()

        assertEquals("TEST_FIXTURE_DECODER_AFTER_BOTH_BRANCHES", decoder.await())
        assertTrue(decoderStarted)
        assertEquals(RecognitionModelBranchStatus.READY, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.CLASSIFIER))
        assertEquals(RecognitionModelBranchStatus.READY, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.VISION_ENCODER))
        assertEquals(RecognitionModelBranchStatus.READY, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.DECODER))
    }

    @Test
    fun classifierBoundaryRegistersOnlyAValidCurrentAttemptTensorReceipt() = runBlocking {
        val validFixture = RecognitionV12TestFixture.create()
        assertDetectorReady(validFixture)
        val prediction = requireNotNull(validFixture.recognitionResult.prediction)
        validFixture.orchestrator.executeModelBoundary(
            validFixture.identity,
            RecognitionModelBranch.CLASSIFIER,
        ) { prediction }
        val accepted = requireNotNull(
            validFixture.orchestrator.modelOutputEvidence(
                RecognitionModelBranch.CLASSIFIER,
                validFixture.identity,
            ),
        )
        assertEquals(requireNotNull(prediction.classifierOutputReceipt).contentHash, accepted.outputContentSha256)
        assertEquals(requireNotNull(prediction.classifierOutputReceipt).modelIdentity.modelId, accepted.modelId)

        val staleFixture = RecognitionV12TestFixture.create()
        assertDetectorReady(staleFixture)
        val stalePrediction = requireNotNull(staleFixture.recognitionResult.prediction).let { current ->
            current.copy(
                classifierOutputReceipt = requireNotNull(current.classifierOutputReceipt)
                    .copy(attemptId = "TEST_FIXTURE:stale-attempt"),
            )
        }
        val rejection = runCatching {
            staleFixture.orchestrator.executeModelBoundary(
                staleFixture.identity,
                RecognitionModelBranch.CLASSIFIER,
            ) { stalePrediction }
        }.exceptionOrNull()
        assertTrue(rejection is IllegalStateException)
        assertTrue(rejection?.message.orEmpty().contains("CLASSIFIER_OUTPUT_RECEIPT_INVALID"))
        assertEquals(RecognitionModelBranchStatus.FAILED,
            staleFixture.orchestrator.modelBranchStatus(RecognitionModelBranch.CLASSIFIER))
        assertEquals(null, staleFixture.orchestrator.modelOutputEvidence(
            RecognitionModelBranch.CLASSIFIER,
            staleFixture.identity,
        ))
    }

    @Test
    fun duplicateModelBranchSubmissionCannotRepeatAnAttemptInference() = runBlocking {
        val fixture = RecognitionV12TestFixture.create()
        assertDetectorReady(fixture)
        var invocationCount = 0
        assertEquals(
            "TEST_FIXTURE_DETECTOR",
            fixture.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.DETECTOR) {
                invocationCount += 1
                "TEST_FIXTURE_DETECTOR"
            },
        )

        val duplicate = runCatching {
            fixture.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.DETECTOR) {
                invocationCount += 1
                "TEST_FIXTURE_DUPLICATE_DETECTOR"
            }
        }.exceptionOrNull()

        assertTrue(duplicate is StaleRecognitionAttemptException)
        assertTrue(duplicate?.message.orEmpty().contains("MODEL_BRANCH_ALREADY_CLAIMED:DETECTOR:READY"))
        assertEquals(1, invocationCount)
        assertEquals(RecognitionModelBranchStatus.READY, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.DETECTOR))
    }

    @Test
    fun classifierEncoderAndDecoderCannotStartBeforeDetectorIsValid() = runBlocking {
        val fixture = RecognitionV12TestFixture.create(
            commitResultAtCreate = false,
            recordClassifierAtCreate = false,
            detectorAcceptedAtCreate = false,
        )
        var operationCount = 0
        for (branch in listOf(
                RecognitionModelBranch.CLASSIFIER,
                RecognitionModelBranch.VISION_ENCODER,
                RecognitionModelBranch.SLIMSAM,
                RecognitionModelBranch.DECODER,
            )
        ) {
            val failure = runCatching {
                fixture.orchestrator.executeModelBoundary(fixture.identity, branch) {
                    operationCount++
                    "TEST_FIXTURE:${branch.name}"
                }
            }.exceptionOrNull()
            assertTrue("$branch should fail closed before detector readiness", failure is StaleRecognitionAttemptException)
            assertTrue(failure?.message.orEmpty().contains("DETECTOR_NOT_VALID"))
        }
        assertEquals(0, operationCount)

        assertDetectorReady(fixture)
        val decoderError = runCatching {
            fixture.orchestrator.executeModelBoundary(
                fixture.identity,
                RecognitionModelBranch.DECODER,
            ) {
                operationCount++
                "TEST_FIXTURE_DECODER_WITHOUT_EVIDENCE"
            }
        }.exceptionOrNull()
        assertTrue(decoderError is StaleRecognitionAttemptException)
        assertTrue(decoderError?.message.orEmpty().contains("DECODER_ADMISSION_EVIDENCE_REQUIRED"))
        assertEquals(0, operationCount)
        val evidenceWithoutCompletedBranches = runCatching {
            fixture.orchestrator.executeDecoderBoundary(fixture.identity, decoderAdmissionEvidence(fixture)) {
                operationCount++
                "TEST_FIXTURE_DECODER_BEFORE_BRANCHES"
            }
        }.exceptionOrNull()
        assertTrue(evidenceWithoutCompletedBranches is StaleRecognitionAttemptException)
        assertTrue(evidenceWithoutCompletedBranches?.message.orEmpty().contains("CLASSIFIER_BRANCH_NOT_READY"))
        assertEquals(0, operationCount)
    }

    @Test
    fun classifierAndEncoderFailuresAreIndependentAndDoNotCancelTheOtherBranch() = runBlocking {
        val classifierFailureFixture = RecognitionV12TestFixture.create()
        assertDetectorReady(classifierFailureFixture)
        val classifierFailure = async {
            runCatching {
                classifierFailureFixture.orchestrator.executeModelBoundary(
                    classifierFailureFixture.identity,
                    RecognitionModelBranch.CLASSIFIER,
                ) { error("TEST_FIXTURE_CLASSIFIER_FAILURE") }
            }
        }
        val encoderSuccess = async {
            classifierFailureFixture.orchestrator.executeModelBoundary(
                classifierFailureFixture.identity,
                RecognitionModelBranch.VISION_ENCODER,
            ) { "TEST_FIXTURE_ENCODER_READY" }
        }
        assertTrue(classifierFailure.await().isFailure)
        assertEquals("TEST_FIXTURE_ENCODER_READY", encoderSuccess.await())
        assertEquals(RecognitionModelBranchStatus.FAILED, classifierFailureFixture.orchestrator.modelBranchStatus(RecognitionModelBranch.CLASSIFIER))
        assertEquals(RecognitionModelBranchStatus.READY, classifierFailureFixture.orchestrator.modelBranchStatus(RecognitionModelBranch.VISION_ENCODER))

        val encoderFailureFixture = RecognitionV12TestFixture.create(
            attemptId = "TEST_FIXTURE:encoder-failure-attempt",
            imageId = "TEST_FIXTURE:encoder-failure-photo",
        )
        assertDetectorReady(encoderFailureFixture)
        val encoderFailure = async {
            runCatching {
                encoderFailureFixture.orchestrator.executeModelBoundary(
                    encoderFailureFixture.identity,
                    RecognitionModelBranch.VISION_ENCODER,
                ) { error("TEST_FIXTURE_ENCODER_FAILURE") }
            }
        }
        val classifierSuccess = async {
            encoderFailureFixture.orchestrator.executeModelBoundary(
                encoderFailureFixture.identity,
                RecognitionModelBranch.CLASSIFIER,
            ) { "TEST_FIXTURE_CLASSIFIER_READY" }
        }
        assertTrue(encoderFailure.await().isFailure)
        assertEquals("TEST_FIXTURE_CLASSIFIER_READY", classifierSuccess.await())
        assertEquals(RecognitionModelBranchStatus.FAILED, encoderFailureFixture.orchestrator.modelBranchStatus(RecognitionModelBranch.VISION_ENCODER))
        assertEquals(RecognitionModelBranchStatus.READY, encoderFailureFixture.orchestrator.modelBranchStatus(RecognitionModelBranch.CLASSIFIER))
    }

    @Test
    fun n14DecoderRejectsEmbeddingEvidenceFromAnEarlierAttempt() = runBlocking {
        val fixture = RecognitionV12TestFixture.create()
        assertDetectorReady(fixture)
        fixture.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.CLASSIFIER) {
            "TEST_FIXTURE_CLASSIFIER_READY"
        }
        fixture.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.VISION_ENCODER) {
            "TEST_FIXTURE_ENCODER_READY"
        }
        val evidence = decoderAdmissionEvidence(fixture)
        val staleAttempt = fixture.identity.copy(attemptId = "TEST_FIXTURE:prior-attempt")
        val staleEmbedding = evidence.copy(
            embedding = requireNotNull(evidence.embedding).copy(identity = staleAttempt),
        )
        var decoderInvocationCount = 0
        val rejection = runCatching {
            fixture.orchestrator.executeDecoderBoundary(fixture.identity, staleEmbedding) {
                decoderInvocationCount++
                "TEST_FIXTURE_INVALID_DECODER"
            }
        }.exceptionOrNull()

        assertTrue(rejection is StaleRecognitionAttemptException)
        assertTrue(rejection?.message.orEmpty().contains("ENCODER_EMBEDDING_NOT_READY_FOR_ATTEMPT"))
        assertEquals(0, decoderInvocationCount)
        assertEquals(RecognitionModelBranchStatus.FAILED, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.DECODER))
    }

    @Test
    fun n15DecoderRejectsPromptEvidenceForAnotherAttempt() = runBlocking {
        val fixture = RecognitionV12TestFixture.create()
        assertDetectorReady(fixture)
        fixture.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.CLASSIFIER) {
            "TEST_FIXTURE_CLASSIFIER_READY"
        }
        fixture.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.VISION_ENCODER) {
            "TEST_FIXTURE_ENCODER_READY"
        }
        val evidence = decoderAdmissionEvidence(fixture)
        val staleAttempt = fixture.identity.copy(attemptId = "TEST_FIXTURE:prior-prompt-attempt")
        val stalePrompt = evidence.copy(prompt = requireNotNull(evidence.prompt).copy(identity = staleAttempt))
        var decoderInvocationCount = 0
        val rejection = runCatching {
            fixture.orchestrator.executeDecoderBoundary(fixture.identity, stalePrompt) {
                decoderInvocationCount++
                "TEST_FIXTURE_INVALID_DECODER"
            }
        }.exceptionOrNull()

        assertTrue(rejection is StaleRecognitionAttemptException)
        assertTrue(rejection?.message.orEmpty().contains("PROMPT_ATTEMPT_OR_PHOTO_MISMATCH"))
        assertEquals(0, decoderInvocationCount)
        assertEquals(RecognitionModelBranchStatus.FAILED, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.DECODER))
    }

    @Test
    fun modelBranchTimeoutIsRecordedWithoutCancellingTheOtherBranch() = runBlocking {
        val fixture = RecognitionV12TestFixture.create()
        assertDetectorReady(fixture)
        val classifier = async {
            runCatching {
                withTimeout(20L) {
                    fixture.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.CLASSIFIER) {
                        delay(500L)
                        "TEST_FIXTURE_LATE_CLASSIFIER"
                    }
                }
            }
        }
        val encoder = async {
            fixture.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.VISION_ENCODER) {
                "TEST_FIXTURE_ENCODER_READY"
            }
        }
        assertTrue(classifier.await().isFailure)
        assertEquals("TEST_FIXTURE_ENCODER_READY", encoder.await())
        assertEquals(RecognitionModelBranchStatus.TIMED_OUT, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.CLASSIFIER))
        assertEquals(RecognitionModelBranchStatus.READY, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.VISION_ENCODER))
    }

    @Test
    fun fiveAttemptRoundsIsolateCurrentPhotoAndRejectLatePriorResultEvents() {
        val store = RecognitionRevealSessionStore()
        val controller = RecognitionSceneAnimationController()
        val a = RecognitionV12TestFixture.create(
            sessionId = "TEST_FIXTURE:five-round-session",
            attemptId = "TEST_FIXTURE:attempt-A",
            imageId = "TEST_FIXTURE:photo-A",
            sessionStore = store,
            sceneController = controller,
        )
        val aSnapshot = requireNotNull(store.snapshot)
        assertEquals(a.identity.attemptId, aSnapshot.recognitionAttemptId)
        assertEquals(a.identity.imageId, aSnapshot.image?.imageId)
        assertTrue(aSnapshot.productionResult?.ready == true)
        val aEvent = a.resultEvent()

        val b = RecognitionV12TestFixture.create(
            sessionId = a.key.recognitionSessionId,
            attemptId = "TEST_FIXTURE:attempt-B",
            imageId = "TEST_FIXTURE:photo-B",
            sessionStore = store,
            sceneController = controller,
        )
        assertNotEquals(a.identity.photoSha256, b.identity.photoSha256)
        assertEquals("TEST_FIXTURE:attempt-B", store.snapshot?.recognitionAttemptId)
        val bInput = requireNotNull(store.snapshot?.prediction?.classifierInputReceipt)
        assertEquals(b.identity.attemptId, bInput.attemptId)
        assertEquals(b.identity.imageId, bInput.photoId)
        assertFalse(b.orchestrator.consumeResultHandoff(a.identity, aEvent).accepted)
        assertEquals("TEST_FIXTURE:attempt-B", store.snapshot?.recognitionAttemptId)
        assertTrue(store.snapshot?.fishPathSnapshot == null)
        val bOrbOnlyPath = requireNotNull(store.snapshot?.orbOnlyReturnPathSnapshot)
        assertEquals(b.identity.attemptId, bOrbOnlyPath.attemptId)
        assertEquals(b.identity.imageId, bOrbOnlyPath.imageId)

        val c = RecognitionV12TestFixture.create(
            sessionId = a.key.recognitionSessionId,
            attemptId = "TEST_FIXTURE:attempt-C",
            imageId = "TEST_FIXTURE:photo-C",
            sessionStore = store,
            sceneController = controller,
        )
        assertEquals(SubjectStatus.FAILED, store.snapshot?.subjectResult?.status)
        assertTrue(store.snapshot?.fishPathSnapshot == null)

        val d = RecognitionV12TestFixture.create(
            now = 2_000L,
            attemptDeadline = RecognitionAttemptDeadline(startedAtUptimeMs = 0L, timeoutMs = 1_000L),
            sessionId = a.key.recognitionSessionId,
            attemptId = "TEST_FIXTURE:attempt-D",
            imageId = "TEST_FIXTURE:photo-D",
            sessionStore = store,
            sceneController = controller,
        )
        val dTimeout = d.orchestrator.consumeResultHandoff(d.identity, d.resultEvent())
        assertFalse(dTimeout.accepted)
        assertEquals("ATTEMPT_DEADLINE_EXPIRED", dTimeout.rejectionReason)
        assertTrue(store.snapshot?.resultHandoffState?.acceptedEvents.orEmpty().isEmpty())

        val e = RecognitionV12TestFixture.create(
            sessionId = a.key.recognitionSessionId,
            attemptId = "TEST_FIXTURE:attempt-E",
            imageId = "TEST_FIXTURE:photo-E",
            sessionStore = store,
            sceneController = controller,
        )
        assertNotEquals(d.identity.photoSha256, e.identity.photoSha256)
        assertEquals("TEST_FIXTURE:attempt-E", store.snapshot?.recognitionAttemptId)
        val eGlyph = requireNotNull(prepareNameStableForAttempt(e))
        val eAccepted = e.orchestrator.consumeResultHandoff(
            e.identity,
            e.resultEvent(
                glyphReadiness = eGlyph,
                stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
            ),
        )
        assertTrue("final attempt should commit through the production Consumer: ${eAccepted.rejectionReason}", eAccepted.accepted)
        assertEquals(e.identity.attemptId, store.snapshot?.resultHandoffState?.acceptedEvents?.singleOrNull()?.identity?.attemptId)
        assertFalse(c.orchestrator.consumeResultHandoff(c.identity, c.resultEvent()).accepted)
        assertEquals("TEST_FIXTURE:attempt-E", store.snapshot?.recognitionAttemptId)
        assertEquals(1, store.snapshot?.resultHandoffState?.acceptedEvents?.size)
    }

    @Test
    fun productionOrchestratorCompletesAllFiveResultSubstagesWithOwnerTransfer() {
        val fixture = RecognitionV12TestFixture.create()
        val glyph = requireNotNull(prepareNameStableForAttempt(fixture))
        val startedAt = fixture.clock.get()
        val nameStable = fixture.resultEvent(
            substage = ResultHandoffSubstage.NAME_STABLE,
            eventSequence = 1L,
            timestampMs = startedAt + 3L,
            stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
            glyphReadiness = glyph,
        )
        assertTrue(fixture.orchestrator.consumeResultHandoff(fixture.identity, nameStable).accepted)

        assertTrue(fixture.orchestrator.dispatchSceneEvent(fixture.identity, "TEST_FIXTURE_ENTER_RESIDUE") {
            fixture.controller.beginStepPreview(RecognitionSceneStage.RESIDUE_SETTLE, startedAt + 4L)
            fixture.controller.currentStage == RecognitionSceneStage.RESIDUE_SETTLE
        } == true)
        val stableGlyph = fixture.controller.resultHandoffEndpointStateSnapshot().glyphReadiness
        val photoSettle = fixture.resultEvent(
            substage = ResultHandoffSubstage.PHOTO_SETTLE,
            eventSequence = 2L,
            timestampMs = startedAt + 5L,
            stage = RecognitionSceneStage.RESIDUE_SETTLE,
            glyphReadiness = stableGlyph,
        )
        assertTrue(fixture.orchestrator.consumeResultHandoff(fixture.identity, photoSettle).accepted)
        val handoff = fixture.resultEvent(
            substage = ResultHandoffSubstage.RESULT_SCENE_HANDOFF,
            eventSequence = 3L,
            timestampMs = startedAt + 6L,
            stage = RecognitionSceneStage.RESIDUE_SETTLE,
            glyphReadiness = stableGlyph,
        )
        assertTrue(fixture.orchestrator.consumeResultHandoff(fixture.identity, handoff).accepted)

        val resultSnapshot = requireNotNull(fixture.store.snapshot?.committedResultSnapshot)
        val ownerTransfer = com.yujian.ai.ui.waterlight.core.RecognitionSceneOwnerTransferReceipt(
            receiptId = "TEST_FIXTURE:owner-transfer:${fixture.identity.attemptId}",
            recognitionSessionId = fixture.key.recognitionSessionId,
            attemptId = fixture.key.recognitionAttemptId,
            photoId = fixture.identity.imageId,
            photoIdentityHash = requireNotNull(fixture.identity.photoSha256),
            snapshotId = resultSnapshot.snapshotId,
            snapshotContentHash = resultSnapshot.contentHash,
            handoffAckEventSequence = 3L,
            transferredAtUptimeMs = startedAt + 7L,
        )
        assertTrue(fixture.orchestrator.transferResultSceneOwner(fixture.identity, ownerTransfer))
        assertEquals("RESULT", fixture.store.snapshot?.sceneOwner?.name)

        val infoReceipt = RecognitionResultInfoRenderReceipt(
            identity = fixture.identity,
            resultIdentity = "test_fixture_species",
            geometryVersion = 7L,
            renderedProgress = 1f,
            layoutWidthPx = 360,
            layoutHeightPx = 800,
            contentDrawn = true,
            drawPassSequence = 2L,
        )
        val infoArrival = fixture.resultEvent(
            substage = ResultHandoffSubstage.RESULT_INFO_ARRIVAL,
            eventSequence = 4L,
            timestampMs = startedAt + 8L,
            stage = RecognitionSceneStage.RESIDUE_SETTLE,
            glyphReadiness = stableGlyph,
            resultInfoRenderReceipt = infoReceipt,
        )
        assertTrue(fixture.orchestrator.consumeResultHandoff(fixture.identity, infoArrival).accepted)

        val residueTimestamp = startedAt + 4L + DIAGNOSTIC_STEP_DURATION_MS + 10L
        val residueReceiptAccepted = fixture.orchestrator.dispatchSceneEvent(fixture.identity, "TEST_FIXTURE_RESIDUE_RENDER") {
            fixture.controller.onResidueRenderComplete(
                RecognitionResidueRenderReceipt(
                    identity = fixture.identity,
                    stage = RecognitionSceneStage.RESIDUE_SETTLE,
                    stageProgress = 1f,
                    afterglowAlpha = 0f,
                    residueCanvasSubmitted = true,
                    drawPassSequence = 3L,
                    observedAtUptimeMs = residueTimestamp,
                ),
                fixture.identity,
            )
        } == true
        assertTrue(residueReceiptAccepted)
        val scene = fixture.controller.currentFrame(fixture.identity, residueTimestamp, 7L)
        val waterFrame = WaterLightFrame(
            sessionId = fixture.identity.sessionId,
            photoSha256 = fixture.identity.photoSha256,
            elapsedMs = scene.sceneElapsedMs,
            opticalReferenceElapsedMs = scene.opticalReferenceElapsedMs,
            phase = WaterLightPhase.RESIDUE,
            completion = 1f,
            reducedMotion = false,
            geometryVersion = 7L,
            attemptId = fixture.identity.attemptId,
            imageId = fixture.identity.imageId,
            photoContentVersion = fixture.identity.photoContentVersion,
            eventSequence = scene.eventSequence,
            sceneFrameOverride = scene,
            photoIdentity = fixture.identity.photoIdentity,
        )
        val settleGeometry = requireNotNull(WaterLightPathGeometryFactory.between(
            WaterLightPathPoint(120f, 180f),
            WaterLightPathPoint(220f, 260f),
            seed = fixture.identity.attemptId.hashCode(),
        ))
        val settleEvent = requireNotNull(WaterLightEnergy.at(
            frame = waterFrame,
            trustedMask = false,
            successfulRevealAllowed = true,
            pathGeometry = settleGeometry,
            orbOnlyRevealAllowed = true,
        ))
        val settleAccepted = fixture.orchestrator.dispatchSceneEvent(fixture.identity, "TEST_FIXTURE_RESULT_SETTLE") {
            fixture.controller.recordEnergyEventWithReason(scene, settleEvent).accepted
        } == true
        assertTrue(
            "Result settle event should satisfy the production scene controller; " +
                "rejected=${fixture.controller.lastRejectedEnergyEvent?.reason} " +
                "progress=${fixture.controller.lastRejectedEnergyEvent?.stageProgress} " +
                "eventSequence=${settleEvent.eventSequence} controller=${fixture.controller.gateSnapshot(residueTimestamp)["eventSequence"]}",
            settleAccepted,
        )
        fixture.clock.set(residueTimestamp)

        val stableReceipt = RecognitionResultStableRenderReceipt(
            identity = fixture.identity,
            resultIdentity = "test_fixture_species",
            geometryVersion = 7L,
            completedPrerequisites = ResultHandoffSubstage.entries.dropLast(1).toSet(),
            photoProgress = 1f,
            resultInfoProgress = 1f,
            opticalResidueComplete = true,
            layoutWidthPx = 360,
            layoutHeightPx = 800,
            contentDrawn = true,
            drawPassSequence = 4L,
        )
        val resultStable = fixture.orchestrator.consumeResultHandoff(
            fixture.identity,
            fixture.resultEvent(
                substage = ResultHandoffSubstage.RESULT_SCENE_STABLE,
                eventSequence = 5L,
                timestampMs = residueTimestamp + 1L,
                stage = RecognitionSceneStage.RESIDUE_SETTLE,
                glyphReadiness = stableGlyph,
                resultStableRenderReceipt = stableReceipt,
            ),
        )

        assertTrue("13.5 should commit through the same production Consumer: ${resultStable.rejectionReason}", resultStable.accepted)
        val controllerState = fixture.controller.resultHandoffEndpointStateSnapshot()
        val storeState = fixture.store.resultHandoffEndpointStateSnapshot(fixture.key)
        assertEquals(ResultHandoffSubstage.entries.toSet(), controllerState.completedSubstages)
        assertEquals(controllerState.completedSubstages, storeState.completedSubstages)
        assertEquals(controllerState.acceptedEvents, storeState.acceptedEvents)
        assertTrue(controllerState.resultSceneStable)
        assertTrue(fixture.store.snapshot?.resultHandoffState?.resultSceneStable == true)
        assertEquals(RevealPlaybackStatus.COMPLETED, fixture.store.snapshot?.resultHandoffState?.playbackStatus)
        assertEquals("RESULT", fixture.store.snapshot?.sceneOwner?.name)
    }

    @Test
    fun productionOrchestratorCompletesPhotoToResultStableBusinessFlow() = runBlocking {
        val fixture = RecognitionV12TestFixture.create(
            trustedMask = true,
            speciesName = "Test fish",
            commitResultAtCreate = false,
            resultGeometryReady = false,
            recordClassifierAtCreate = false,
            installTrustedMaskAtCreate = false,
        )
        val gates = RecognitionV12GateHarness(fixture)
        val ledger = WaterLightPathLedger()
        val identity = fixture.identity
        val mask = requireNotNull(fixture.trustedMaskFixture)

        fun waterFrame(atMs: Long): WaterLightFrame {
            fixture.clock.set(atMs)
            val scene = fixture.controller.currentFrame(identity, atMs, geometryVersion = 7L)
            return WaterLightFrame(
                sessionId = identity.sessionId,
                photoSha256 = identity.photoSha256,
                elapsedMs = scene.sceneElapsedMs,
                opticalReferenceElapsedMs = scene.opticalReferenceElapsedMs,
                phase = WaterLightPhase.PROCESSING,
                completion = scene.stageProgress,
                reducedMotion = false,
                geometryVersion = 7L,
                attemptId = identity.attemptId,
                imageId = identity.imageId,
                photoContentVersion = identity.photoContentVersion,
                eventSequence = scene.eventSequence,
                sceneFrameOverride = scene,
                photoIdentity = identity.photoIdentity,
            )
        }

        fun advance(expected: RecognitionSceneStage, atMs: Long) {
            val advanced = fixture.controller.advanceSceneStage(atMs, successfulRevealAllowed = true)
            fixture.clock.set(atMs)
            assertEquals("scene should advance through the Controller after its current stage gates", expected, advanced)
        }

        fun renderedEnergy(event: EnergyEvent, frame: WaterLightFrame, frameSequence: Long) {
            val geometrySegments = event.pathSegments.ifEmpty { listOfNotNull(event.pathGeometry) }
            val receipt = RecognitionEnergyPathRenderReceipt(
                identity = identity,
                eventId = event.eventId,
                stage = event.stage,
                feedback = event.feedback,
                pathId = requireNotNull(event.pathId),
                geometryVersion = event.geometryVersion,
                pathGeometry = event.pathGeometry,
                pathSegments = event.pathSegments,
                pathContentSha256 = event.calculatePathContentSha256(),
                sourceStageProgress = frame.sceneFrame.stageProgress,
                renderedProgress = 1f,
                renderedSegmentCount = geometrySegments.size,
                eglSwapSucceeded = true,
                frameSequence = frameSequence,
                observedAtUptimeMs = frame.sceneFrame.monotonicTimestampMs,
            )
            assertTrue(
                fixture.orchestrator.submitRenderReceipt(identity, "TEST_FIXTURE_${event.feedback}_PATH_RENDER") {
                    fixture.controller.onEnergyPathRenderComplete(event, receipt, identity)
                },
            )
            val accepted = fixture.orchestrator.dispatchSceneEvent(identity, "TEST_FIXTURE_${event.feedback}_ENERGY") {
                fixture.controller.recordEnergyEventWithReason(frame.sceneFrame, event).accepted
            }
            assertEquals("energy event ${event.feedback} should be accepted", true, accepted)
        }

        // PHOTO_FIRST_FRAME and measured geometry are produced through the Controller's actual Gate callbacks.
        assertTrue(gates.arm(RecognitionGateId.PHOTO_FIRST_FRAME))
        assertTrue(fixture.controller.markPhotoFirstFrameCommitted(identity, 2_000L))
        assertTrue(gates.isSatisfied(RecognitionGateId.PHOTO_FIRST_FRAME))
        assertTrue(gates.arm(RecognitionGateId.PROCESSING_GEOMETRY))
        fixture.controller.onPhotoTransformAvailable(
            ready = true,
            currentIdentity = identity,
            geometryVersion = 7L,
            measuredAtUptimeMs = 2_000L,
            submittedAtUptimeMs = 2_000L,
            viewportIdentity = "TEST_FIXTURE_VIEWPORT",
            sourceEventId = "TEST_FIXTURE:PHOTO_TRANSFORM",
        )
        assertTrue(gates.isSatisfied(RecognitionGateId.PROCESSING_GEOMETRY))
        advance(RecognitionSceneStage.ORB_WAKE, 2_000L)

        // Detector → Classifier and Encoder overlap → Decoder admission → trusted Mask terminal.
        val detector = fixture.orchestrator.executeModelBoundary(identity, RecognitionModelBranch.DETECTOR) {
            requireNotNull(fixture.recognitionResult.assessment.primary)
        }
        assertTrue(detector.confidence > 0f)
        assertEquals(RecognitionModelBranchStatus.READY, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.DETECTOR))
        assertNotNull(acceptDetector(fixture, acceptedAtUptimeMs = 2_000L))
        assertEquals(SceneResourceState.READY, fixture.controller.modelGates.detector)
        val branchesEntered = CountDownLatch(2)
        val releaseBranches = CountDownLatch(1)
        suspend fun runBranch(branch: RecognitionModelBranch, output: String): String =
            fixture.orchestrator.executeModelBoundary(identity, branch) {
                branchesEntered.countDown()
                check(releaseBranches.await(5, TimeUnit.SECONDS))
                output
            }
        val classifier = async(Dispatchers.IO) {
            fixture.orchestrator.executeModelBoundary(identity, RecognitionModelBranch.CLASSIFIER) {
                branchesEntered.countDown()
                check(releaseBranches.await(5, TimeUnit.SECONDS))
                fixture.recognitionResult
            }
        }
        val encoder = async(Dispatchers.IO) { runBranch(RecognitionModelBranch.VISION_ENCODER, "TEST_FIXTURE_ENCODER_EMBEDDING") }
        assertTrue("Classifier and Encoder should overlap after Detector validity", branchesEntered.await(5, TimeUnit.SECONDS))
        releaseBranches.countDown()
        val classifierOutput = classifier.await()
        assertEquals(fixture.recognitionResult, classifierOutput)
        assertEquals("TEST_FIXTURE_ENCODER_EMBEDDING", encoder.await())
        assertEquals(RecognitionModelBranchStatus.READY, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.CLASSIFIER))
        assertEquals(RecognitionModelBranchStatus.READY, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.VISION_ENCODER))
        assertEquals(true, fixture.orchestrator.dispatchSceneEvent(identity, "TEST_FIXTURE_CLASSIFIER_RESULT_READY") {
            fixture.controller.onPipelinePhase(RecognitionPhase.RESULT, 2_000L, hasRealFishFocus = true, currentIdentity = identity)
            fixture.controller.modelGates.classifier == SceneResourceState.READY
        })
        assertEquals(true, fixture.orchestrator.dispatchSessionStoreEvent("TEST_FIXTURE_CLASSIFIER_RESULT_COMMIT") {
            fixture.recordClassifierResult()
        })
        val decoderOutput = fixture.orchestrator.executeDecoderBoundary(
            identity,
            decoderAdmissionEvidence(fixture),
        ) { "TEST_FIXTURE_TRUSTED_MASK_DECODER_OUTPUT" }
        assertEquals("TEST_FIXTURE_TRUSTED_MASK_DECODER_OUTPUT", decoderOutput)
        assertEquals(RecognitionModelBranchStatus.READY, fixture.orchestrator.modelBranchStatus(RecognitionModelBranch.DECODER))
        assertTrue(fixture.controller.onMaskProcessingStarted(identity))
        assertTrue(fixture.installTrustedMaskFixture())
        assertTrue(gates.arm(RecognitionGateId.MASK_CONTOUR_PSTAR))
        assertTrue(fixture.controller.onMaskTerminal(
            terminalState = RecognitionMaskTerminalState.READY_TRUSTED,
            contourValid = true,
            contourClosed = true,
            observedAtUptimeMs = 2_000L,
            maskSha256 = mask.maskSha256,
            maskVersion = mask.maskVersion,
            geometryVersion = 7L,
            currentIdentity = identity,
        ))

        // The measured Orb release and perimeter arrival become immutable ledger routes only after render acceptance.
        val anchor = requireNotNull(mask.processingPhoto.processingOrbCenterInWindow)
        assertTrue(fixture.controller.onOrbAnchorAvailable(
            ready = true,
            currentIdentity = identity,
            geometryVersion = 7L,
            centerX = anchor.x,
            centerY = anchor.y,
            radiusPx = 14f,
            viewportIdentity = "TEST_FIXTURE_VIEWPORT",
            measuredAtUptimeMs = 2_000L,
            submittedAtUptimeMs = 2_000L,
            sourceEventId = "TEST_FIXTURE:ORB_ANCHOR",
        ))
        assertTrue(gates.isSatisfied(RecognitionGateId.ORB_ANCHOR))
        advance(RecognitionSceneStage.ORB_RELEASE, 2_350L)
        val releaseGeometry = requireNotNull(WaterLightPathGeometryFactory.between(
            WaterLightPathPoint(anchor.x, anchor.y),
            WaterLightPathPoint(250f, 50f),
            seed = identity.attemptId.hashCode(),
        ))
        var releaseFrame = waterFrame(2_950L)
        assertTrue(ledger.recordRelease(releaseFrame, releaseGeometry))
        fixture.controller.onReleasePathAvailable(true, identity)
        val releaseEvent = requireNotNull(WaterLightEnergy.at(
            frame = releaseFrame,
            trustedMask = false,
            pathGeometry = releaseGeometry,
        ))
        renderedEnergy(releaseEvent, releaseFrame, frameSequence = 1L)
        assertTrue(gates.isSatisfied(RecognitionGateId.RELEASE_RENDER))

        advance(RecognitionSceneStage.PERIMETER_ARRIVAL, 2_950L)
        var arrivalFrame = waterFrame(3_075L)
        val arrivalGeometry = requireNotNull(RecognitionRevealPathGeometry.perimeterArrival(
            transform = mask.transform,
            detectorBox = mask.detectorBox,
            releaseEndpoint = releaseGeometry.end,
            seed = identity.imageId.hashCode(),
        ))
        assertTrue(ledger.recordPerimeterArrivalPath(arrivalFrame, arrivalGeometry))
        val arrivalPath = requireNotNull(ledger.perimeterArrivalPath(arrivalFrame))
        assertTrue(fixture.controller.onPerimeterArrivalPathAvailable(
            pathId = arrivalPath.pathId,
            pathGeometry = arrivalPath.geometry,
            geometryVersion = 7L,
            currentIdentity = identity,
        ))
        val arrivalEvent = requireNotNull(WaterLightEnergy.at(
            frame = arrivalFrame,
            trustedMask = false,
            pathGeometry = arrivalPath.geometry,
            pathIdOverride = arrivalPath.pathId,
        ))
        renderedEnergy(arrivalEvent, arrivalFrame, frameSequence = 2L)
        assertTrue(gates.isSatisfied(RecognitionGateId.PERIMETER_ARRIVAL_RENDER))
        advance(RecognitionSceneStage.PATH_TO_FISH, 3_075L)

        // A real normalized P* contact joins the ledger to the shared Controller/Store path transaction.
        val pathStageFrame = waterFrame(3_075L)
        val fishGeometry = requireNotNull(RecognitionRevealPathGeometry.fishContact(
            transform = mask.transform,
            contactPointNormalizedSource = mask.pStar,
            seed = identity.attemptId.hashCode(),
            taskSplitPoint = arrivalPath.geometry.end,
        ))
        assertTrue(ledger.recordFishPath(
            frame = pathStageFrame,
            geometry = fishGeometry,
            trustedMask = true,
            maskSha256 = mask.maskSha256,
            maskVersion = mask.maskVersion,
            contactPointNormalizedSource = mask.pStar,
        ))
        val maskPathId = requireNotNull(ledger.pathId(pathStageFrame, mask.maskSha256, mask.maskVersion, mask.pStar))
        assertNotNull(
            "the Orchestrator should already own the reveal-decision Gate",
            gates.tracker.snapshot(fixture.clock.get()).gates[RecognitionGateId.REVEAL_DECISION],
        )
        assertTrue(fixture.controller.onFishContactPathAvailable(
            pathId = maskPathId,
            maskSha256 = mask.maskSha256,
            maskVersion = mask.maskVersion,
            geometryVersion = 7L,
            contactPointNormalizedSource = mask.pStar,
            observedAtUptimeMs = 3_075L,
            currentIdentity = identity,
        ))
        assertTrue(gates.isSatisfied(RecognitionGateId.MASK_CONTOUR_PSTAR))
        fixture.controller.onRevealDecision(RecognitionRevealDecisionState.FISH_FOCUS_READY, 3_075L, identity)
        assertTrue(gates.isSatisfied(RecognitionGateId.REVEAL_DECISION))
        val absorbFrame = waterFrame(3_200L)
        val initialAbsorb = requireNotNull(WaterLightEnergy.at(
            frame = absorbFrame,
            trustedMask = true,
            pathGeometry = fishGeometry,
            pathIdOverride = maskPathId,
            pathMaskSha256 = mask.maskSha256,
            pathMaskVersion = mask.maskVersion,
            pathGeometryVersion = 7L,
            pathContactPointNormalizedSource = mask.pStar,
        ))
        assertEquals(true, fixture.orchestrator.dispatchSceneEvent(identity, "TEST_FIXTURE_FISH_PATH_ABSORB") {
            fixture.controller.recordEnergyEventWithReason(absorbFrame.sceneFrame, initialAbsorb).accepted
        })
        assertEquals(true, fixture.controller.gateSnapshot(3_200L)["fishContactPathReady"])
        assertTrue(gates.arm(RecognitionGateId.PATH_BOUND))
        val fishPathSnapshot = requireNotNull(ledger.exportRecognitionFishPathSnapshot(
            frame = waterFrame(3_200L),
            maskSha256 = mask.maskSha256,
            maskVersion = mask.maskVersion,
            contactPointNormalizedSource = mask.pStar,
            modelVersion = "TEST_FIXTURE_SLIMSAM_PAIR",
        ))
        assertTrue(fishPathSnapshot.isValid())
        val bindingIdentity = RecognitionPathBindingIdentity(
            recognitionSessionId = identity.sessionId,
            attemptId = identity.attemptId,
            photoId = identity.imageId,
            photoIdentityHash = requireNotNull(identity.photoSha256),
            pathSnapshotContentHash = fishPathSnapshot.calculateContentSha256(),
            fishPathId = fishPathSnapshot.fishPathId,
            maskSha256 = fishPathSnapshot.maskSha256,
            maskVersion = fishPathSnapshot.maskVersion,
            geometryVersion = fishPathSnapshot.geometryVersion,
        )
        assertTrue(fixture.controller.prepareFishPathSnapshot(fishPathSnapshot, identity))
        assertTrue(fixture.store.prepareFishPathSnapshot(fixture.key, fishPathSnapshot))
        val bindingReceipt = requireNotNull(fixture.orchestrator.commitFishPathBinding(
            identity = identity,
            pathIdentity = bindingIdentity,
            controllerPrepared = true,
            storePrepared = true,
            commitController = { fixture.controller.commitFishPathBinding(it, identity) },
            commitStore = { fixture.store.commitPreparedFishPathSnapshot(fixture.key, it) },
            compensateController = { fixture.controller.abortFishPathBinding(it) },
            abortStore = { receipt -> fixture.store.abortPreparedFishPathSnapshot(fixture.key, receipt?.receiptId) },
        ))
        assertTrue(fixture.orchestrator.satisfyGate(RecognitionGateSatisfaction(
            gateId = RecognitionGateId.PATH_BOUND,
            sourceEventId = "TEST_FIXTURE:CONTROLLER_AND_STORE_PATH_BOUND",
            stageId = RecognitionSceneStage.PATH_TO_FISH.name,
            keyframeId = "KF10",
            geometryVersion = fishPathSnapshot.geometryVersion,
            contentHash = fishPathSnapshot.calculateContentSha256(),
            snapshotId = fishPathSnapshot.fishPathId,
            snapshotContentHash = fishPathSnapshot.calculateContentSha256(),
            eventTimestampUptimeMs = bindingReceipt.committedAtUptimeMs,
        )))
        assertTrue(gates.isSatisfied(RecognitionGateId.PATH_BOUND))
        assertEquals(fishPathSnapshot, fixture.store.snapshot?.fishPathSnapshot)
        assertEquals(RecognitionRevealDecisionState.FISH_FOCUS_READY, fixture.store.snapshot?.revealDecision)
        val resultSnapshotAccepted = fixture.orchestrator.dispatchSessionStoreEvent("TEST_FIXTURE_RESULT_SNAPSHOT_COMMIT") {
            fixture.commitResultSnapshot(3_200L)
        } == true
        val resultStateAtCommit = requireNotNull(fixture.store.snapshot)
        val pathForHandoffDiagnostics = resultStateAtCommit.fishPathSnapshot
        val photoForHandoffDiagnostics = resultStateAtCommit.processingPhoto
        val expectedPathEndpoint = pathForHandoffDiagnostics?.pStarNormalizedSource?.let {
            photoForHandoffDiagnostics?.sourceToViewport?.mapNormalized(it.x, it.y)
        }?.let { WaterLightPathPoint(it.x, it.y) }
        val handoffPathFilterDiagnostic = "pathValid=${pathForHandoffDiagnostics?.isValid()} " +
            "identity=${pathForHandoffDiagnostics?.let { it.sessionId == identity.sessionId && it.attemptId == identity.attemptId && it.imageId == identity.imageId && it.photoSha256 == identity.photoSha256 }} " +
            "contentVersion=${pathForHandoffDiagnostics?.photoContentVersion}/${identity.photoContentVersion} " +
            "photoIdentity=${pathForHandoffDiagnostics?.photoIdentity == identity.photoIdentity} " +
            "mask=${pathForHandoffDiagnostics?.maskSha256 == resultStateAtCommit.subjectGeometry?.maskSha256}/${pathForHandoffDiagnostics?.maskVersion == resultStateAtCommit.subjectGeometry?.maskVersion} " +
            "geometry=${pathForHandoffDiagnostics?.geometryVersion}/${photoForHandoffDiagnostics?.contactPointGeometryVersion} " +
            "endpointExact=${pathForHandoffDiagnostics?.fishPathGeometry?.end == expectedPathEndpoint} " +
            "endpoint=${pathForHandoffDiagnostics?.fishPathGeometry?.end} expected=$expectedPathEndpoint " +
            "pstar=${pathForHandoffDiagnostics?.pStarNormalizedSource}/${photoForHandoffDiagnostics?.contactPointNormalizedSource?.let { WaterLightPathPoint(it.x, it.y) }}"
        assertTrue(
            "Result snapshot transaction failed: decision=${resultStateAtCommit.revealDecision} " +
                "handoff=${resultStateAtCommit.handoff?.eligibility} " +
                "transaction=${resultStateAtCommit.resultHandoffState.transactionStatus} " +
                "snapshotValid=${resultStateAtCommit.committedResultSnapshot?.isValid()} " +
                "navigationRejection=${fixture.store.resultNavigationRejectionReason(fixture.key)} " +
                "trace=${resultStateAtCommit.resultHandoffState.navigationTrace.map { it.status to it.source }} " +
                handoffPathFilterDiagnostic,
            resultSnapshotAccepted,
        )
        assertTrue(RecognitionResultNavigationReadiness.canNavigate(
            classifierReady = fixture.store.snapshot?.prediction?.top1 != null,
            identityCurrent = fixture.orchestrator.currentSceneIdentity() == identity,
            decision = RecognitionRevealDecisionState.FISH_FOCUS_READY,
            fishPathBound = fixture.store.snapshot?.fishPathSnapshot == fishPathSnapshot,
            orbOnlyPathReady = false,
        ))
        val resultSnapshot = requireNotNull(fixture.store.snapshot?.committedResultSnapshot)
        assertTrue(resultSnapshot.isValid())
        assertEquals(RecognitionRevealEligibility.FULL_REVEAL, fixture.store.snapshot?.handoff?.eligibility)
        assertEquals(
            com.yujian.ai.recognition.domain.RecognitionOutcome.FULL_REVEAL,
            resultSnapshot.recognitionOutcome,
        )

        advance(RecognitionSceneStage.CONTOUR_A, 3_200L)
        var contourDrawPass = 0L
        fun drawContour(stage: RecognitionSceneStage, atMs: Long) {
            contourDrawPass++
            val receipt = RecognitionContourRenderReceipt(
                identity = identity,
                stage = stage,
                maskSha256 = mask.maskSha256,
                maskVersion = mask.maskVersion,
                geometryVersion = 7L,
                fishPathId = maskPathId,
                stageProgress = 1f,
                renderedContourProgress = 1f,
                contourStrokeDrawn = true,
                drawPassSequence = contourDrawPass,
                observedAtUptimeMs = atMs,
            )
            assertTrue(fixture.orchestrator.submitRenderReceipt(identity, "TEST_FIXTURE_${stage.name}_CONTOUR") {
                fixture.controller.onContourRenderComplete(receipt, identity)
            })
            val frame = waterFrame(atMs)
            val absorb = requireNotNull(WaterLightEnergy.at(
                frame = frame,
                trustedMask = true,
                pathGeometry = fishGeometry,
                pathIdOverride = maskPathId,
                pathMaskSha256 = mask.maskSha256,
                pathMaskVersion = mask.maskVersion,
                pathGeometryVersion = 7L,
                pathContactPointNormalizedSource = mask.pStar,
            ))
            assertEquals(true, fixture.orchestrator.dispatchSceneEvent(identity, "TEST_FIXTURE_${stage.name}_ABSORB") {
                fixture.controller.recordEnergyEventWithReason(frame.sceneFrame, absorb).accepted
            })
        }
        drawContour(RecognitionSceneStage.CONTOUR_A, 3_650L)
        advance(RecognitionSceneStage.CONTOUR_B, 3_650L)
        drawContour(RecognitionSceneStage.CONTOUR_B, 4_100L)
        advance(RecognitionSceneStage.CONTOUR_C, 4_100L)
        drawContour(RecognitionSceneStage.CONTOUR_C, 4_550L)
        advance(RecognitionSceneStage.FISH_GOLD_PEAK, 4_550L)
        val goldReceipt = RecognitionFishGoldRenderReceipt(
            identity = identity,
            stage = RecognitionSceneStage.FISH_GOLD_PEAK,
            maskSha256 = mask.maskSha256,
            maskVersion = mask.maskVersion,
            geometryVersion = 7L,
            fishPathId = maskPathId,
            renderedProgress = 1f,
            contourDrawn = true,
            goldCoreDrawn = true,
            softGlowDrawn = true,
            outerHaloDrawn = true,
            glintDrawn = true,
            drawPassSequence = 1L,
            observedAtUptimeMs = 5_550L,
        )
        fixture.clock.set(5_550L)
        assertTrue(fixture.orchestrator.submitRenderReceipt(identity, "TEST_FIXTURE_FISH_GOLD") {
            fixture.controller.onFishGoldRenderComplete(goldReceipt, identity)
        })
        assertTrue(gates.isSatisfied(RecognitionGateId.FISH_GOLD_RENDER))
        advance(RecognitionSceneStage.ORB_RETURN, 5_550L)

        // Result Host owns only its measured geometry; RETURN reuses the exact three-segment Processing ledger path.
        assertTrue(gates.arm(RecognitionGateId.RESULT_HOST_GEOMETRY))
        fixture.controller.setResultGeometryState(
            state = SceneGeometryState.READY,
            nowMs = 5_550L,
            currentIdentity = identity,
            geometryVersions = setOf(7L),
        )
        assertTrue(gates.isSatisfied(RecognitionGateId.RESULT_HOST_GEOMETRY))
        assertTrue(RecognitionResultGeometryReadiness.isReady(true, true, true, true, true))
        val species = requireNotNull(fixture.recognitionResult.prediction?.top1)
        assertTrue(gates.arm(RecognitionGateId.GLYPH_PATH))
        // Robolectric has no font outlines; model the Android text-path producer's vector output
        // with one deterministic closed contour per non-space character for this JVM integration.
        val glyphPath = Path().apply {
            var left = 0f
            species.speciesName.forEach { character ->
                if (!character.isWhitespace()) addRect(left, 0f, left + 18f, 36f, Path.Direction.CW)
                left += if (character.isWhitespace()) 12f else 22f
            }
        }
        assertFalse("the test Glyph producer must emit vector geometry", glyphPath.isEmpty)
        val glyphDescriptor = requireNotNull(RecognitionGlyphPathInspector.inspect(
            identity = identity,
            speciesKey = species.speciesKey,
            speciesName = species.speciesName,
            path = glyphPath,
            fullTextRangeStart = 0,
            fullTextRangeEnd = species.speciesName.length,
            builtCharacterCount = species.speciesName.codePointCount(0, species.speciesName.length),
        ))
        val glyphPathReadiness = RecognitionGlyphReadiness(
            speciesResultReady = true,
            glyphPathReady = true,
            descriptor = glyphDescriptor,
        )
        fixture.controller.onGlyphPathReady(glyphPathReadiness, 5_550L, identity)
        assertTrue(gates.isSatisfied(RecognitionGateId.GLYPH_PATH))
        val returnReceipt = RecognitionOrbReturnRenderReceipt(
            identity = identity,
            stage = RecognitionSceneStage.ORB_RETURN,
            pathId = fishPathSnapshot.returnPathId,
            maskSha256 = fishPathSnapshot.maskSha256,
            maskVersion = fishPathSnapshot.maskVersion,
            pathGeometryVersion = fishPathSnapshot.geometryVersion,
            resultGeometryVersion = 7L,
            pathGeometry = null,
            pathSegments = fishPathSnapshot.returnPathSegments,
            renderedSegmentCount = fishPathSnapshot.returnPathSegments.size,
            renderedProgress = 1f,
            renderedPathLength = 500f,
            pathCanvasSubmitted = true,
            drawPassSequence = 1L,
            observedAtUptimeMs = 5_550L,
        )
        assertTrue(fixture.orchestrator.submitRenderReceipt(identity, "TEST_FIXTURE_ORB_RETURN") {
            fixture.controller.onOrbReturnRenderComplete(returnReceipt, identity)
        })
        assertTrue(gates.isSatisfied(RecognitionGateId.RETURN_RENDER))
        val returnFrame = waterFrame(5_900L)
        val returnEvent = requireNotNull(WaterLightEnergy.at(
            frame = returnFrame,
            trustedMask = true,
            successfulRevealAllowed = true,
            pathSegments = fishPathSnapshot.returnPathSegments,
            pathIdOverride = fishPathSnapshot.returnPathId,
            pathMaskSha256 = fishPathSnapshot.maskSha256,
            pathMaskVersion = fishPathSnapshot.maskVersion,
            pathGeometryVersion = fishPathSnapshot.geometryVersion,
            pathContactPointNormalizedSource = fishPathSnapshot.pStarNormalizedSource,
        ))
        assertTrue(RecognitionReturnEventSubmissionReadiness.isReady(
            feedback = returnEvent.feedback,
            level = returnEvent.level,
            hasResultSceneFrame = true,
            returnCanvasReceiptAccepted = fixture.controller.orbReturnRenderReceiptReady(),
            returnEnergyEventAlreadyAccepted = false,
        ))
        assertEquals(true, fixture.orchestrator.dispatchSceneEvent(identity, "TEST_FIXTURE_RETURN_ENERGY") {
            fixture.controller.recordEnergyEventWithReason(returnFrame.sceneFrame, returnEvent).accepted
        })
        advance(RecognitionSceneStage.ORB_TO_NAME, 5_900L)
        val dissolveReceipt = RecognitionOrbCoreDissolveReceipt(
            identity = identity,
            stage = RecognitionSceneStage.ORB_TO_NAME,
            horizontalStretchProgress = 1f,
            coreAlpha = 0f,
            drawPassSequence = 1L,
            observedAtUptimeMs = 5_900L,
        )
        assertTrue(fixture.orchestrator.submitRenderReceipt(identity, "TEST_FIXTURE_ORB_TO_GLYPH") {
            fixture.controller.onOrbCoreDissolveRendered(dissolveReceipt)
        })
        assertTrue(gates.isSatisfied(RecognitionGateId.ORB_TO_GLYPH_RENDER))
        val translateFrame = waterFrame(6_750L)
        val translatePath = requireNotNull(WaterLightPathGeometryFactory.between(
            WaterLightPathPoint(250f, 50f), WaterLightPathPoint(260f, 150f), identity.attemptId.hashCode(),
        ))
        val translateEvent = requireNotNull(WaterLightEnergy.at(
            frame = translateFrame,
            trustedMask = true,
            successfulRevealAllowed = true,
            pathGeometry = translatePath,
        ))
        assertEquals(true, fixture.orchestrator.dispatchSceneEvent(identity, "TEST_FIXTURE_GLYPH_TRANSLATE") {
            fixture.controller.recordEnergyEventWithReason(translateFrame.sceneFrame, translateEvent).accepted
        })
        advance(RecognitionSceneStage.SPECIES_NAME_REVEAL, 6_750L)

        val glyphDraw = RecognitionGlyphDrawReceipt(
            identity = identity,
            speciesKey = species.speciesKey,
            speciesName = species.speciesName,
            pathId = glyphDescriptor.pathId,
            geometryVersion = glyphDescriptor.geometryVersion,
            renderedProgress = 1f,
            fillPathDrawn = true,
            contourPathDrawn = true,
            drawPassSequence = 1L,
            snapshotId = resultSnapshot.snapshotId,
            snapshotContentHash = resultSnapshot.contentHash,
        )
        val glyphPresented = RecognitionFramePresentedReceipt(
            identity = identity,
            snapshotId = resultSnapshot.snapshotId,
            snapshotContentHash = resultSnapshot.contentHash,
            renderer = "COMPOSE_TEXT_GLYPH",
            stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
            checkpointId = "KF18",
            frameSequence = 1L,
            geometryVersion = glyphDescriptor.geometryVersion,
            drawPassSequence = 1L,
            presentFenceSignalTimeNanos = 1_000_000L,
            observedAtUptimeMs = 7_550L,
        )
        val glyphRendered = glyphPathReadiness.copy(
            glyphRevealRendered = true,
            renderReceipt = glyphDraw,
            framePresentedReceipt = glyphPresented,
        )
        fixture.clock.set(7_550L)
        assertTrue(fixture.orchestrator.submitRenderReceipt(identity, "TEST_FIXTURE_GLYPH_PRESENTED") {
            fixture.controller.onGlyphRevealRendered(glyphRendered, identity)
        })
        assertTrue(fixture.store.claimPlayback(fixture.key))
        assertTrue(fixture.store.startPlayback(fixture.key))
        assertTrue(fixture.store.updatePlaybackProgress(fixture.key, RecognitionSceneStage.SPECIES_NAME_REVEAL, 1f))
        val revealFrame = waterFrame(7_550L)
        val glyphInkPath = requireNotNull(WaterLightPathGeometryFactory.between(
            WaterLightPathPoint(260f, 150f), WaterLightPathPoint(310f, 185f), species.speciesKey.hashCode(),
        ))
        val revealEvent = requireNotNull(WaterLightEnergy.at(
            frame = revealFrame,
            trustedMask = true,
            successfulRevealAllowed = true,
            pathGeometry = glyphInkPath,
        ))
        assertEquals(true, fixture.orchestrator.dispatchSceneEvent(identity, "TEST_FIXTURE_GLYPH_REVEAL") {
            fixture.controller.recordEnergyEventWithReason(revealFrame.sceneFrame, revealEvent).accepted
        })
        val nameStableGlyph = fixture.controller.resultHandoffEndpointStateSnapshot().glyphReadiness.copy(nameStable = true)
        val nameStable = fixture.resultEvent(
            substage = ResultHandoffSubstage.NAME_STABLE,
            eventSequence = 1L,
            timestampMs = 7_551L,
            stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
            maskSha256 = fishPathSnapshot.maskSha256,
            maskVersion = fishPathSnapshot.maskVersion,
            pathId = fishPathSnapshot.returnPathId,
            pathGeometryVersion = fishPathSnapshot.geometryVersion,
            pStarNormalizedSource = fishPathSnapshot.pStarNormalizedSource,
            pathSegments = fishPathSnapshot.returnPathSegments,
            glyphReadiness = nameStableGlyph,
        ).copy(resultIdentity = species.speciesKey)
        fixture.clock.set(7_551L)
        val nameReceipt = fixture.orchestrator.consumeResultHandoff(identity, nameStable)
        assertTrue("13.1 name stability should commit through the production Consumer: ${nameReceipt.rejectionReason}", nameReceipt.accepted)
        assertTrue(gates.isSatisfied(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE))
        assertEquals("accepted receipts leave no retryable gate outbox entries", 0, fixture.orchestrator.retryCommittedGateOutbox(identity))
        advance(RecognitionSceneStage.RESIDUE_SETTLE, 7_551L)

        val residueRender = RecognitionResidueRenderReceipt(
            identity = identity,
            stage = RecognitionSceneStage.RESIDUE_SETTLE,
            stageProgress = 1f,
            afterglowAlpha = 0f,
            residueCanvasSubmitted = true,
            drawPassSequence = 2L,
            observedAtUptimeMs = 8_001L,
        )
        fixture.clock.set(8_001L)
        assertTrue(fixture.orchestrator.submitRenderReceipt(identity, "TEST_FIXTURE_RESIDUE_RENDER") {
            fixture.controller.onResidueRenderComplete(residueRender, identity)
        })
        assertTrue(gates.isSatisfied(RecognitionGateId.RESIDUE_SETTLE_RENDER))
        val settleFrame = waterFrame(8_001L)
        val settlePath = requireNotNull(WaterLightPathGeometryFactory.between(
            WaterLightPathPoint(310f, 185f), WaterLightPathPoint(360f, 220f), identity.imageId.hashCode(),
        ))
        val settleEvent = requireNotNull(WaterLightEnergy.at(
            frame = settleFrame,
            trustedMask = true,
            successfulRevealAllowed = true,
            pathGeometry = settlePath,
        ))
        assertEquals(true, fixture.orchestrator.dispatchSceneEvent(identity, "TEST_FIXTURE_RESIDUE_ENERGY") {
            fixture.controller.recordEnergyEventWithReason(settleFrame.sceneFrame, settleEvent).accepted
        })
        assertTrue(fixture.store.updatePlaybackProgress(fixture.key, RecognitionSceneStage.RESIDUE_SETTLE, 1f))
        val stableGlyph = fixture.controller.resultHandoffEndpointStateSnapshot().glyphReadiness

        // Result contract 13.2 → 13.3 → dual-owner transfer → 13.4 → 13.5.
        assertTrue(gates.arm(RecognitionGateId.PHOTO_SETTLE))
        fixture.clock.set(8_002L)
        val photoSettle = fixture.resultEvent(
            substage = ResultHandoffSubstage.PHOTO_SETTLE,
            eventSequence = 2L,
            timestampMs = 8_002L,
            stage = RecognitionSceneStage.RESIDUE_SETTLE,
            maskSha256 = fishPathSnapshot.maskSha256,
            maskVersion = fishPathSnapshot.maskVersion,
            pathId = fishPathSnapshot.returnPathId,
            pathGeometryVersion = fishPathSnapshot.geometryVersion,
            pStarNormalizedSource = fishPathSnapshot.pStarNormalizedSource,
            pathSegments = fishPathSnapshot.returnPathSegments,
            glyphReadiness = stableGlyph,
        ).copy(resultIdentity = species.speciesKey)
        assertTrue(fixture.orchestrator.consumeResultHandoff(identity, photoSettle).accepted)
        assertTrue(gates.isSatisfied(RecognitionGateId.PHOTO_SETTLE))
        assertTrue(gates.arm(RecognitionGateId.HANDOFF_ACK))
        fixture.clock.set(8_003L)
        val handoff = fixture.resultEvent(
            substage = ResultHandoffSubstage.RESULT_SCENE_HANDOFF,
            eventSequence = 3L,
            timestampMs = 8_003L,
            stage = RecognitionSceneStage.RESIDUE_SETTLE,
            maskSha256 = fishPathSnapshot.maskSha256,
            maskVersion = fishPathSnapshot.maskVersion,
            pathId = fishPathSnapshot.returnPathId,
            pathGeometryVersion = fishPathSnapshot.geometryVersion,
            pStarNormalizedSource = fishPathSnapshot.pStarNormalizedSource,
            pathSegments = fishPathSnapshot.returnPathSegments,
            glyphReadiness = stableGlyph,
        ).copy(resultIdentity = species.speciesKey)
        assertTrue(fixture.orchestrator.consumeResultHandoff(identity, handoff).accepted)
        assertTrue(gates.isSatisfied(RecognitionGateId.HANDOFF_ACK))
        assertTrue(gates.arm(RecognitionGateId.SCENE_OWNER_TRANSFER))
        val ownerTransfer = RecognitionSceneOwnerTransferReceipt(
            receiptId = "TEST_FIXTURE:owner-transfer:${identity.attemptId}",
            recognitionSessionId = identity.sessionId,
            attemptId = identity.attemptId,
            photoId = identity.imageId,
            photoIdentityHash = requireNotNull(identity.photoSha256),
            snapshotId = resultSnapshot.snapshotId,
            snapshotContentHash = resultSnapshot.contentHash,
            handoffAckEventSequence = 3L,
            transferredAtUptimeMs = 8_004L,
        )
        assertTrue(fixture.orchestrator.transferResultSceneOwner(identity, ownerTransfer))
        assertTrue(fixture.orchestrator.satisfyGate(RecognitionGateSatisfaction(
            gateId = RecognitionGateId.SCENE_OWNER_TRANSFER,
            sourceEventId = ownerTransfer.receiptId,
            stageId = RecognitionSceneStage.RESIDUE_SETTLE.name,
            keyframeId = "KF22",
            contentHash = resultSnapshot.contentHash,
            snapshotId = resultSnapshot.snapshotId,
            snapshotContentHash = resultSnapshot.contentHash,
            eventTimestampUptimeMs = ownerTransfer.transferredAtUptimeMs,
        )))
        assertTrue(gates.isSatisfied(RecognitionGateId.SCENE_OWNER_TRANSFER))
        assertEquals("RESULT", fixture.store.snapshot?.sceneOwner?.name)

        assertTrue(gates.arm(RecognitionGateId.RESULT_INFO_ARRIVAL))
        val infoReceipt = RecognitionResultInfoRenderReceipt(
            identity = identity,
            resultIdentity = species.speciesKey,
            geometryVersion = 7L,
            renderedProgress = 1f,
            layoutWidthPx = 360,
            layoutHeightPx = 800,
            contentDrawn = true,
            drawPassSequence = 2L,
        )
        fixture.clock.set(8_005L)
        val infoArrival = fixture.resultEvent(
            substage = ResultHandoffSubstage.RESULT_INFO_ARRIVAL,
            eventSequence = 4L,
            timestampMs = 8_005L,
            stage = RecognitionSceneStage.RESIDUE_SETTLE,
            maskSha256 = fishPathSnapshot.maskSha256,
            maskVersion = fishPathSnapshot.maskVersion,
            pathId = fishPathSnapshot.returnPathId,
            pathGeometryVersion = fishPathSnapshot.geometryVersion,
            pStarNormalizedSource = fishPathSnapshot.pStarNormalizedSource,
            pathSegments = fishPathSnapshot.returnPathSegments,
            glyphReadiness = stableGlyph,
            resultInfoRenderReceipt = infoReceipt,
        ).copy(resultIdentity = species.speciesKey)
        assertTrue(fixture.orchestrator.consumeResultHandoff(identity, infoArrival).accepted)
        assertTrue(gates.isSatisfied(RecognitionGateId.RESULT_INFO_ARRIVAL))
        assertTrue(gates.arm(RecognitionGateId.RESULT_SCENE_STABLE))
        val stableReceipt = RecognitionResultStableRenderReceipt(
            identity = identity,
            resultIdentity = species.speciesKey,
            geometryVersion = 7L,
            completedPrerequisites = ResultHandoffSubstage.entries.dropLast(1).toSet(),
            photoProgress = 1f,
            resultInfoProgress = 1f,
            opticalResidueComplete = true,
            layoutWidthPx = 360,
            layoutHeightPx = 800,
            contentDrawn = true,
            drawPassSequence = 3L,
        )
        fixture.clock.set(8_006L)
        val resultStable = fixture.orchestrator.consumeResultHandoff(
            identity,
            fixture.resultEvent(
                substage = ResultHandoffSubstage.RESULT_SCENE_STABLE,
                eventSequence = 5L,
                timestampMs = 8_006L,
                stage = RecognitionSceneStage.RESIDUE_SETTLE,
                maskSha256 = fishPathSnapshot.maskSha256,
                maskVersion = fishPathSnapshot.maskVersion,
                pathId = fishPathSnapshot.returnPathId,
                pathGeometryVersion = fishPathSnapshot.geometryVersion,
                pStarNormalizedSource = fishPathSnapshot.pStarNormalizedSource,
                pathSegments = fishPathSnapshot.returnPathSegments,
                glyphReadiness = stableGlyph,
                resultStableRenderReceipt = stableReceipt,
            ).copy(resultIdentity = species.speciesKey),
        )
        assertTrue("13.5 stable receipt should commit through the production Consumer: ${resultStable.rejectionReason}", resultStable.accepted)
        assertTrue(gates.isSatisfied(RecognitionGateId.RESULT_SCENE_STABLE))
        assertEquals(RecognitionSceneStage.RESIDUE_SETTLE, fixture.controller.currentStage)

        val expectedSubstages = ResultHandoffSubstage.entries.toSet()
        val controllerResult = fixture.controller.resultHandoffEndpointStateSnapshot()
        val storeResult = fixture.store.resultHandoffEndpointStateSnapshot(fixture.key)
        assertEquals(expectedSubstages, controllerResult.completedSubstages)
        assertEquals(controllerResult.completedSubstages, storeResult.completedSubstages)
        assertEquals(controllerResult.acceptedEvents, storeResult.acceptedEvents)
        assertTrue(controllerResult.resultSceneStable)
        assertTrue(fixture.store.snapshot?.resultHandoffState?.resultSceneStable == true)
        assertEquals(RevealPlaybackStatus.COMPLETED, fixture.store.snapshot?.resultHandoffState?.playbackStatus)
        assertEquals("RESULT", fixture.store.snapshot?.sceneOwner?.name)
        assertEquals(identity.attemptId, fixture.store.snapshot?.committedResultSnapshot?.attemptId)
        assertEquals(fishPathSnapshot.calculateContentSha256(), fixture.store.snapshot?.fishPathSnapshot?.calculateContentSha256())
        assertTrue(listOf(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            RecognitionGateId.PROCESSING_GEOMETRY,
            RecognitionGateId.ORB_ANCHOR,
            RecognitionGateId.RELEASE_RENDER,
            RecognitionGateId.PERIMETER_ARRIVAL_RENDER,
            RecognitionGateId.MASK_CONTOUR_PSTAR,
            RecognitionGateId.REVEAL_DECISION,
            RecognitionGateId.PATH_BOUND,
            RecognitionGateId.CONTOUR_RENDER,
            RecognitionGateId.FISH_GOLD_RENDER,
            RecognitionGateId.RETURN_RENDER,
            RecognitionGateId.RESULT_HOST_GEOMETRY,
            RecognitionGateId.GLYPH_PATH,
            RecognitionGateId.ORB_TO_GLYPH_RENDER,
            RecognitionGateId.GLYPH_REVEAL_NAME_STABLE,
            RecognitionGateId.RESIDUE_SETTLE_RENDER,
            RecognitionGateId.PHOTO_SETTLE,
            RecognitionGateId.HANDOFF_ACK,
            RecognitionGateId.SCENE_OWNER_TRANSFER,
            RecognitionGateId.RESULT_INFO_ARRIVAL,
            RecognitionGateId.RESULT_SCENE_STABLE,
        ).all(gates::isSatisfied))
    }

    @Test
    fun decoderBoundaryRejectsAResultAfterTheSharedAttemptDeadline() {
        val fixture = RecognitionV12TestFixture.create(
            now = 2_000L,
            attemptDeadline = RecognitionAttemptDeadline(startedAtUptimeMs = 0L, timeoutMs = 1_000L),
        )
        assertDetectorReady(fixture)
        val error = runCatching {
            runBlocking {
                fixture.orchestrator.executeDecoderBoundary(
                    fixture.identity,
                    decoderAdmissionEvidence(fixture),
                ) {
                    "TEST_FIXTURE_LATE_DECODER"
                }
            }
        }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error is StaleRecognitionAttemptException)
        assertTrue(error?.message.orEmpty().contains("ATTEMPT_DEADLINE_EXPIRED"))
    }

    private fun decoderAdmissionEvidence(
        fixture: RecognitionV12TestFixture,
        identity: com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity = fixture.identity,
    ): RecognitionDecoderAdmissionEvidence {
        val prediction = requireNotNull(fixture.recognitionResult.prediction)
        val classifierReceipt = requireNotNull(prediction.classifierOutputReceipt)
        val classifierModel = classifierReceipt.modelIdentity
        val encoderSha = "a".repeat(64)
        return RecognitionDecoderAdmissionEvidence(
            classifier = RecognitionModelOutputEvidence(
                identity = identity,
                modelId = classifierModel.modelId,
                modelSha256 = classifierModel.runtimeVerifiedModelSha256,
                outputContentSha256 = classifierReceipt.contentHash,
                ready = prediction.top1.speciesKey.isNotBlank(),
            ),
            embedding = RecognitionModelOutputEvidence(
                identity = identity,
                modelId = "TEST_FIXTURE:SLIMSAM_VISION_ENCODER",
                modelSha256 = encoderSha,
                outputContentSha256 = sha256("TEST_FIXTURE:embedding:${identity.photoSha256}"),
                ready = true,
            ),
            prompt = RecognitionDecoderPromptEvidence(
                identity = identity,
                promptContentSha256 = sha256("TEST_FIXTURE:prompt:${identity.attemptId}:${identity.imageId}"),
                pointCount = 4,
            ),
            decoderSession = RecognitionDecoderSessionEvidence(
                modelId = "TEST_FIXTURE:SLIMSAM_MASK_DECODER",
                modelSha256 = "b".repeat(64),
                ready = true,
            ),
        )
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Test
    fun n01OrbAnchorMeasurementBeforeGateArmCannotSatisfyGate() {
        val tracker = RecognitionGateDeadlineTracker("test-attempt")
        val identity = RecognitionGateIdentity("test-attempt")
        val spec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.PHOTO_FIRST_FRAME)
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 100L, identity)
        val receipt = RecognitionGateReceipt(
            receiptId = "TEST_FIXTURE:N01:early-measurement",
            receiptType = "PRODUCTION_SUCCESS",
            gateId = RecognitionGateId.PHOTO_FIRST_FRAME,
            producerId = spec.producerId,
            producerVersion = spec.producerVersion,
            recognitionSessionId = "test-session",
            attemptId = "test-attempt",
            photoId = "test-photo",
            photoIdentityHash = "a".repeat(64),
            sourceEventId = "TEST_FIXTURE:MEASURED_BEFORE_GATE",
            eventSequence = 2L,
            stageId = "PHOTO_STABLE",
            monotonicTimestampMs = 105L,
            resultStatus = "ACCEPTED",
            measuredAtMonotonicMs = 99L,
            acceptedAtMonotonicMs = 105L,
            gateStartedAtMonotonicMs = 100L,
        )
        assertFalse(tracker.acceptReceipt(receipt, 105L))
        assertFalse(tracker.isSatisfied(RecognitionGateId.PHOTO_FIRST_FRAME))
        assertConsumerRejected(RecognitionV12TestFixture.create())
    }

    @Test
    fun n02ClassifierSuccessWithUntrustedMaskDoesNotBecomeFullReveal() {
        val decision = RecognitionRevealDecisionGate.decide(
            classifier = RecognitionClassifierTaskState.READY,
            subject = SubjectStatus.READY,
            maskTrusted = false,
            contourValid = false,
            contourClosed = false,
            highConfidenceResult = true,
        )
        assertFalse(decision == RecognitionRevealDecisionState.FISH_FOCUS_READY)
        assertConsumerRejected(RecognitionV12TestFixture.create())
    }

    @Test
    fun n03ExpiredDecoderAttemptCannotPublishAResultHandoff() {
        val fixture = RecognitionV12TestFixture.create(
            attemptDeadline = RecognitionAttemptDeadline(startedAtUptimeMs = 0L, timeoutMs = 1_000L),
        )
        val receipt = fixture.orchestrator.consumeResultHandoff(fixture.identity, fixture.resultEvent())
        assertFalse(receipt.accepted)
        assertEquals("ATTEMPT_DEADLINE_EXPIRED", receipt.rejectionReason)
        assertResultBusinessStateUnchanged(fixture)
    }

    @Test
    fun n04FishPathPrepareFailureLeavesNoPartialResultBinding() {
        val fixture = RecognitionV12TestFixture.create()
        val identity = pathBindingIdentity(fixture)
        val result = fixture.orchestrator.commitFishPathBinding(
            fixture.identity, identity,
            controllerPrepared = false,
            storePrepared = true,
            commitController = { true },
            commitStore = { true },
            compensateController = {},
            abortStore = {},
        )
        assertEquals(null, result)
        assertConsumerRejected(fixture)
    }

    @Test
    fun n05SecondFishPathEndpointFailureCompensatesTheFirstEndpoint() {
        val fixture = RecognitionV12TestFixture.create()
        var compensated = false
        var storeAborted = false
        val result = fixture.orchestrator.commitFishPathBinding(
            fixture.identity, pathBindingIdentity(fixture),
            controllerPrepared = true,
            storePrepared = true,
            commitController = { true },
            commitStore = { false },
            compensateController = { compensated = true },
            abortStore = { storeAborted = true },
        )
        assertEquals(null, result)
        assertTrue(compensated)
        assertTrue(storeAborted)
        assertConsumerRejected(fixture)
    }

    @Test
    fun n06MissingContourReceiptCannotAuthorizeContourStage() {
        val fixture = RecognitionV12TestFixture.create()
        val receipt = RecognitionContourRenderReceipt(
            identity = fixture.identity,
            stage = RecognitionSceneStage.CONTOUR_A,
            maskSha256 = "a".repeat(64),
            maskVersion = 1L,
            geometryVersion = 7L,
            fishPathId = "TEST_FIXTURE:path",
            stageProgress = 1f,
            renderedContourProgress = 0f,
            contourStrokeDrawn = false,
            drawPassSequence = 1L,
            observedAtUptimeMs = fixture.clock.get(),
        )
        assertFalse(RecognitionContourRenderContract.isComplete(receipt))
        assertConsumerRejected(fixture)
    }

    @Test
    fun n07GeometryChangeAt999MsInvalidatesTheFishGoldReceipt() {
        val fixture = RecognitionV12TestFixture.create()
        val receipt = RecognitionFishGoldRenderReceipt(
            identity = fixture.identity,
            stage = RecognitionSceneStage.FISH_GOLD_PEAK,
            maskSha256 = "a".repeat(64),
            maskVersion = 1L,
            geometryVersion = 8L,
            fishPathId = "TEST_FIXTURE:path",
            renderedProgress = 1f,
            contourDrawn = true,
            goldCoreDrawn = true,
            softGlowDrawn = true,
            outerHaloDrawn = true,
            glintDrawn = true,
            drawPassSequence = 2L,
            observedAtUptimeMs = fixture.clock.get() + 999L,
        )
        assertFalse(RecognitionFishGoldRenderContract.isComplete(
            fixture.identity, "a".repeat(64), 1L, 7L, "TEST_FIXTURE:path", receipt,
        ))
        assertConsumerRejected(fixture)
    }

    @Test
    fun n16ChangedGeometryVersionIsRejectedByTheProductionResultConsumer() {
        val fixture = RecognitionV12TestFixture.create()
        val stableGlyph = requireNotNull(prepareNameStableForAttempt(fixture))
        fixture.clock.set(fixture.clock.get() + 3L)

        val receipt = fixture.orchestrator.consumeResultHandoff(
            fixture.identity,
            fixture.resultEvent(
                geometryVersion = 8L,
                stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
                timestampMs = fixture.clock.get() + 1L,
                glyphReadiness = stableGlyph,
            ),
        )

        assertFalse(receipt.accepted)
        assertEquals("CONTROLLER_PREPARE_REJECTED", receipt.rejectionReason)
        assertTrue(fixture.controller.resultGeometryVersionsSnapshot().contains(7L))
        assertFalse(fixture.controller.resultGeometryVersionsSnapshot().contains(8L))
        assertResultBusinessStateUnchanged(fixture)
    }

    @Test
    fun n08GlyphPathOrDrawReceiptMissingCannotStabilizeName() {
        val fixture = RecognitionV12TestFixture.create()
        assertFalse(RecognitionGlyphReadinessContract.isNameStableClaim(
            fixture.identity, "test_fixture_species", "测试鱼", RecognitionGlyphReadiness(),
        ))
        assertConsumerRejected(fixture)
    }

    @Test
    fun n09OrbReturnReceiptForAnotherPathIsRejected() {
        val fixture = RecognitionV12TestFixture.create()
        val receipt = RecognitionOrbReturnRenderReceipt(
            identity = fixture.identity,
            stage = RecognitionSceneStage.ORB_RETURN,
            pathId = "TEST_FIXTURE:wrong-path",
            maskSha256 = "a".repeat(64),
            maskVersion = 1L,
            pathGeometryVersion = 7L,
            resultGeometryVersion = 7L,
            pathGeometry = null,
            pathSegments = emptyList(),
            renderedSegmentCount = 0,
            renderedProgress = 1f,
            renderedPathLength = 10f,
            pathCanvasSubmitted = true,
            drawPassSequence = 1L,
            observedAtUptimeMs = fixture.clock.get(),
        )
        assertFalse(RecognitionOrbReturnRenderContract.isComplete(
            fixture.identity, null, 7L, receipt,
        ))
        assertConsumerRejected(fixture)
    }

    @Test
    fun n10MissingResultGeometryRejectsHandoff() {
        val fixture = RecognitionV12TestFixture.create()
        fixture.controller.setResultGeometryState(
            state = SceneGeometryState.INVALID,
            nowMs = fixture.clock.get() + 1L,
            currentIdentity = fixture.identity,
        )
        val receipt = fixture.orchestrator.consumeResultHandoff(
            fixture.identity,
            fixture.resultEvent(geometryVersion = 0L),
        )
        assertFalse(receipt.accepted)
        assertNotNull(receipt.rejectionReason)
        assertResultBusinessStateUnchanged(fixture)
    }

    @Test
    fun n11FinalStableMilestoneWithoutPriorHandoffAcknowledgementIsRejected() {
        val fixture = RecognitionV12TestFixture.create()
        assertFalse(RecognitionResultHandoffContract.isNext(
            ResultHandoffSubstage.RESULT_SCENE_STABLE,
            emptySet(),
        ))
        val receipt = fixture.orchestrator.consumeResultHandoff(
            fixture.identity,
            fixture.resultEvent(
                substage = ResultHandoffSubstage.RESULT_SCENE_STABLE,
                eventSequence = 5L,
                stage = RecognitionSceneStage.RESIDUE_SETTLE,
            ),
        )
        assertFalse(receipt.accepted)
        assertNotNull(receipt.rejectionReason)
        assertResultBusinessStateUnchanged(fixture)
    }

    @Test
    fun n12OldAttemptEventCannotMutateTheCurrentSnapshot() {
        val fixture = RecognitionV12TestFixture.create()
        val oldIdentity = fixture.identity.copy(attemptId = "TEST_FIXTURE:old-attempt")
        val receipt = fixture.orchestrator.consumeResultHandoff(
            fixture.identity,
            fixture.resultEvent(eventIdentity = oldIdentity),
        )
        assertFalse(receipt.accepted)
        assertEquals("STALE_ATTEMPT", receipt.rejectionReason)
        assertResultBusinessStateUnchanged(fixture)
    }

    private fun assertConsumerRejected(fixture: RecognitionV12TestFixture) {
        val receipt = fixture.orchestrator.consumeResultHandoff(fixture.identity, fixture.resultEvent())
        assertFalse("production consumer must reject TEST_FIXTURE event", receipt.accepted)
        assertNotNull("rejection reason must be recorded", receipt.rejectionReason)
        assertResultBusinessStateUnchanged(fixture)
    }

    private fun assertDetectorReady(fixture: RecognitionV12TestFixture) {
        assertNotNull(acceptDetector(fixture))
        assertEquals(SceneResourceState.READY, fixture.controller.modelGates.detector)
        assertNotNull(fixture.store.snapshot?.detectorAcceptedReceipt)
    }

    private fun acceptDetector(
        fixture: RecognitionV12TestFixture,
        acceptedAtUptimeMs: Long = android.os.SystemClock.uptimeMillis().coerceAtLeast(1L),
    ): RecognitionDetectorAcceptedReceipt? = fixture.orchestrator.acceptDetectorResultAndDispatch(
        identity = fixture.identity,
        detectorRun = fixture.recognitionResult.detectorRun,
        assessment = fixture.recognitionResult.assessment,
        acceptedAtUptimeMs = acceptedAtUptimeMs,
    )

    private fun prepareNameStableForAttempt(fixture: RecognitionV12TestFixture): RecognitionGlyphReadiness? {
        val now = fixture.clock.get()
        val frameReady = fixture.orchestrator.dispatchSceneEvent(fixture.identity, "TEST_FIXTURE_PHOTO_FRAME") {
            fixture.controller.markPhotoFirstFrameCommitted(fixture.identity, now)
        } == true
        if (!frameReady) return null
        val geometryReady = fixture.orchestrator.dispatchSceneEvent(fixture.identity, "TEST_FIXTURE_RESULT_GEOMETRY") {
            fixture.controller.setResultGeometryState(
                state = SceneGeometryState.READY,
                nowMs = now + 1L,
                currentIdentity = fixture.identity,
                geometryVersions = setOf(7L),
            )
            true
        } == true
        if (!geometryReady) return null
        val stageReady = fixture.orchestrator.dispatchSceneEvent(fixture.identity, "TEST_FIXTURE_NAME_STAGE") {
            fixture.controller.beginStepPreview(RecognitionSceneStage.SPECIES_NAME_REVEAL, now + 1L)
            fixture.controller.currentStage == RecognitionSceneStage.SPECIES_NAME_REVEAL
        } == true
        if (!stageReady) return null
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
        val ready = RecognitionGlyphReadiness(
            speciesResultReady = true,
            glyphPathReady = true,
            descriptor = descriptor,
        )
        val pathReady = fixture.orchestrator.dispatchSceneEvent(fixture.identity, "TEST_FIXTURE_GLYPH_PATH") {
            fixture.controller.onGlyphPathReady(ready, now + 1L, fixture.identity)
            fixture.controller.currentStage == RecognitionSceneStage.SPECIES_NAME_REVEAL
        } == true
        if (!pathReady) return null
        val rendered = ready.copy(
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
        val receiptAccepted = fixture.orchestrator.submitRenderReceipt(
            fixture.identity,
            "TEST_FIXTURE_GLYPH_DRAW",
        ) { fixture.controller.onGlyphRevealRendered(rendered, fixture.identity) }
        if (!receiptAccepted) return null
        if (!fixture.store.claimPlayback(fixture.key) || !fixture.store.startPlayback(fixture.key)) return null
        val playbackUpdated = fixture.store.updatePlaybackProgress(
            fixture.key,
            RecognitionSceneStage.SPECIES_NAME_REVEAL,
            1f,
        )
        return rendered.copy(nameStable = true).takeIf { playbackUpdated }
    }

    private fun assertResultBusinessStateUnchanged(fixture: RecognitionV12TestFixture) {
        val controller = fixture.controller.resultHandoffEndpointStateSnapshot()
        val store = fixture.store.resultHandoffEndpointStateSnapshot(fixture.key)
        assertTrue(controller.acceptedEvents.isEmpty())
        assertTrue(store.acceptedEvents.isEmpty())
        assertEquals(0L, controller.lastEventSequence)
        assertEquals(0L, store.lastEventSequence)
        assertTrue(controller.completedSubstages.isEmpty())
        assertTrue(store.completedSubstages.isEmpty())
        assertFalse(controller.resultSceneStable)
        assertFalse(fixture.store.snapshot?.resultHandoffState?.resultSceneStable == true)
        assertFalse(fixture.store.snapshot?.resultHandoffState?.playbackStatus == RevealPlaybackStatus.COMPLETED)
        assertEquals("RECOGNITION", fixture.store.snapshot?.sceneOwner?.name)
    }

    private fun pathBindingIdentity(fixture: RecognitionV12TestFixture) = RecognitionPathBindingIdentity(
        recognitionSessionId = fixture.identity.sessionId,
        attemptId = fixture.identity.attemptId,
        photoId = fixture.identity.imageId,
        photoIdentityHash = requireNotNull(fixture.identity.photoSha256),
        pathSnapshotContentHash = "b".repeat(64),
        fishPathId = "TEST_FIXTURE:path",
        maskSha256 = "c".repeat(64),
        maskVersion = 1L,
        geometryVersion = 7L,
    )
}
