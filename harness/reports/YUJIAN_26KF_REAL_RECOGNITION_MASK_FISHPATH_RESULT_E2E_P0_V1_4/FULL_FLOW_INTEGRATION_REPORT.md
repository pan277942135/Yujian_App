# Full Flow Integration Report

## Evidence boundary

The JVM integration source is `recognition-ui/src/test/java/com/yujian/ai/ui/recognition/reveal/RecognitionFullFlowOrchestrationIntegrationTest.kt`. It drives the production Orchestrator, Controller, SessionStore, result Consumer, gate ordering, receipts, failure paths and five Result substages with deterministic `TEST_FIXTURE` inputs. It is logic evidence, not a real-model or device run.

The Android production instrumentation sources are `app/src/androidTest/java/com/yujian/ai/RecognitionRevealProductionRuntimeTest.kt` and `app/src/androidTest/java/com/yujian/ai/RecognitionResultHandoffProductionNavigationTest.kt`. They include real SlimSAM execution and the installed-app Home → picker → Result route. Exact-source Android CI Run 47019056253 compiled AndroidTest APKs successfully, but did not execute them: all API36/runtime jobs were skipped.

Exact source Run 47019056253 passed its build job at `5eb88060e88cd652c84f6d481201acba4841c0a3`. The report-aware Delivery ZIP was not created on that checkout because this report directory was untracked at that source commit; upload and GitHub readback steps were skipped. New N16, N18 and N20 checks are committed at `aff952a120c1b668ea8b4b1575fb888d7eb0955a` and await the next exact-source CI result.

## Negative-case coverage map

| Case | Current test evidence | Status |
|---|---|---|
| N01 early Anchor measurement | `n01OrbAnchorMeasurementBeforeGateArmCannotSatisfyGate` | JVM integration PASS on 5eb |
| N02 untrusted Mask cannot become full reveal | `n02ClassifierSuccessWithUntrustedMaskDoesNotBecomeFullReveal` | JVM integration PASS on 5eb |
| N03 expired Decoder attempt | `n03ExpiredDecoderAttemptCannotPublishAResultHandoff` | JVM integration PASS on 5eb |
| N04 FishPath prepare failure | `n04FishPathPrepareFailureLeavesNoPartialResultBinding` | JVM integration PASS on 5eb |
| N05 second FishPath endpoint failure | `n05SecondFishPathEndpointFailureCompensatesTheFirstEndpoint` | JVM integration PASS on 5eb |
| N06 missing contour receipt | `n06MissingContourReceiptCannotAuthorizeContourStage` | JVM integration PASS on 5eb |
| N07 geometry change during Gold hold | `n07GeometryChangeAt999MsInvalidatesTheFishGoldReceipt` | JVM integration PASS on 5eb |
| N08 missing Glyph draw receipt | `n08GlyphPathOrDrawReceiptMissingCannotStabilizeName` | JVM integration PASS on 5eb |
| N09 wrong Orb return path | `n09OrbReturnReceiptForAnotherPathIsRejected` | JVM integration PASS on 5eb |
| N10 invalid Result geometry | `n10MissingResultGeometryRejectsHandoff` | JVM integration PASS on 5eb |
| N11 final stable milestone without prior handoff | `n11FinalStableMilestoneWithoutPriorHandoffAcknowledgementIsRejected` | JVM integration PASS on 5eb |
| N12 stale Attempt event | `n12OldAttemptEventCannotMutateTheCurrentSnapshot` | JVM integration PASS on 5eb |
| N13 SlimSAM before Detector acceptance | `classifierEncoderAndDecoderCannotStartBeforeDetectorIsValid` | JVM integration PASS on 5eb |
| N14 stale Attempt Embedding | `n14DecoderRejectsEmbeddingEvidenceFromAnEarlierAttempt` | JVM integration PASS on 5eb |
| N15 wrong Prompt | `n15DecoderRejectsPromptEvidenceForAnotherAttempt` | JVM integration PASS on 5eb |
| N16 Result Consumer rejects changed Geometry Version | `n16ChangedGeometryVersionIsRejectedByTheProductionResultConsumer` | Added at aff952; exact-source CI pending |
| N17 Orb Completion is not fixed at zero | `OrbRenderVisibilityContractTest.orbDissolveCompletionTracksTheSharedOrbToNameStageClock` | Component contract PASS on 5eb; same-Consumer path not independently asserted |
| N18 STATIC_RESULT preserves the species name | Added Result snapshot name assertions to `RecognitionDeliveryModeIntegrationTest.d01_lowConfidenceWithRealTrustedClosedMaskAndNoPathCommitsStaticSnapshot` | Assertions added at aff952; exact-source CI pending |
| N19 Compose recreation does not repeat model work | `RecognitionOrchestratorRecreationTest` and `duplicateModelBranchSubmissionCannotRepeatAnAttemptInference` preserve one Attempt owner and reject a duplicate branch | Partial: actual running Composable recreation and result recovery were not driven |
| N20 Renderer stops drawing after release | `TransparentGlTextureViewReleaseAndroidTest.n20RendererDoesNotUseItsBufferAfterTheGlHostIsReleased` | Device test added at aff952; compile/run pending |

The 20-case negative gate is **BLOCKED / INCOMPLETE**: new checks at aff952 have not yet run in CI, N17 and N19 do not yet prove the requested same-Consumer/recreation paths, and N20 has no device execution evidence.

## End-to-end acceptance

Acceptance still requires one uninterrupted run with the current photo/session/attempt identity, real model timings, actual mask bytes and SHA, geometry, FishPath, draw and Glyph receipts, and Result consumer trace. No V1.4 device trace exists. Final status: **NOT_RUN**.
