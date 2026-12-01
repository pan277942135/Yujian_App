package com.yujian.ai.ui.recognition.reveal

import android.graphics.Bitmap
import com.yujian.ai.ai.FishDetectorEngine
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.FishInputAssessment
import com.yujian.ai.ai.FishInputStatus
import com.yujian.ai.ai.FishQualityLevel
import com.yujian.ai.ai.FishRecognitionEngine
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.RecognitionModelTensorReceipt
import com.yujian.ai.ai.RecognitionRuntimeModelIdentity
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.FishSubjectQuality
import com.yujian.ai.ai.subject.SlimSamSegmenter
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.model.RecognitionPrediction
import com.yujian.ai.model.RecognitionCandidate
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.recognition.domain.CanonicalPhotoPixelsV1
import com.yujian.ai.recognition.domain.PhotoIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingCommitCoordinator
import com.yujian.ai.ui.waterlight.core.RecognitionSceneAnimationController
import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionOrbOnlyReturnPathSnapshot
import com.yujian.ai.ui.waterlight.core.WaterLightPathGeometry
import com.yujian.ai.ui.waterlight.core.WaterLightPathPoint
import com.yujian.ai.ui.identify.DisplayPoint
import com.yujian.ai.ui.identify.NormalizedSourceRect
import com.yujian.ai.ui.identify.RecognitionContentScaleMode
import com.yujian.ai.ui.identify.RecognitionImageTransform
import com.yujian.ai.ui.identify.calculateRecognitionImageTransform
import com.yujian.ai.ui.identify.RecognitionUiState
import com.yujian.ai.ui.identify.resolveRecognitionUiState
import com.yujian.ai.ui.recognition.RecognitionContourSegment
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong

