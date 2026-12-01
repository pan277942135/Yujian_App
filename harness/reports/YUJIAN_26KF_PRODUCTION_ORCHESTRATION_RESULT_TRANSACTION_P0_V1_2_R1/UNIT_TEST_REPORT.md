# Full Module JVM Regression

Source content: `17a29a990a25b590ca7f7e61946172eae629456d` (tests ran on the identical pre-commit implementation tree; commit contains those exact bytes).

Command: `./gradlew :recognition-domain:test :recognition-runtime:test :application-core:testDebugUnitTest :waterlight-renderer:testDebugUnitTest :recognition-ui:testDebugUnitTest :recognition-result-components:testDebugUnitTest :recognition-result-ui:testDebugUnitTest :app:testDebugUnitTest --rerun-tasks --console=plain --stacktrace --no-daemon --max-workers=1 -I /tmp/robolectric-workspace-home.init.gradle`

| Module | Tests | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| recognition-domain | 10 | 0 | 0 | 0 |
| recognition-runtime | 106 | 0 | 0 | 0 |
| application-core | 126 | 0 | 0 | 0 |
| waterlight-renderer | 64 | 0 | 0 | 0 |
| recognition-ui | 289 | 0 | 0 | 0 |
| recognition-result-components | 0 (NO-SOURCE) | 0 | 0 | 0 |
| recognition-result-ui | 20 | 0 | 0 | 0 |
| app | 126 | 0 | 0 | 0 |
| **Total** | **741** | **0** | **0** | **0** |

Lint: `:app:lintDebug` PASS, 0 errors, 40 warnings; no warning points to a production file changed in this Work. Final source SHA APK assembly: PASS (see APK_BUILD_INFO). API36, Android Instrumentation execution and physical device tests were intentionally NOT_RUN per contract.
