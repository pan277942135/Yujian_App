package com.yujian.ai.ai.subject

import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.RecognitionModelIdentity
import com.yujian.ai.recognition.domain.PhotoIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlimSamDecoderAdmissionContractTest {
    @Test
    fun decoderStartsOnlyAfterCurrentAttemptEmbeddingPromptPhotoAndSessionAreReady() {
        val evidence = readyEvidence()
        assertNull(SlimSamDecoderAdmissionContract.rejectionReason(evidence))
        SlimSamDecoderAdmissionContract.requireAdmitted(evidence)
    }

    @Test
    fun encoderNotCompletedCannotStartDecoder() {
        val evidence = readyEvidence().copy(embeddingReady = false)
        var decoderInvocations = 0

        val rejected = runCatching {
            SlimSamDecoderAdmissionContract.requireAdmitted(evidence)
            decoderInvocations++
        }.exceptionOrNull()

        assertTrue(rejected?.message.orEmpty().contains("ENCODER_EMBEDDING_NOT_READY_OR_MODEL_MISMATCH"))
        assertEquals(0, decoderInvocations)
    }

    @Test
    fun previousPhotoOrAttemptEmbeddingIsRejected() {
        val evidence = readyEvidence()
        val staleKey = evidence.embeddingKey!!.copy(
            attemptId = "TEST_FIXTURE:previous-attempt",
            photoId = "TEST_FIXTURE:previous-photo",
            canonicalPixelSha256 = "9".repeat(64),
        )

        assertEquals(
            "EMBEDDING_PHOTO_OR_ATTEMPT_MISMATCH",
            SlimSamDecoderAdmissionContract.rejectionReason(evidence.copy(embeddingKey = staleKey)),
        )
    }

    @Test
    fun previousAttemptPromptIsRejected() {
        val evidence = readyEvidence()
        assertEquals(
            "PROMPT_ATTEMPT_OR_PHOTO_MISMATCH",
            SlimSamDecoderAdmissionContract.rejectionReason(
                evidence.copy(promptIdentity = evidence.identity!!.copy(attemptId = "TEST_FIXTURE:old-attempt")),
            ),
        )
    }

    @Test
    fun invalidPromptAndUnreadyDecoderSessionAreRejected() {
        val evidence = readyEvidence()
        assertEquals(
            "PROMPT_INVALID",
            SlimSamDecoderAdmissionContract.rejectionReason(
                evidence.copy(promptPoints = listOf(SlimSamPromptMapper.PromptPoint(Float.NaN, 4f, 1L))),
            ),
        )
        assertEquals(
            "DECODER_SESSION_OR_MODEL_NOT_READY",
            SlimSamDecoderAdmissionContract.rejectionReason(evidence.copy(decoderSessionReady = false)),
        )
        assertEquals(
            "DECODER_SESSION_OR_MODEL_NOT_READY",
            SlimSamDecoderAdmissionContract.rejectionReason(evidence.copy(decoderModelSha256 = "invalid")),
        )
    }

    @Test
    fun expiredSharedAttemptDeadlineRejectsDecoderAdmission() {
        val evidence = readyEvidence(deadline = RecognitionAttemptDeadline(startedAtUptimeMs = 1L, timeoutMs = 5L))
            .copy(nowUptimeMs = 6L)
        assertEquals(
            "ATTEMPT_DEADLINE_EXPIRED",
            SlimSamDecoderAdmissionContract.rejectionReason(evidence),
        )
    }

    private fun readyEvidence(
        deadline: RecognitionAttemptDeadline? = null,
    ): SlimSamDecoderAdmissionEvidence {
        val photo = PhotoIdentity(
            photoId = "TEST_FIXTURE:photo",
            sourceBytesSha256 = "1".repeat(64),
            canonicalPixelSha256 = "2".repeat(64),
            width = 640,
            height = 480,
            sourceOrientation = 1,
            normalizationVersion = PhotoIdentity.NORMALIZATION_VERSION_V1,
            photoContentVersion = 8L,
        )
        val identity = RecognitionModelIdentity(
            sessionId = "TEST_FIXTURE:session",
            attemptId = "TEST_FIXTURE:attempt",
            imageId = photo.photoId,
            photoSha256 = photo.canonicalPixelSha256,
            photoIdentity = photo,
            attemptDeadline = deadline,
        )
        val encoderSha = "3".repeat(64)
        return SlimSamDecoderAdmissionEvidence(
            identity = identity,
            embeddingKey = SlimSamEmbeddingCacheKey.create(
                recognitionSessionId = identity.sessionId,
                attemptId = identity.attemptId,
                photoId = photo.photoId,
                sourceBytesSha256 = photo.sourceBytesSha256,
                canonicalPixelSha256 = photo.canonicalPixelSha256,
                width = photo.width,
                height = photo.height,
                sourceOrientation = photo.sourceOrientation,
                normalizationVersion = photo.normalizationVersion,
                photoContentVersion = photo.photoContentVersion,
                encoderModelSha256 = encoderSha,
                preprocessVersion = "TEST_FIXTURE_PREPROCESS_V1",
                inputSchemaHash = "4".repeat(64),
                inputShape = listOf(1, 3, 1024, 1024),
            ),
            embeddingReady = true,
            promptIdentity = identity,
            promptPoints = listOf(SlimSamPromptMapper.PromptPoint(320f, 240f, 1L)),
            resizedWidth = 640,
            resizedHeight = 480,
            encoderModelSha256 = encoderSha,
            decoderModelSha256 = "5".repeat(64),
            decoderSessionReady = true,
            nowUptimeMs = 100L,
        )
    }
}
