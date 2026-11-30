# Unit Test Report

## Final exact-source JVM regression

Product source SHA: `18e1a2ff1043723d4466ef8f5ca504124a5ced33`
Parent SHA: `73768d45b8b262420a968725421f80664b3e1081`
JDK: Temurin 17.0.21.1
Gradle wrapper: 9.3.1

Command:

```bash
JAVA_HOME=/tmp/yujian-temurin17 PATH=/tmp/yujian-temurin17/bin:$PATH \
bash scripts/ci/with-gradle-memory-diagnostics.sh p0-final-18e1-jvm \
./gradlew --offline --init-script /tmp/yujian-agp-plugin-map.init.gradle \
  :recognition-domain:test :recognition-runtime:test \
  :application-core:testDebugUnitTest :waterlight-renderer:testDebugUnitTest \
  :recognition-ui:testDebugUnitTest :recognition-result-components:testDebugUnitTest \
  :recognition-result-ui:testDebugUnitTest :app:testDebugUnitTest \
  --rerun-tasks --console=plain --stacktrace --no-daemon --max-workers=1
```

Result: `BUILD SUCCESSFUL`, exit 0, 7m 6s; 139 Gradle actions executed. Diagnostic log: `build/diagnostics/gradle-p0-final-18e1-jvm.log`.

| Module | Tests | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| recognition-domain | 8 | 0 | 0 | 0 |
| recognition-runtime | 106 | 0 | 0 | 0 |
| application-core | 120 | 0 | 0 | 0 |
| waterlight-renderer | 64 | 0 | 0 | 0 |
| recognition-ui | 238 | 0 | 0 | 0 |
| recognition-result-components | 0 | 0 | 0 | 0 |
| recognition-result-ui | 20 | 0 | 0 | 0 |
| app | 126 | 0 | 0 | 0 |
| **Total** | **682** | **0** | **0** | **0** |

`recognition-result-components` has no JVM test sources; Gradle reported `NO-SOURCE`, not skipped tests. The current suite is five tests above the historical 677/677 baseline. Those five new tests are in `recognition-runtime`; no historical test was removed or skipped.

## Targeted P0 coverage

- `:recognition-runtime:test --tests RecognitionPhotoGateOrderTest --tests RecognitionGateDeadlineTrackerTest` — PASS.
- `:application-core:testDebugUnitTest --tests com.yujian.ai.ai.subject.SlimSamNativeRunLifecycleTest.unconfirmedNativeTerminationPoisonsSessionAndRetainsResourcesUntilReturn --rerun-tasks` — PASS on the final worktree before the full run.
- The final full run above includes the Gate, Mask terminal ownership, fish path binding, reveal contract, evidence exporter, and native lifecycle suites.

## Flaky-test correction and earlier attempt

An exact-source run at `73768d45b8b262420a968725421f80664b3e1081` exposed a race in `unconfirmedNativeTerminationPoisonsSessionAndRetainsResourcesUntilReturn`: the test observed the watchdog callback before the asynchronous `setTerminate` control call returned, then attempted cleanup. Production correctly rejected closing RunOptions too early. The test now waits for an explicit `setTerminate` return latch before cleanup; production guards and assertions remain intact. The targeted rerun and final 682-test suite pass.

An earlier full-suite attempt after the classifier snapshot update was canceled before completion (exit 130) when the SlimSAM manifest byte-count mismatch was found; it is not counted as a test result. The subsequent full run at `73768d45b8b262420a968725421f80664b3e1081` failed only on the lifecycle-test race described above; the test was synchronized and the final run passed. Detector golden cases were not run because the Main checkout lacks their fixture (`golden_cases=NOT_RUN_MISSING_MAIN`).

## Scope limits

This is JVM coverage only. It did not run Android instrumentation, an API36 Emulator, real model inference, Native hard termination, device drawing, PixelCopy, GPU visual checks, or five-device-Attempt stability. The required `RecognitionFullFlowOrchestrationIntegrationTest` and its twelve same-consumer negative cases are absent; see `FULL_FLOW_LOGIC_TEST_REPORT.md`.
