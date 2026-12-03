# V1.4 Work Final Report

Task: `YUJIAN_26KF_REAL_RECOGNITION_MASK_FISHPATH_RESULT_E2E_P0_V1_4`
Product fix: `5eb88060e88cd652c84f6d481201acba4841c0a3`
Added regression checks: `aff952a120c1b668ea8b4b1575fb888d7eb0955a`
Parent: V1.3 remains P6 / RUNNING; Goal V1.0 remains ACTIVE.

## Status

V1.4 remains **IN_PROGRESS / BLOCKED**, not product PASS. No uninterrupted real-photo model-to-Result run or GPU/device evidence has been observed for this Work. The installed-app API36 flow, physical Huawei acceptance, historical replay and five actual model attempts remain unrun.

## Verified progress

- V1.4 registration Admission passed on registration source `4ecae86a54a422fca19093d3d6d3e1dce122acc2`, Run 47015917850.
- Audited all inherited P0-01 through P0-12 against Main production sources and reused already-present fixes where source/tests support them.
- Fixed P0-02 at `5eb88060e88cd652c84f6d481201acba4841c0a3`: direct or nested `SlimSamModelException` metadata now survives the Attempt boundary, including typed error, stage, message, tensor metadata, cause and stack. Untyped failures keep their generic fallback. Two focused failure-cause tests were added.
- Android CI Run 47019056253 completed **SUCCESS** at exact 5eb source. All-module JVM tests, Camera harness, AndroidTest APK compilation, Debug assembly, model/asset/tensor verification, lint and Release Kotlin passed. The run metadata does not provide an exact JVM count.
- Run 47019056253 uploaded the exact-source Debug APK, runtime APK pair, Full-Surface APK, Recognition Processing QA APK and compiler diagnostics. API36/runtime jobs were **SKIPPED**.
- That source checkout did not contain this V1.4 report directory. The guarded package step therefore skipped Delivery ZIP creation; upload, GitHub redownload and readback were also skipped. A new exact-Main CI run is required after these reports are included.
- Added test source commit `aff952a120c1b668ea8b4b1575fb888d7eb0955a`: N16 changed-geometry rejection by the real Result Consumer, N18 static Result species-name retention, and N20 GL-host stop-after-release instrumentation. These checks await exact-source CI; N20 awaits API36 execution.
- The first exact-source Admission Run 47019056238 failed because WES.source_sha lagged the product commit. Local full Admission reproduced the provenance mismatch. Failure Gate id `a1b24b066cc5590a3740` records attempt 1. The retry checkpoint binds WES, Project Master execution baseline, and current exact-head tests to aff952; the product implementation parent is 5eb. Fresh Admission is pending.

## Open gates

- B010 OPEN: the three original recognition Evidence ZIPs and `299389.mp4` are absent. Historical replay and the historical Mask baseline remain blocked.
- B011 AUTH_REQUIRED: shared Chrome shows the GitHub Sign in wall. No UI dispatch was submitted. The required workflow input is `run_recognition_result_handoff=true`; the physical job is `recognition-result-handoff-api36-physical` on `[self-hosted, yujian-android]`.
- No API36 runtime, GPU pixel/PixelCopy receipt, native memory attribution, three historical failure replays, five actual attempts or Huawei CMS-AL20 / Android 16 acceptance has been produced.
- The 20-case negative suite remains BLOCKED / INCOMPLETE; see FULL_FLOW_INTEGRATION_REPORT.md for the exact N01–N20 coverage map.

## Acceptance decision

Do not treat CI success, APK generation, deterministic fixtures or skipped jobs as the end-to-end goal. Continue from the latest Main source. V1.4 and Goal V1.0 remain active until the real product gates pass or a verified external blocker requires owner action.
