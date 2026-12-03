package com.yujian.ai.ui.screens

import com.yujian.ai.ai.subject.SlimSamModelException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionSubjectFailureCauseTest {
    @Test
    fun typedSlimSamFailureCodeAndNativeCauseRemainAvailable() {
        val nativeCause = IllegalStateException("ONNX decoder input rejected")
        val failure = SlimSamModelException(
            errorCode = "DECODER_SESSION_CREATE_FAILED",
            message = "Failed to create SlimSAM Decoder Session",
            stage = "DECODER_SESSION_CREATE",
            cause = nativeCause,
            tensorMetadata = "decoder-inputs=input_points:FLOAT[1,1,2]",
        )

        val result = failure.toFishSubjectFailureResult()

        assertEquals("DECODER_SESSION_CREATE_FAILED", result.errorCode)
        assertEquals("DECODER_SESSION_CREATE", result.failureStage)
        assertEquals("decoder-inputs=input_points:FLOAT[1,1,2]", result.tensorMetadata)
        assertTrue(result.rootCause.orEmpty().contains("ONNX decoder input rejected"))
        assertTrue(result.errorStackTrace.orEmpty().contains("ONNX decoder input rejected"))
    }

    @Test
    fun typedSlimSamFailureIsFoundInsideWrapper() {
        val failure = IllegalStateException(
            "subject attempt failed",
            SlimSamModelException(
                errorCode = "SLIMSAM_NATIVE_SESSION_UNAVAILABLE",
                message = "SlimSAM Native Session is closing",
                stage = "VISION_ENCODER",
            ),
        )

        val result = failure.toFishSubjectFailureResult()

        assertEquals("SLIMSAM_NATIVE_SESSION_UNAVAILABLE", result.errorCode)
        assertEquals("VISION_ENCODER", result.failureStage)
        assertTrue(result.rootCause.orEmpty().contains("SlimSAM Native Session is closing"))
    }
}
