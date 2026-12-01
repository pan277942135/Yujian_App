package com.yujian.ai.ai.subject

import android.os.SystemClock
import com.yujian.ai.ai.RecognitionModelIdentity

/** Evidence checked immediately before a current Attempt enters the Mask Decoder. */
internal data class SlimSamDecoderAdmissionEvidence(
    val identity: RecognitionModelIdentity?,
    val embeddingKey: SlimSamEmbeddingCacheKey?,
    val embeddingReady: Boolean,
    val promptIdentity: RecognitionModelIdentity?,
    val promptPoints: List<SlimSamPromptMapper.PromptPoint>,
    val resizedWidth: Int,
    val resizedHeight: Int,
    val encoderModelSha256: String?,
    val decoderModelSha256: String?,
    val decoderSessionReady: Boolean,
    val nowUptimeMs: Long,
)

/** Pure gate so Decoder admission can be audited and tested without native ONNX inference. */
internal object SlimSamDecoderAdmissionContract {
    fun rejectionReason(evidence: SlimSamDecoderAdmissionEvidence): String? {
        val identity = evidence.identity ?: return "ATTEMPT_IDENTITY_MISSING"
        val photo = identity.photoIdentity ?: return "PHOTO_IDENTITY_MISSING"
        val key = evidence.embeddingKey ?: return "EMBEDDING_MISSING"
        if (!photo.isValid() || photo.photoId != identity.imageId ||
            photo.canonicalPixelSha256 != identity.photoSha256 ||
            key.recognitionSessionId != identity.sessionId || key.attemptId != identity.attemptId ||
            key.photoId != photo.photoId || key.sourceBytesSha256 != photo.sourceBytesSha256 ||
            key.canonicalPixelSha256 != photo.canonicalPixelSha256 || key.width != photo.width ||
            key.height != photo.height || key.sourceOrientation != photo.sourceOrientation ||
            key.normalizationVersion != photo.normalizationVersion || key.photoContentVersion != photo.photoContentVersion
        ) return "EMBEDDING_PHOTO_OR_ATTEMPT_MISMATCH"
        if (!evidence.embeddingReady || key.encoderModelSha256 != evidence.encoderModelSha256 ||
            evidence.encoderModelSha256.isNullOrBlank() ||
            !evidence.encoderModelSha256.matches(SHA256_PATTERN)
        ) return "ENCODER_EMBEDDING_NOT_READY_OR_MODEL_MISMATCH"
        if (evidence.promptIdentity != identity) return "PROMPT_ATTEMPT_OR_PHOTO_MISMATCH"
        if (evidence.resizedWidth <= 0 || evidence.resizedHeight <= 0 || evidence.promptPoints.isEmpty() ||
            evidence.promptPoints.any { point ->
                !point.x.isFinite() || !point.y.isFinite() || point.x < 0f || point.y < 0f ||
                    point.x >= evidence.resizedWidth || point.y >= evidence.resizedHeight || point.label !in 0L..1L
            }
        ) return "PROMPT_INVALID"
        if (evidence.decoderModelSha256.isNullOrBlank() ||
            !evidence.decoderModelSha256.matches(SHA256_PATTERN) || !evidence.decoderSessionReady
        ) return "DECODER_SESSION_OR_MODEL_NOT_READY"
        if (evidence.nowUptimeMs < 0L || identity.attemptDeadline?.isExpired(evidence.nowUptimeMs) == true) {
            return "ATTEMPT_DEADLINE_EXPIRED"
        }
        return null
    }

    fun requireAdmitted(evidence: SlimSamDecoderAdmissionEvidence) {
        val rejection = rejectionReason(evidence)
        check(rejection == null) { "SLIMSAM_DECODER_ADMISSION_REJECTED:$rejection" }
    }

    fun nowUptimeMs(): Long = SystemClock.uptimeMillis()

    private val SHA256_PATTERN = Regex("(?i)^[a-f0-9]{64}$")
}
