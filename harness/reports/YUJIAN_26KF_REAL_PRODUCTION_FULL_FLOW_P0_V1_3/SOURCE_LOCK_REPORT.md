# Source Lock Report

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **PASS_LOCAL_SOURCE_SCOPE**

- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`; direct parent checkpoint: `07afbb3f52c19482a113738ff5f4464f8f135a60`.
- Sole product-code parent required by V1.3: V1.2 R1 product `17a29a990a25b590ca7f7e61946172eae629456d`.
- Main branch was at `1a03a037a45ac3b3c23da961eb739adf343b8ddb` when the V1.3 source audit began; `origin/main` matched.
- The V1.3 product commit contains 24 paths across the existing app, application-core, runtime/UI tests and Android artifact workflow. It is an incremental change; no new branch was created.
- Model binaries, classifier class order, release identity, input/output shapes and frozen recognition timing assets were not modified.
- A separate provenance-only validator/test commit `cf14e0ee2f75676052bfbaddcbafdeb99e3e3529` admits this task's required report directory. It does not change product source.
- Local exact-source build exports `BuildConfig.SOURCE_REVISION=94a26d6b38f598eea7f1727ced392265bbfa338e`. The post-build model trace and packaged APK checks matched that SHA.
