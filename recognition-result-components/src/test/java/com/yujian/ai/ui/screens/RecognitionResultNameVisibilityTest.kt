package com.yujian.ai.ui.screens

import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionResultNameVisibilityTest {
    @Test
    fun staticResultShowsConfirmedSpeciesNameWithoutRevealHandoff() {
        assertFalse(
            shouldHoldSpeciesNameUntilHandoff(
                revealAlreadyPlayed = false,
                revealDecision = RecognitionRevealDecisionState.STATIC_RESULT,
            ),
        )
    }

    @Test
    fun fullRevealAndOrbOnlyKeepTheirExistingNameHandoffRules() {
        assertFalse(shouldHoldSpeciesNameUntilHandoff(false, RecognitionRevealDecisionState.FISH_FOCUS_READY))
        assertFalse(shouldHoldSpeciesNameUntilHandoff(false, RecognitionRevealDecisionState.ORB_ONLY_READY))
        assertTrue(shouldHoldSpeciesNameUntilHandoff(false, RecognitionRevealDecisionState.WAITING_BOTH))
        assertFalse(shouldHoldSpeciesNameUntilHandoff(true, RecognitionRevealDecisionState.WAITING_BOTH))
    }
}
