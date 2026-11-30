# Full-Flow Logic Test Report

## Result

`PARTIAL` — the required `RecognitionFullFlowOrchestrationIntegrationTest` was not present in the checkout and was not added or run. The current production orchestration is distributed across Compose effects in `RecognizingScreen`, the App Gate consumer, `RecognitionSceneAnimationController`, `RecognitionRevealSessionStore`, and `RecognitionResultHandoffConsumer`; no single injectable production Orchestrator owns this chain. The Result consumer also requires Android's main Looper. A JVM test that bypasses these owners or fabricates successful internal state would not meet the requested contract, so it is not reported as a full-flow pass.

The allowed JVM regression and targeted controller tests passed; those verify bounded contracts and state transitions, not a production end-to-end run. `RecognitionRevealProductionRuntimeTest.realNightCatchHandoffDrivesTheNativeResultReveal` contains Android instrumentation coverage but was not run in this Work and is not substituted for the required JVM integration test.

## Executed logic evidence

| Scope | Evidence | Result |
|---|---|---|
| Gate measurement vs acceptance time | `RecognitionGateDeadlineTrackerTest.receiptSeparatesEarlyMeasurementFromPostArmAcceptanceAndRejectsClockReversal`; `receiptAcceptanceBeforeGateArmAndNegativeMeasurementAreRejected`; `RecognitionPhotoGateOrderTest.G15_cachedAnchorMeasuredBeforeGateArmGetsASeparatePostArmAcceptanceReceipt` | PASS |
| Stale Geometry / Attempt | `RecognitionPhotoGateOrderTest.G17_anchorFromAStaleGeometryVersionCannotSatisfyOrbWake`; `G18_oldAttemptPhotoCallbackCannotUnlockCurrentScene` | PASS |
| Pure Stage query and explicit Mask terminal | `RecognitionPhotoGateOrderTest.G16_stageReadWithClassifierTerminalIsPureAndCannotCommitMaskFailure` | PASS |
| FishPath coordinator | `RecognitionPathBindingCommitCoordinatorTest` (both prepare endpoints, commit compensation, idempotent retry and stale identity) | PASS |
| Result milestones | `RecognitionResultRuntimeTest` (13.1–13.5 order, duplicate/skip rejection, draw/geometry receipt conditions) | PASS at contract level only |
| Evidence archive | `RecognitionEvidenceZipExporterTest` (manifest/hash/CRC verification and failure/degradation cases) | PASS at JVM packaging level |
| All available module JVM tests | See `UNIT_TEST_REPORT.md` | 682 passed, 0 failed, 0 errors, 0 skipped |

## Required full-flow scenarios

| Required scenario | Evidence available this round | State |
|---|---|---|
| PHOTO_FIRST_FRAME_PRESENTED → RESULT_SCENE_STABLE with one fixture Attempt, production snapshot and same Result consumer | No single production Orchestrator test; consumer Main Looper is Android-bound | NOT_RUN |
| Classifier + Encoder barrier proves actual concurrency | Existing Android production runtime test has overlap checks; not executed; no JVM barrier test | NOT_RUN |
| Decoder waits for matching Encoder embedding and current Prompt | Source contract reviewed; no new JVM integration test | NOT_RUN |
| Negative 1: ORB_ANCHOR race | Targeted Gate logic test | LOGIC_TEST_PASS |
| Negative 2: Mask misclassification | Pure Stage query + explicit terminal tests | LOGIC_TEST_PASS |
| Negative 3: Decoder timeout | Existing deadline policy/source only; no flow negative case | NOT_RUN |
| Negative 4: FishPath Prepare failure | Coordinator both-end prepare tests | LOGIC_TEST_PASS at coordinator level |
| Negative 5: FishPath Commit failure | Store-failure compensation test | LOGIC_TEST_PASS at coordinator level |
| Negative 6: missing Contour receipt | Controller Gate contract exists; no full-flow negative test | NOT_RUN |
| Negative 7: interruption during 1,000ms stable window | Frozen Stage duration is preserved; no interruption-reset integration test | NOT_RUN |
| Negative 8: Glyph generation failure | Glyph readiness rejects invalid/mismatched path; no full-flow failure injection | PARTIAL |
| Negative 9: Orb Return path mismatch | Frozen three-segment path identity logic test | LOGIC_TEST_PASS |
| Negative 10: missing Result Geometry | Result geometry contract tests | LOGIC_TEST_PASS at contract level |
| Negative 11: missing Handoff ACK | Ordered milestone/ACK contract tests | LOGIC_TEST_PASS at contract level |
| Negative 12: old Attempt late event | stale Gate/path identity tests; not full Result consumer | PARTIAL |

## Required follow-up to claim integration closure

1. Add an injectable production orchestration boundary or an Android-main-capable JVM test harness that exercises the real `RecognitionResultHandoffConsumer` without directly setting private state.
2. Prove or add compensation for Controller/SessionStore result-event commit if the second endpoint fails after prevalidation.
3. Run the same integration test with a barrier for Classifier/Encoder and all twelve failure injections.

No model inference, native termination, device frame presentation, GPU pixels, API36 Emulator, or hardware Result 13.5 result is claimed.
