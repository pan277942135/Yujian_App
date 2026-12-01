package com.yujian.ai.ai.subject

import com.yujian.ai.ai.RecognitionModelIdentity

/** Real Encoder, detector-prompt, and Decoder-session evidence for one Mask Decoder invocation. */
data class SlimSamDecoderRuntimeEvidence(
    val identity: RecognitionModelIdentity,
    val encoderModelId: String,
    val encoderModelSha256: String,
    val embeddingOutputContentSha256: String,
    val promptContentSha256: String,
    val promptPointCount: Int,
    val decoderModelId: String,
    val decoderModelSha256: String,
    val decoderSessionReady: Boolean,
)

/** Wraps the actual native Decoder call with the active Attempt's orchestration admission. */
interface SlimSamDecoderExecutionBoundary {
    suspend fun <T> execute(
        evidence: SlimSamDecoderRuntimeEvidence,
        operation: suspend () -> T,
    ): T
}
