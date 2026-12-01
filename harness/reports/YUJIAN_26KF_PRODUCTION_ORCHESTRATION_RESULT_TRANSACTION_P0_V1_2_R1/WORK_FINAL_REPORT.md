# Work P0 V1.2 R1 Final Report

**Task:** `YUJIAN_26KF_PRODUCTION_ORCHESTRATION_RESULT_TRANSACTION_P0_V1_2_R1`
**Repository / branch:** `pan277942135/Yujian_App` / `main`
**V1.2 product parent:** `400c614f62adf562e40693371732cf51faab8340`
**R1 product commit:** `17a29a990a25b590ca7f7e61946172eae629456d` (parent checkpoint `23797337ee2e55bde1db1f33c7b886a5bf8f6b5b`)
**Status:** Product-source Android CI and all local code/build gates PASS. Run `46627067087` passed on exact product SHA `17a29a990a25b590ca7f7e61946172eae629456d`. Initial Control Plane Admission Run `46627067074` failed on stale Work State provenance; a state-only Main recovery checkpoint is being prepared and must pass exact-head Admission/CI before overall closure.

## Inherited V1.2 work

The V1.2 production Orchestrator, Result two-end transaction/compensation, full-flow integration harness, N01-N12 same-Consumer negatives, model parallel barrier, Decoder prerequisites, five-Attempt isolation and Result stage/owner-transfer contracts were retained. R1 reused these owners and boundaries.

## R1 changes

- Added `RecognitionDeliveryMode` and `STATIC_RESULT` as a truthful schema-v2 snapshot outcome. Preserved existing strict FULL_REVEAL and ORB_ONLY validation.
- Routed delivery decisions and asynchronous session/gate updates through the existing `RecognitionFullFlowOrchestrator` reconcile path.
- Kept the single `RecognitionGateDeadlineTracker`; PStar and selected OrbOnly expiries use receipt-backed terminal state and static fallback while the shared 60,000ms Attempt deadline remains unchanged.
- Retained `RecognitionAttemptRuntimeViewModel` across Activity Recreation so SessionStore, Controller, Orchestrator and original deadlines are not recreated as a second owner graph.
- Added independent R1 D01-D12 coverage. Result transaction code and V1.2 N01-N12 remain on the same production Consumer and coordinator.
- No model weights, model hashes, tensor contracts, preprocess/postprocess, native thread/memory settings, 13 stages, 6,000ms scene budget or 60,000ms Attempt deadline were changed.

## Local validation

- Main Admission before implementation: PASS at checkpoint `23797337ee2e55bde1db1f33c7b886a5bf8f6b5b`.
- Eight-module JVM regression on the exact implementation bytes: 741 passed, 0 failures, 0 errors, 0 skipped; `recognition-result-components` is `NO-SOURCE`.
- `:app:lintDebug`: PASS, 0 errors, 40 warnings; no warning points to changed production files.
- `:app:assembleDebug` after product commit `17a29a99…`: PASS. Package/version/signature checked; all 12 frozen model/metadata assets extracted from the APK match Source Lock SHA256.
- APK: `YuJian_P0_V1_2_R1_Debug_17a29a99.apk`; 200,409,482 bytes; SHA256 `fa6b9fc81101387cfb55722f1f74f5adaac66e04711e8d77808a72d107bd8516`.
- Delivery ZIP internal APK equality and checksum verification pass locally. GitHub Actions debug APK artifact `15477623421` exists (archive 196,121,509 bytes); independent readback was blocked by HTTP 403, so no remote APK-byte equality is claimed. Final state-checkpoint SHA and checks remain pending.

## Business and failure evidence

- The positive full-flow integration traverses photo identity/geometry, Detector, concurrent Classifier and Vision Encoder, Decoder admission, trusted mask/contour/PStar/FishPath, Contour A/B/C, 1,000ms stability, Orb/Glyph/name reveal, Result handoff, owner transfer and Result stable using the production logic owners.
- D01-D12 and N01-N12 passed in the `recognition-ui` JVM suite. D01/D02/D05 verify snapshot contracts and shared Store Result route attachment. Transaction tests verify real two-endpoint state and compensation behavior.
- All fixture observations are labelled `TEST_FIXTURE`; no Native model inference or physical frame/render evidence is implied.
- API36 Emulator, Android Instrumentation execution, physical-device, GPU, PixelCopy/visual and Native-memory acceptance were NOT_RUN, as required by this Work contract.

## GitHub and delivery

- Product commit `17a29a990a25b590ca7f7e61946172eae629456d` was pushed by ordinary fast-forward and matched remote `main`.
- Android CI Run `46627067087`: https://github.com/pan277942135/Yujian_App/actions/runs/46627067087, PASS on product SHA; API36 runtime jobs were skipped by the contract marker policy. Debug APK artifact: https://github.com/pan277942135/Yujian_App/actions/runs/46627067087/artifacts/15477623421. The artifact download redirect returned HTTP 403 in this environment.
- Admission Run `46627067074`: https://github.com/pan277942135/Yujian_App/actions/runs/46627067074 (failed at the admission step; GitHub job log endpoint returned Forbidden. The stale `WORK_EXECUTION_STATE.source_sha` has since been identified locally and is being corrected).
- GitHub Release/tag: NOT_CREATED; task addendum explicitly leaves N009 authorization in force. The APK is uploaded through the successful Android Actions artifact after exact-head CI completes, and the direct installable APK/Delivery ZIP are attached in the task output.

The `CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST` status remains pending until corrected Admission and exact-head CI pass on the state/report checkpoint and remote Main SHA is re-read. Delivery ZIP is locally valid but cannot be attached from this execution environment because the required output mount is absent. GitHub Release/tag remains intentionally absent under N009.
