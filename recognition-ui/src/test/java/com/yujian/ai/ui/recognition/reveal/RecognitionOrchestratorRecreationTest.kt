package com.yujian.ai.ui.recognition.reveal

import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ui.waterlight.core.CURRENT_RECOGNITION_SNAPSHOT_VERSION
import com.yujian.ai.ui.waterlight.core.RecognitionFishPathSnapshot
import com.yujian.ai.ui.waterlight.core.RecognitionGateId
import com.yujian.ai.ui.waterlight.core.RecognitionGateIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.SceneResourceState
import com.yujian.ai.ui.waterlight.core.WaterLightPathGeometryFactory
import com.yujian.ai.ui.waterlight.core.WaterLightPathPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecognitionOrchestratorRecreationTest {
    @Test
    fun activityRecreationReusesAllAttemptOwnersAndOriginalDeadlines() {
        val fixture = RecognitionV12TestFixture.create(now = 12_000L)
        val viewModel = RecognitionAttemptRuntimeViewModel()
        val initialSessionState = requireNotNull(fixture.store.snapshot)
        val originalRuntime = viewModel.runtimeFor(fixture.key, fixture.store)

        originalRuntime.controller.beginNewSession(
            fixture.identity,
            debugBuild = false,
            nowMs = initialSessionState.attemptStartedUptimeMs,
        )
        val gateIdentity = RecognitionGateIdentity(
            attemptId = fixture.key.recognitionAttemptId,
            photoIdentityHash = fixture.image.photoIdentity?.canonicalPixelSha256,
            recognitionSessionId = fixture.key.recognitionSessionId,
            photoId = fixture.image.imageId,
        )
        val gate = requireNotNull(
            originalRuntime.gateDeadlineTracker.armOnce(
                RecognitionGateId.PHOTO_FIRST_FRAME,
                initialSessionState.attemptStartedUptimeMs + 20L,
                gateIdentity,
            ),
        )
        val priorGateDeadline = gate.deadlineUptimeMs
        val priorAttemptDeadline = originalRuntime.attemptDeadline.deadlineUptimeMs
        originalRuntime.gateEventSequence.incrementAndGet()
        originalRuntime.activeGateGeometryVersionState.value = 17L
        originalRuntime.activeGateViewportIdentityState.value = "TEST_FIXTURE:viewport"

        // Re-entering YujianApp after configuration change resolves through the same Activity ViewModel.
        val restoredRuntime = viewModel.runtimeFor(fixture.key, fixture.store)
        val restoredGate = restoredRuntime.gateDeadlineTracker.snapshot(
            initialSessionState.attemptStartedUptimeMs + 30L,
        ).gates[RecognitionGateId.PHOTO_FIRST_FRAME]

        assertSame(originalRuntime, restoredRuntime)
        assertSame(originalRuntime.controller, restoredRuntime.controller)
        assertSame(originalRuntime.gateDeadlineTracker, restoredRuntime.gateDeadlineTracker)
        assertSame(originalRuntime.orchestrator, restoredRuntime.orchestrator)
        assertSame(originalRuntime.pathBindingCommitCoordinator, restoredRuntime.pathBindingCommitCoordinator)
        assertSame(originalRuntime.attemptDeadline, restoredRuntime.attemptDeadline)
        assertEquals(initialSessionState.attemptStartedUptimeMs, restoredRuntime.attemptDeadline.startedAtUptimeMs)
        assertEquals(priorAttemptDeadline, restoredRuntime.attemptDeadline.deadlineUptimeMs)
        assertEquals(priorGateDeadline, restoredGate?.deadlineUptimeMs)
        assertEquals(1L, restoredRuntime.gateEventSequence.get())
        assertEquals(17L, restoredRuntime.activeGateGeometryVersionState.value)
        assertEquals("TEST_FIXTURE:viewport", restoredRuntime.activeGateViewportIdentityState.value)
        assertTrue(restoredRuntime.attemptDeadline.timeoutMs == RecognitionAttemptDeadline.DEFAULT_TIMEOUT_MS)
        assertEquals(1, viewModel.retainedRuntimeCount())
    }

    @Test
    fun recreationAtEachBusinessCheckpointKeepsOneAttemptAndResultOwner() = runBlocking {
        val fixture = RecognitionV12TestFixture.create(
            now = 18_000L,
            trustedMask = true,
            commitResultAtCreate = false,
            recordClassifierAtCreate = false,
            installTrustedMaskAtCreate = false,
            installOrbOnlyPathAtCreate = false,
        )
        val viewModel = RecognitionAttemptRuntimeViewModel()
        val runtime = viewModel.runtimeFor(fixture.key, fixture.store)
        runtime.controller.beginNewSession(
            fixture.identity,
            debugBuild = false,
            nowMs = requireNotNull(fixture.store.snapshot).attemptStartedUptimeMs,
        )
        val gates = RecognitionV12GateHarness(fixture, runtime.orchestrator)
        fun afterRecreation(checkpoint: String) {
            assertSame("$checkpoint must keep the same Attempt runtime", runtime, viewModel.runtimeFor(fixture.key, fixture.store))
            assertSame(runtime.controller, viewModel.runtimeFor(fixture.key, fixture.store).controller)
            assertSame(runtime.orchestrator, viewModel.runtimeFor(fixture.key, fixture.store).orchestrator)
        }

        // Photo selected → Detector complete.
        afterRecreation("photo selected")
        val detector = runtime.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.DETECTOR) {
            requireNotNull(fixture.recognitionResult.assessment.primary)
        }
        assertNotNull(detector)
        assertNotNull(
            runtime.orchestrator.acceptDetectorResultAndDispatch(
                fixture.identity,
                fixture.recognitionResult.detectorRun,
                fixture.recognitionResult.assessment,
                acceptedAtUptimeMs = 18_100L,
            ),
        )
        assertNotNull(fixture.store.snapshot?.detectorAcceptedReceipt)
        assertEquals(SceneResourceState.READY, runtime.controller.modelGates.detector)
        afterRecreation("detector complete")

        // Classifier complete.
        var classifierInvocationCount = 0
        val classifier = runtime.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.CLASSIFIER) {
            classifierInvocationCount++
            fixture.recognitionResult
        }
        assertSame(fixture.recognitionResult, classifier)
        assertTrue(fixture.recordClassifierResult())
        runtime.orchestrator.reconcileBusinessState("TEST_FIXTURE_CLASSIFIER_READY")
        afterRecreation("classifier complete")
        val duplicateClassifier = runCatching {
            runtime.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.CLASSIFIER) {
                classifierInvocationCount++
                fixture.recognitionResult
            }
        }.exceptionOrNull()
        assertTrue(duplicateClassifier is StaleRecognitionAttemptException)
        assertTrue(duplicateClassifier?.message.orEmpty().contains("MODEL_BRANCH_ALREADY_CLAIMED:CLASSIFIER:READY"))
        assertEquals(1, classifierInvocationCount)

        // SlimSAM is still executing at Recreation. The resumed Attempt sees the same in-flight branch.
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val pendingMask = async(Dispatchers.IO) {
            runtime.orchestrator.executeModelBoundary(fixture.identity, RecognitionModelBranch.SLIMSAM) {
                entered.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                "TEST_FIXTURE_SLIMSAM_TERMINAL"
            }
        }
        assertTrue("SlimSAM test branch should enter before Recreation", entered.await(5, TimeUnit.SECONDS))
        assertEquals(RecognitionModelBranchStatus.RUNNING, runtime.orchestrator.modelBranchStatus(RecognitionModelBranch.SLIMSAM))
        afterRecreation("SlimSAM running")
        release.countDown()
        assertEquals("TEST_FIXTURE_SLIMSAM_TERMINAL", pendingMask.await())
        assertEquals(RecognitionModelBranchStatus.READY, runtime.orchestrator.modelBranchStatus(RecognitionModelBranch.SLIMSAM))
        assertTrue(fixture.installTrustedMaskFixture())
        runtime.orchestrator.reconcileBusinessState("TEST_FIXTURE_SLIMSAM_READY")

        // FishPath completion uses the same PhotoIdentity, Mask and P* as the active store.
        val path = createFishPath(fixture)
        assertTrue(path.isValid())
        assertTrue(fixture.store.updateFishPathSnapshot(fixture.key, path))
        runtime.orchestrator.reconcileBusinessState("TEST_FIXTURE_FISHPATH_READY")
        afterRecreation("FishPath complete")
        assertEquals(RecognitionSceneStage.PHOTO_STABLE, runtime.controller.currentStage)

        // Result Handoff is committed once before Recreation; returning to the route only attaches the same snapshot.
        val handoff = fixture.store.completeAttempt(
            fixture.key,
            fixture.recognitionResult,
            highConfidenceResult = true,
            inferenceAsset = null,
            handoffTimestampUptimeMs = fixture.clock.get(),
        )
        assertNotNull(handoff)
        val snapshotBeforeRecreation = requireNotNull(fixture.store.snapshot?.committedResultSnapshot)
        afterRecreation("result handoff before recreation")
        val retriedHandoff = fixture.store.completeAttempt(
            fixture.key,
            fixture.recognitionResult,
            highConfidenceResult = true,
            inferenceAsset = null,
            handoffTimestampUptimeMs = fixture.clock.get() + 1L,
        )
        assertSame(handoff, retriedHandoff)
        assertSame(snapshotBeforeRecreation, fixture.store.snapshot?.committedResultSnapshot)
        assertTrue(fixture.store.requestResultNavigation(fixture.key, fixture.clock.get() + 2L))
        assertTrue(fixture.store.markResultAttached(fixture.key, fixture.clock.get() + 3L))
        afterRecreation("Result page displayed")
        assertEquals(1, viewModel.retainedRuntimeCount())
    }

    private fun createFishPath(fixture: RecognitionV12TestFixture): RecognitionFishPathSnapshot {
        val mask = requireNotNull(fixture.trustedMaskFixture)
        val identity = fixture.identity
        val viewportPStar = mask.processingPhoto.sourceToViewport.mapNormalized(mask.pStar.x, mask.pStar.y)
        val pStar = WaterLightPathPoint(viewportPStar.x, viewportPStar.y)
        fun segment(start: WaterLightPathPoint, end: WaterLightPathPoint, seed: Int) = requireNotNull(
            WaterLightPathGeometryFactory.between(start, end, seed),
        )
        val release = segment(WaterLightPathPoint(12f, 18f), WaterLightPathPoint(34f, 42f), 11)
        val perimeter = segment(release.end, WaterLightPathPoint(75f, 88f), 12)
        val fish = segment(perimeter.end, pStar, 13)
        val returnSegments = listOf(
            segment(fish.end, perimeter.end, 14),
            segment(perimeter.end, perimeter.start, 15),
            segment(perimeter.start, release.start, 16),
        )
        return RecognitionFishPathSnapshot(
            sessionId = identity.sessionId,
            attemptId = identity.attemptId,
            imageId = identity.imageId,
            photoSha256 = requireNotNull(identity.photoSha256),
            photoContentVersion = identity.photoContentVersion,
            maskSha256 = mask.maskSha256,
            maskVersion = mask.maskVersion,
            geometryVersion = 7L,
            pStarNormalizedSource = mask.pStar,
            fishPathId = "TEST_FIXTURE:fish:${identity.attemptId}",
            fishPathGeometry = fish,
            perimeterBranch = perimeter,
            orbReleasePath = release,
            returnPathId = "TEST_FIXTURE:fish:${identity.attemptId}",
            returnPathSegments = returnSegments,
            sourceCoordinateSpace = fish.coordinateSpace,
            creationTimestampMonotonicMs = fixture.clock.get(),
            creationEventSequence = 1L,
            snapshotVersion = CURRENT_RECOGNITION_SNAPSHOT_VERSION,
            modelVersion = "TEST_FIXTURE_SLIMSAM",
            pStarViewport = pStar,
            photoIdentity = identity.photoIdentity,
        )
    }
}
