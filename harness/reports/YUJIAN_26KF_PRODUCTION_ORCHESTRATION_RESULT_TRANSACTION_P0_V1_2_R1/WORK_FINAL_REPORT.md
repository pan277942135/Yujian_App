# Work P0 V1.2 R1 Final Report

**Task:** `YUJIAN_26KF_PRODUCTION_ORCHESTRATION_RESULT_TRANSACTION_P0_V1_2_R1`
**Repository / branch:** `pan277942135/Yujian_App` / `main`
**V1.2 product parent:** `400c614f62adf562e40693371732cf51faab8340`
**R1 product commit:** `17a29a990a25b590ca7f7e61946172eae629456d` (parent checkpoint `23797337ee2e55bde1db1f33c7b886a5bf8f6b5b`)
**Validated Main checkpoint:** `f2d3316f86fd7b0a4adccf84c6d8bfffdac9e5c9`
**Status:** `CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST`. The product-source build, local regression and package integrity gates passed. Control Plane Admission and Android CI also passed at the exact validated checkpoint. A following state/report-only checkpoint records the final evidence; it does not change production source.

## Inherited V1.2 work

R1 retains the V1.2 production `RecognitionFullFlowOrchestrator`, Result two-end transaction and compensation, complete positive-flow integration harness, N01–N12 same-Consumer negatives, Classifier/Encoder barrier, Decoder admission rules, five-Attempt isolation and Result stage/owner-transfer contracts.

## R1 production changes

- Added `RecognitionDeliveryMode` and truthful schema-v2 `STATIC_RESULT` snapshots while preserving strict `FULL_REVEAL` and `ORB_ONLY` contracts.
- Routed delivery decisions and asynchronous session/gate changes through the existing `RecognitionFullFlowOrchestrator` reconcile path.
- Kept the single `RecognitionGateDeadlineTracker`; PStar and selected OrbOnly expiries use receipt-backed terminal state and static fallback while the shared 60,000ms Attempt deadline remains unchanged.
- Retained `RecognitionAttemptRuntimeViewModel` across Activity Recreation so SessionStore, Controller, Orchestrator and original deadlines remain one owner graph.
- Added independent R1 D01–D12 coverage. Existing Result transaction code and V1.2 N01–N12 stay on the same production Consumer and coordinator.
- Did not change model weights or hashes, tensor contracts, preprocessing or postprocessing, native thread or memory settings, the 13 stages, 6,000ms scene budget or 60,000ms Attempt deadline.

## Business and failure evidence

- The positive full-flow integration covers photo identity and geometry, Detector, concurrent Classifier and Vision Encoder, Decoder admission, trusted mask/contour/PStar/FishPath, Contour A/B/C, 1,000ms stability, Orb/Glyph/name reveal, Result handoff, owner transfer and stable Result using the production logic owners.
- The `recognition-ui` JVM suite passed all D01–D12 and N01–N12 cases. Snapshot tests verify delivery contracts and shared Store Result route attachment. Transaction tests exercise both endpoints and compensation behavior.
- All fixture observations are labelled `TEST_FIXTURE`; they do not claim Native model inference, physical frames or rendered-device evidence.

## Local validation and artifacts

- Eight-module JVM regression on the exact implementation bytes: **741 passed, 0 failures, 0 errors, 0 skipped**. `recognition-result-components` was `NO-SOURCE`.
- `:app:lintDebug`: **PASS**, 0 errors and 40 warnings; no warning points to changed production files.
- `:app:assembleDebug` after product commit `17a29a99…`: **PASS**. Package, version and signer were checked; all 12 frozen model/metadata assets extracted from the APK match the Source Lock.
- APK `YuJian_P0_V1_2_R1_Debug_17a29a99.apk`: **200,409,482 bytes**, SHA256 `fa6b9fc81101387cfb55722f1f74f5adaac66e04711e8d77808a72d107bd8516`.
- Delivery ZIP contains the APK and the 25 required report/checksum files. ZIP integrity, all manifest entries and byte-for-byte embedded APK equality passed locally.

## GitHub exact-head validation and delivery

- Product commit `17a29a990a25b590ca7f7e61946172eae629456d` was pushed to Main by ordinary fast-forward.
- Android CI Run `46631936355` passed on exact Main checkpoint `f2d3316f86fd7b0a4adccf84c6d8bfffdac9e5c9`: full source-module JVM tests, AndroidTest APK compilation, Debug APK assembly, packaged resource/model checks, Lint, Release Kotlin compilation and artifact upload all succeeded. API36, instrumentation, physical-device and visual jobs were skipped by the R1 contract.
- Control Plane Admission Run `46631936386` passed on the same exact checkpoint. The earlier Admission attempt `46627067074` failed because Work State still referenced the old source; the state-only recovery checkpoint corrected that provenance.
- Downloadable APK artifact: [GitHub Actions artifact 15479947854](https://github.com/pan277942135/Yujian_App/actions/runs/46631936355/artifacts/15479947854). Artifact name: `YuJian-debug-f2d3316f86fd7b0a4adccf84c6d8bfffdac9e5c9-MODEL_CROP_M1_v0.2`; archive size 196,121,058 bytes. GitHub artifact metadata is readable, but artifact-byte readback returned HTTP 403, so no inner APK hash equality is claimed.
- GitHub Release/tag was **not created**; N009 remains controlling.
- The designated task output directory is absent and the root mount is read-only. The ZIP was verified locally but could not be attached from this environment. The APK is available through the GitHub Actions artifact above.

## Explicitly unverified

API36 Emulator execution, Android Instrumentation execution, physical-device acceptance, GPU/PixelCopy/visual acceptance and Native-memory acceptance were **NOT RUN**, as required by this Work contract. No device inference, mask, full-flow, Result 13.5 or GPU visual PASS is claimed.
