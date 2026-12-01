# Full Module JVM and Android Test Report

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **PASS_LOCAL_JVM_LINT_ANDROIDTEST_COMPILE**

JDK 17 all-module JVM command:

```text
./gradlew -I /tmp/yujian-agp-plugin-map.init.gradle -I /tmp/yujian-robolectric-test-home.init.gradle :recognition-domain:test :recognition-runtime:test :application-core:testDebugUnitTest :waterlight-renderer:testDebugUnitTest :recognition-ui:testDebugUnitTest :recognition-result-components:testDebugUnitTest :recognition-result-ui:testDebugUnitTest :app:testDebugUnitTest --rerun-tasks --console=plain --stacktrace --no-daemon --max-workers=1
```

Result: BUILD SUCCESSFUL, **751 tests / 0 failures / 0 errors / 0 skipped**. Module totals: recognition-domain 10; recognition-runtime 107; application-core 126; waterlight-renderer 64; recognition-ui 296; recognition-result-components 2; recognition-result-ui 20; app 126.

`:app:lintDebug` passed. `assembleDebugAndroidTest` passed for application-core, waterlight-renderer, recognition-ui and app. AndroidTest APK compilation is not a device test and no instrumentation execution is claimed.

## Latest exact Main CI

Android CI Run [46748237225](https://github.com/pan277942135/Yujian_App/actions/runs/46748237225) passed at exact Main SHA `c02bf31a9f38460c6367a173f6a49d73c8c02c49`, including the same 751/751 all-module JVM results, Camera runtime harness, Debug/AndroidTest package checks, model/resource checks, lint and Release Kotlin compile. Its API36 physical job is not part of this ordinary Android CI run; see `API36_RUNTIME_REPORT.md`.