/** Explicit TEST_FIXTURE data. It is deterministic JVM evidence, never device inference evidence. */
internal data class RecognitionV12TestFixture(
    val key: RecognitionRevealKey,
    val identity: RecognitionSceneIdentity,
    val image: SelectedImage,
    val store: RecognitionRevealSessionStore,
    val controller: RecognitionSceneAnimationController,
    val orchestrator: RecognitionFullFlowOrchestrator,
    val clock: AtomicLong,
    val recognitionResult: ProductionRecognitionResult,
    val highConfidenceResult: Boolean,
    val trustedMaskFixture: TrustedMaskFixture?,
) {
    data class TrustedMaskFixture(
        val maskSha256: String,
        val maskVersion: Long,
        val detectorBox: NormalizedFishBox,
        val contour: List<RecognitionContourSegment>,
        val subject: FishSubjectResult,
        val subjectGeometry: RecognitionSubjectGeometrySnapshot,
        val processingPhoto: RecognitionProcessingPhotoSnapshot,
        val transform: RecognitionImageTransform,
        val pStar: WaterLightPathPoint,
    )

    fun commitResultSnapshot(nowMs: Long): Boolean {
        if (store.snapshot?.committedResultSnapshot != null) return true
        if (store.completeAttempt(
                key,
                result = recognitionResult,
                highConfidenceResult = highConfidenceResult,
                inferenceAsset = null,
                handoffTimestampUptimeMs = nowMs,
            ) == null
        ) return false
        return store.snapshot?.committedResultSnapshot?.isValid() == true &&
            store.requestResultNavigation(key, nowMs + 1L) &&
            store.markResultAttached(key, nowMs + 2L)
    }

    fun attachCommittedResult(): Boolean {
        val now = clock.get()
        return store.requestResultNavigation(key, now + 1L) &&
            store.markResultAttached(key, now + 2L)
    }

    fun recordClassifierResult(): Boolean = store.recordClassifierResult(
        key,
        recognitionResult,
        inferenceAsset = null,
        highConfidenceResult = highConfidenceResult,
    ) != null

    fun orbOnlyReturnPathSnapshot(nowUptimeMs: Long = clock.get()): RecognitionOrbOnlyReturnPathSnapshot =
        RecognitionOrbOnlyReturnPathSnapshot(
            sessionId = key.recognitionSessionId,
            attemptId = key.recognitionAttemptId,
            imageId = image.imageId,
            photoSha256 = image.photoSha256,
            photoContentVersion = image.photoIdentity?.photoContentVersion ?: 0L,
            pathId = "TEST_FIXTURE:orb-only:${key.recognitionAttemptId}",
            geometryVersion = 7L,
            segment = WaterLightPathGeometry(
                start = WaterLightPathPoint(20f, 80f),
                control1 = WaterLightPathPoint(30f, 50f),
                control2 = WaterLightPathPoint(70f, 50f),
                end = WaterLightPathPoint(80f, 20f),
            ),
            sourceCoordinateSpace = "RECOGNITION_VIEWPORT_PX",
            creationTimestampMonotonicMs = nowUptimeMs,
            creationEventSequence = 1L,
            photoIdentity = image.photoIdentity,
        )

    fun installTrustedMaskFixture(): Boolean {
        val mask = trustedMaskFixture ?: return false
        store.updateSubject(key, mask.subject, mask.subjectGeometry)
        store.updateProcessingPhoto(key, mask.processingPhoto)
        return store.snapshot?.subjectResult == mask.subject && store.snapshot?.processingPhoto == mask.processingPhoto
    }

    fun resultEvent(
        substage: ResultHandoffSubstage = ResultHandoffSubstage.NAME_STABLE,
        eventIdentity: RecognitionSceneIdentity = identity,
        eventSequence: Long = 1L,
        geometryVersion: Long = 7L,
        stage: com.yujian.ai.ui.waterlight.core.RecognitionSceneStage = controller.currentStage,
        timestampMs: Long = clock.get() + 1L,
        maskSha256: String? = null,
        maskVersion: Long? = null,
        pathId: String? = null,
        pathGeometryVersion: Long? = null,
        pStarNormalizedSource: WaterLightPathPoint? = null,
        pathSegments: List<WaterLightPathGeometry> = emptyList(),
        glyphReadiness: RecognitionGlyphReadiness? = null,
        resultInfoRenderReceipt: RecognitionResultInfoRenderReceipt? = null,
        resultStableRenderReceipt: RecognitionResultStableRenderReceipt? = null,
    ): RecognitionResultHandoffEvent = RecognitionResultHandoffEvent(
        identity = eventIdentity,
        maskSha256 = maskSha256,
        maskVersion = maskVersion,
        geometryVersion = geometryVersion,
        pathId = pathId,
        pathGeometryVersion = pathGeometryVersion,
        pStarNormalizedSource = pStarNormalizedSource,
        pathSegments = pathSegments,
        stage = stage,
        substage = substage,
        eventSequence = eventSequence,
        monotonicTimestampMs = timestampMs,
        eventProducer = RECOGNITION_RESULT_HANDOFF_EVENT_PRODUCER,
        source = "TEST_FIXTURE:$substage",
        target = "TEST_FIXTURE_RESULT",
        feedback = "TEST_FIXTURE_PRESENTED",
        progress = 1f,
        renderStatus = "READY",
        resultIdentity = "test_fixture_species",
        glyphReadiness = glyphReadiness,
        resultInfoRenderReceipt = resultInfoRenderReceipt,
        resultStableRenderReceipt = resultStableRenderReceipt,
    )

    companion object {
        const val SESSION = "test-fixture-session"
        const val ATTEMPT = "test-fixture-attempt"
        const val IMAGE = "test-fixture-image"
        const val PHOTO_SHA = "74c57879cfe074073ab9d1492c4cda09ac58a8e50475a2071311a11788cf2037"
        const val SOURCE_SHA = "b969c9da9f94a73f5cb4f2a1de2df125705d44762127a5d4950d1c410f5ea0d1"
        const val DETECTOR_SHA = "98257b953b0e9f8aa673572fe4a9749a730ed8a2c014a42b7c492a0e3592c9a1"

        fun create(
            now: Long = 2_000L,
            attemptDeadline: RecognitionAttemptDeadline? = null,
            sessionId: String = SESSION,
            attemptId: String = ATTEMPT,
            imageId: String = IMAGE,
            transactionFailures: RecognitionResultHandoffFailureInjector = NoRecognitionResultHandoffFailures,
            sessionStore: RecognitionRevealSessionStore = RecognitionRevealSessionStore(),
            sceneController: RecognitionSceneAnimationController = RecognitionSceneAnimationController(),
            trustedMask: Boolean = false,
            speciesName: String = "测试鱼",
            topConfidenceOverride: Float? = null,
            secondConfidenceOverride: Float? = null,
            commitResultAtCreate: Boolean = true,
            resultGeometryReady: Boolean = true,
            recordClassifierAtCreate: Boolean = true,
            installTrustedMaskAtCreate: Boolean = true,
            installOrbOnlyPathAtCreate: Boolean = true,
            detectorAcceptedAtCreate: Boolean = true,
        ): RecognitionV12TestFixture {
            val color = 0xff000000.toInt() or (imageId.hashCode() and 0x00ffffff)
            // Trusted-mask fixtures must satisfy the production minimum of 60 foreground pixels.
            // Keep lightweight fixtures small, but give the positive Mask path a realistic area.
            val fixturePhotoSize = if (trustedMask) 16 else 8
            val bitmap = Bitmap.createBitmap(fixturePhotoSize, fixturePhotoSize, Bitmap.Config.ARGB_8888)
                .apply { eraseColor(color) }
            val canonicalPixels = CanonicalPhotoPixelsV1.sha256(bitmap.width, bitmap.height) { row, destination ->
                bitmap.getPixels(destination, 0, bitmap.width, 0, row, bitmap.width, 1)
            }
            val sourceBytes = sha256("TEST_FIXTURE:source-bytes:$imageId")
            val photoIdentity = PhotoIdentity(
                photoId = imageId,
                sourceBytesSha256 = sourceBytes,
                canonicalPixelSha256 = canonicalPixels,
                width = bitmap.width,
                height = bitmap.height,
                sourceOrientation = 1,
                normalizationVersion = PhotoIdentity.NORMALIZATION_VERSION_V1,
                photoContentVersion = 1L,
            )
            val image = SelectedImage(
                filePath = "TEST_FIXTURE://photo",
                bitmap = bitmap,
                source = "TEST_FIXTURE",
                imageId = imageId,
                sourceOrientationDegrees = 0,
                photoSha256 = canonicalPixels,
                photoIdentity = photoIdentity,
            )
            val key = RecognitionRevealKey(sessionId, attemptId)
            val identity = RecognitionSceneIdentity(
                sessionId = sessionId,
                attemptId = attemptId,
                imageId = imageId,
                photoSha256 = canonicalPixels,
                photoContentVersion = photoIdentity.photoContentVersion,
                photoIdentity = photoIdentity,
            )
            val store = sessionStore
            store.beginAttempt(sessionId, attemptId, image, createdTimestampUptimeMs = now - 100L)
            store.updateSubject(key, FishSubjectResult(status = SubjectStatus.FAILED, errorCode = "TEST_FIXTURE_MASK_PENDING"), null)
            if (!trustedMask && installOrbOnlyPathAtCreate) {
                val route = RecognitionOrbOnlyReturnPathSnapshot(
                    sessionId = sessionId,
                    attemptId = attemptId,
                    imageId = imageId,
                    photoSha256 = image.photoSha256,
                    photoContentVersion = photoIdentity.photoContentVersion,
                    pathId = "TEST_FIXTURE:orb-only:$attemptId",
                    geometryVersion = 7L,
                    segment = WaterLightPathGeometry(
                        start = WaterLightPathPoint(20f, 80f),
                        control1 = WaterLightPathPoint(30f, 50f),
                        control2 = WaterLightPathPoint(70f, 50f),
                        end = WaterLightPathPoint(80f, 20f),
                    ),
                    sourceCoordinateSpace = "RECOGNITION_VIEWPORT_PX",
                    creationTimestampMonotonicMs = now,
                    creationEventSequence = 1L,
                    photoIdentity = photoIdentity,
                )
                check(store.updateOrbOnlyReturnPathSnapshot(key, route))
            }
            val recognitionResult = testRecognitionResult(
                identity,
                topConfidence = topConfidenceOverride ?: if (trustedMask) .96f else .4f,
                speciesName = speciesName,
                secondConfidence = secondConfidenceOverride,
            )
            val maskFixture = if (trustedMask) createTrustedMaskFixture(image, identity, recognitionResult) else null
            val highConfidenceResult = resolveRecognitionUiState(recognitionResult) == RecognitionUiState.RESULT_HIGH
            val prediction = requireNotNull(recognitionResult.prediction)
            val inputReceipt = requireNotNull(prediction.classifierInputReceipt)
            val outputReceipt = requireNotNull(prediction.classifierOutputReceipt)
            val controller = sceneController
            controller.beginNewSession(identity, debugBuild = false, nowMs = now - 100L)
            if (resultGeometryReady) controller.setResultGeometryState(
                state = com.yujian.ai.ui.waterlight.core.SceneGeometryState.READY,
                nowMs = now,
                currentIdentity = identity,
                geometryVersions = setOf(7L),
            )
            val clock = AtomicLong(now)
            val threadGuard = RecognitionMainThreadGuard { true }
            val monotonicClock = RecognitionMonotonicClock(clock::get)
            val consumer = RecognitionResultHandoffConsumer(
                mainThreadGuard = threadGuard,
                monotonicClock = monotonicClock,
                commitCoordinator = RecognitionResultHandoffCommitCoordinator(
                    failures = transactionFailures,
                    monotonicNowMs = monotonicClock::uptimeMillis,
                ),
            )
            val orchestrator = RecognitionFullFlowOrchestrator(
                attemptKey = key,
                controller = controller,
                sessionStore = store,
                pathBindingCommitCoordinator = RecognitionPathBindingCommitCoordinator(),
                attemptDeadline = attemptDeadline,
                mainThreadGuard = threadGuard,
                monotonicClock = monotonicClock,
                resultHandoffConsumer = consumer,
            )
            if (detectorAcceptedAtCreate) check(
                orchestrator.acceptDetectorResultAndDispatch(
                    identity = identity,
                    detectorRun = recognitionResult.detectorRun,
                    assessment = recognitionResult.assessment,
                    acceptedAtUptimeMs = now.coerceAtLeast(1L),
                ) != null,
            ) { "TEST_FIXTURE_DETECTOR_ACCEPTANCE_REJECTED attempt=$attemptId" }
            if (maskFixture != null && installTrustedMaskAtCreate) {
                store.updateSubject(key, maskFixture.subject, maskFixture.subjectGeometry)
                store.updateProcessingPhoto(key, maskFixture.processingPhoto)
            }
            if (recordClassifierAtCreate) check(recordClassifierResultForSetup(
                    store, key, recognitionResult, highConfidenceResult,
                )) {
                "TEST_FIXTURE_CLASSIFIER_REJECTED ready=${recognitionResult.ready} inputValid=${inputReceipt.isValid()} " +
                    "outputValid=${outputReceipt.isValid()} sameInference=${inputReceipt.inferenceId == outputReceipt.inferenceId} " +
                    "sameModel=${inputReceipt.modelIdentity == outputReceipt.modelIdentity} modelValid=${inputReceipt.modelIdentity.isValid()} " +
                    "session=${inputReceipt.recognitionSessionId}/${key.recognitionSessionId} " +
                    "attempt=${inputReceipt.attemptId}/${key.recognitionAttemptId} " +
                    "photo=${inputReceipt.photoId}/${image.imageId} canonical=${inputReceipt.canonicalPixelSha256}/${image.photoIdentity?.canonicalPixelSha256} " +
                    "modelVersion=${prediction.modelVersion}/${inputReceipt.modelIdentity.modelId} " +
                    "modelSha=${prediction.modelSha256}/${inputReceipt.modelIdentity.runtimeVerifiedModelSha256}"
            }
            if (commitResultAtCreate) {
                check(store.completeAttempt(
                    key,
                    result = recognitionResult,
                    highConfidenceResult = highConfidenceResult,
                    inferenceAsset = null,
                    handoffTimestampUptimeMs = now,
                ) != null)
                check(store.snapshot?.committedResultSnapshot?.isValid() == true)
                check(store.requestResultNavigation(key, now + 1L))
                check(store.markResultAttached(key, now + 2L))
            }
            return RecognitionV12TestFixture(
                key, identity, image, store, controller, orchestrator, clock,
                recognitionResult, highConfidenceResult, maskFixture,
            )
        }

        private fun testRecognitionResult(
            identity: RecognitionSceneIdentity,
            topConfidence: Float,
            speciesName: String,
            secondConfidence: Float? = null,
        ): ProductionRecognitionResult {
            val seed = identity.imageId.hashCode().ushr(1) % 1_000
            val left = .16f + seed / 20_000f
            val top = FishDetection(
                .91f,
                NormalizedFishBox(left, .18f + seed / 25_000f, left + .58f, .78f - seed / 25_000f),
            )
            val assessment = FishInputAssessment(
                status = FishInputStatus.READY,
                primary = top,
                cropBox = top.box.expand(.15f),
                strongDetections = listOf(top),
                weakDetections = emptyList(),
                reason = "TEST_FIXTURE_VALID_DETECTOR",
                qualityLevel = FishQualityLevel.GOOD,
            )
            val model = RecognitionRuntimeModelIdentity(
                modelId = "MODEL_CROP_M1_v0.2",
                modelVersion = FishRecognitionEngine.PRODUCTION_RELEASE_TAG,
                expectedModelSha256 = FishRecognitionEngine.FROZEN_CLASSIFIER_SHA256,
                actualAssetSha256 = FishRecognitionEngine.FROZEN_CLASSIFIER_SHA256,
                runtimeVerifiedModelSha256 = FishRecognitionEngine.FROZEN_CLASSIFIER_SHA256,
                modelFormat = "TFLITE",
                inputSchemaHash = "1".repeat(64),
                outputSchemaHash = "2".repeat(64),
                preprocessVersion = FishRecognitionEngine.CLASSIFIER_PREPROCESS_VERSION,
                postprocessVersion = FishRecognitionEngine.CLASSIFIER_POSTPROCESS_VERSION,
                runtimeName = "TFLite",
                runtimeVersion = FishRecognitionEngine.TFLITE_RUNTIME_VERSION,
                executionProvider = "CPU",
                modelSessionId = "TEST_FIXTURE_CLASSIFIER_SESSION:${identity.attemptId}",
            )
            val input = tensorReceipt(
                identity = identity,
                model = model,
                tensorName = "images",
                shape = listOf(1L, 3L, 224L, 224L),
                byteSize = 602_112L,
                contentHash = "3".repeat(64),
            )
            val output = tensorReceipt(
                identity = identity,
                model = model,
                tensorName = "logits",
                shape = listOf(1L, 11L),
                byteSize = 44L,
                contentHash = "4".repeat(64),
            )
            val candidate = RecognitionCandidate(
                classIndex = 0,
                speciesKey = "test_fixture_species",
                speciesName = speciesName,
                confidence = topConfidence,
            )
            val candidates = buildList {
                add(candidate)
                secondConfidence?.let {
                    add(RecognitionCandidate(
                        classIndex = 1,
                        speciesKey = "test_fixture_species_alternative",
                        speciesName = "TEST_FIXTURE alternative species",
                        confidence = it,
                    ))
                }
            }
            val prediction = RecognitionPrediction(
                modelVersion = model.modelId,
                modelSha256 = model.runtimeVerifiedModelSha256,
                top1 = candidate,
                candidates = candidates,
                latencyMs = 1L,
                classifierInputReceipt = input,
                classifierOutputReceipt = output,
            )
            val detector = FishDetectorEngine.DetectorRun(
                modelVersion = FishDetectorEngine.MODEL_VERSION,
                onnxSha256 = DETECTOR_SHA,
                inputSize = FishDetectorEngine.EXPECTED_INPUT_SIZE,
                inputScale = 1f,
                inputDrawWidth = 8,
                inputDrawHeight = 8,
                latencyMs = 1L,
                detections = listOf(top),
                originalWidth = 8,
                originalHeight = 8,
            )
            return ProductionRecognitionResult(
                status = FishInputStatus.READY,
                detectorRun = detector,
                assessment = assessment,
                prediction = prediction,
                cropPixels = null,
            )
        }

        private fun recordClassifierResultForSetup(
            store: RecognitionRevealSessionStore,
            key: RecognitionRevealKey,
            result: ProductionRecognitionResult,
            highConfidenceResult: Boolean,
        ): Boolean = store.recordClassifierResult(
            key,
            result,
            inferenceAsset = null,
            highConfidenceResult = highConfidenceResult,
        ) != null

        private fun createTrustedMaskFixture(
            image: SelectedImage,
            identity: RecognitionSceneIdentity,
            result: ProductionRecognitionResult,
        ): TrustedMaskFixture {
            val detectorBox = requireNotNull(result.assessment.primary?.box)
            val maskSha256 = sha256("TEST_FIXTURE:trusted-mask:${identity.sessionId}:${identity.attemptId}:${identity.imageId}")
            val maskVersion = RecognitionMaskIntegrity.versionFromSha256(maskSha256)
            val contour = listOf(
                RecognitionContourSegment(.08f, .08f, .92f, .08f, beginsContour = true),
                RecognitionContourSegment(.92f, .08f, .92f, .92f),
                RecognitionContourSegment(.92f, .92f, .08f, .92f),
                RecognitionContourSegment(.08f, .92f, .08f, .08f, closesContour = true),
            )
            val roi = NormalizedSourceRect(detectorBox.x1, detectorBox.y1, detectorBox.x2, detectorBox.y2)
            val width = image.bitmap.width
            val height = image.bitmap.height
            val transform = calculateRecognitionImageTransform(
                containerWidth = 500f,
                containerHeight = 600f,
                imageWidth = width,
                imageHeight = height,
                contentScaleMode = RecognitionContentScaleMode.FIT,
            )
            val orbSource = DisplayPoint(.96f, .50f)
            val contact = requireNotNull(RecognitionNearestContourContactPoint.resolve(
                contour = contour,
                subjectRoiInSource = roi,
                contourIsCanonicalPhoto = false,
                sourceWidthPx = width,
                sourceHeightPx = height,
                orbSourceNormalized = orbSource,
            ))
            val photoRect = transform.photoContentRect
            val subject = FishSubjectResult(
                status = SubjectStatus.READY,
                width = width,
                height = height,
                roiWidth = width,
                roiHeight = height,
                maskSize = width * height / 2,
                expectedMaskSize = width * height,
                maskAreaRatio = .5f,
                quality = FishSubjectQuality.GOOD,
                contourRawPointCount = contour.size,
                contourTerminationReason = "TEST_FIXTURE_CLOSED",
                maskSha256 = maskSha256,
            )
            val geometry = RecognitionSubjectGeometrySnapshot(
                imageId = image.imageId,
                recognitionSessionId = identity.sessionId,
                recognitionAttemptId = identity.attemptId,
                photoSha256 = requireNotNull(identity.photoSha256),
                sourceWidthPx = width,
                sourceHeightPx = height,
                detectorBox = detectorBox,
                detectorConfidence = requireNotNull(result.assessment.primary).confidence,
                subjectBox = roi,
                contour = contour,
                quality = FishSubjectQuality.GOOD,
                maskSize = subject.maskSize,
                expectedMaskSize = subject.expectedMaskSize,
                maskVersion = maskVersion,
                maskSha256 = maskSha256,
                photoIdentity = image.photoIdentity,
            )
            val orbViewport = DisplayPoint(
                x = transform.translationX + transform.drawnWidth * orbSource.x,
                y = transform.translationY + transform.drawnHeight * orbSource.y,
            )
            val processingPhoto = RecognitionProcessingPhotoSnapshot(
                imageId = image.imageId,
                viewportBoundsInWindow = RecognitionRevealWindowRect(0f, 0f, 500f, 600f),
                sourceToViewport = transform,
                photoBoundsInWindow = RecognitionRevealWindowRect(
                    photoRect.left, photoRect.top, photoRect.right, photoRect.bottom,
                ),
                processingOrbCenterInWindow = orbViewport,
                processingOrbCoreDiameterPx = 28f,
                contactPointNormalizedSource = contact,
                contactPointMaskSha256 = maskSha256,
                contactPointMaskVersion = maskVersion,
                contactPointGeometryVersion = 7L,
                photoIdentity = image.photoIdentity,
                geometryVersion = 7L,
            )
            return TrustedMaskFixture(
                maskSha256, maskVersion, detectorBox, contour, subject, geometry, processingPhoto,
                transform, WaterLightPathPoint(contact.x, contact.y),
            )
        }

        private fun tensorReceipt(
            identity: RecognitionSceneIdentity,
            model: RecognitionRuntimeModelIdentity,
            tensorName: String,
            shape: List<Long>,
            byteSize: Long,
            contentHash: String,
        ) = RecognitionModelTensorReceipt(
            inferenceId = "TEST_FIXTURE:${identity.attemptId}:CLASSIFIER",
            recognitionSessionId = identity.sessionId,
            attemptId = identity.attemptId,
            photoId = identity.imageId,
            canonicalPixelSha256 = requireNotNull(identity.photoSha256),
            modelIdentity = model,
            tensorName = tensorName,
            dataType = "FLOAT32",
            shape = shape,
            byteSize = byteSize,
            contentHash = contentHash,
            startUptimeMs = 1L,
            endUptimeMs = 2L,
            validationStatus = "VALID",
        )

        private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
