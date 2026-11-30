# Unit Test Report

## Full JVM regression

Command (from repository root; JDK 17, Gradle wrapper 9.3.1, authenticated network proxy with the system CA trust store):

```bash
JAVA_HOME=/tmp/yujian-temurin17 PATH=/tmp/yujian-temurin17/bin:$PATH \
bash scripts/ci/with-gradle-memory-diagnostics.sh p0-full-jvm-proxied \
./gradlew --init-script /tmp/yujian-agp-plugin-map.init.gradle \
  -Dhttp.proxyHost=proxy -Dhttp.proxyPort=8080 \
  -Dhttps.proxyHost=proxy -Dhttps.proxyPort=8080 \
  '-Dhttp.nonProxyHosts=localhost|127.0.0.1' \
  -Djavax.net.ssl.trustStore=/etc/ssl/certs/java/cacerts \
  -Djavax.net.ssl.trustStorePassword=changeit \
  :recognition-domain:test :recognition-runtime:test \
  :application-core:testDebugUnitTest :waterlight-renderer:testDebugUnitTest \
  :recognition-ui:testDebugUnitTest :recognition-result-components:testDebugUnitTest \
  :recognition-result-ui:testDebugUnitTest :app:testDebugUnitTest \
  --console=plain --stacktrace --no-daemon --max-workers=1
```

Result: `BUILD SUCCESSFUL`, exit 0, 2m59s. The diagnostic log is `build/diagnostics/gradle-p0-full-jvm-proxied.log`.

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

`recognition-result-components` has no JVM test sources; Gradle reported `NO-SOURCE`, not a skipped test. The 682 current tests are five more than the historical 677/677 baseline. The five added tests are in `recognition-runtime` (Gate acceptance/measurement boundaries and stale geometry/terminal coverage); no historical test was removed or skipped.

## Targeted P0 commands

- `:recognition-runtime:test --tests RecognitionPhotoGateOrderTest --tests RecognitionGateDeadlineTrackerTest` — PASS after correcting two compile errors in the newly added stale-geometry test.
- Earlier combined targeted Runtime/UI tests for `RecognitionPhotoGateOrderTest`, `RecognitionGateDeadlineTrackerTest`, `Stage04ArrivalPathWithoutMaskTest`, `ProductionAutoFixesP0Test`, and `RecognitionVisualStateControllerTest` — PASS.

## Initial environment failure (retained)

The first full run used Gradle offline mode and stopped before `application-core` tests because `androidx.tracing:tracing:1.0.0` was not cached. This was dependency resolution, not a test assertion. The online rerun using the configured proxy and system CA trust store downloaded the dependency and completed the entire suite. Certificate validation remained enabled.

## Scope limits

This was a JVM unit-test run. It did not run Android instrumentation, API36 Emulator, real model inference, Native termination, device drawing, PixelCopy, GPU visual checks, or five-device-Attempt stability. The required `RecognitionFullFlowOrchestrationIntegrationTest` is absent; see `FULL_FLOW_LOGIC_TEST_REPORT.md`.
