# R1 Deadline and Delivery Matrix D01-D12

All cases passed in the full JVM suite. They use existing Orchestrator, Store, Gate tracker and production snapshot commit path; test-only adapters are marked `TEST_FIXTURE`.

| ID | Required case | Executed test | Result |
|---|---|---|---|
| D01 | LOW + trusted closed mask + no path -> STATIC_RESULT | `d01_lowConfidenceWithRealTrustedClosedMaskAndNoPathCommitsStaticSnapshot` | PASS |
| D02 | LOW + pending mask -> immediate static | `d02_lowConfidenceWithPendingMaskCommitsWithoutWaitingForVisualPath` | PASS |
| D03 | PStar timeout -> static | `d03_trustedMaskPStarTimeoutAutomaticallyCommitsStaticResult` | PASS |
| D04 | Selected OrbOnly timeout -> static | `d04_orbOnlyReturnPathTimeoutFallsBackToStaticResult` | PASS |
| D05 | Untrusted mask + real OrbOnly path -> ORB_ONLY | `d05_highConfidenceWithUntrustedMaskAndRealOrbPathCommitsOrbOnlySnapshot` | PASS |
| D06 | OrbOnly path before deadline satisfies Gate | `d06_orbOnlyRouteArrivingBeforeItsDeadlineSatisfiesTheGateAndCommits` | PASS |
| D07 | Classifier first, SlimSAM later arms PStar | `d07_classifierFirstArmsPStarOnlyAfterSlimSamTerminalAndPhotoGeometry` | PASS |
| D08 | SlimSAM first, Classifier later arms same policy | `d08_slimSamFirstArmsTheSamePStarDeadlineAfterClassifierCompletion` | PASS |
| D09 | Reconcile/duplicate callbacks preserve original deadline | `d09_reconcileAndDuplicateCallbacksDoNotResetTheOriginalPStarDeadline` | PASS |
| D10 | PStar terminal submit is exactly once | `d10_pStarTimeoutTerminalSubmitsExactlyOnce` | PASS |
| D11 | Late OrbOnly path after static commit is rejected | `d11_lateOrbOnlyPathAfterStaticCommitIsRejectedWithoutChangingSnapshot` | PASS |
| D12 | 60s Attempt deadline stable; new Attempt independent | `d12_sixtySecondAttemptDeadlineIsStableAndNewAttemptGetsAnIndependentClock` | PASS |
