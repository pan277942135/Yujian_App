# Work P0 V1.3 — Final Report

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **INFRA_BLOCKED_DEVICE_RUNTIME_PENDING**

## Outcome

All local deterministic logic/build gates passed, and the exact product-source Debug APK was built and verified. The task is **not overall PASS**. The required original evidence ZIPs and `299389.mp4` are unavailable, and no local API36 device/emulator is attached. Real model execution, GPU PixelCopy/render receipts, historical replay, native-memory measurements, and five actual recognition attempts therefore remain BLOCKED or NOT_RUN.

## Completed

- Source audit and incremental production changes on Main. V1.2 R1 remains the sole product parent.
- Eight-module JDK 17 JVM regression: 751 passed; 0 failed, 0 errors, 0 skipped.
- `:app:lintDebug`: PASS. AndroidTest APK compile: PASS for application-core, waterlight-renderer, recognition-ui, and app.
- Classifier Tensor binding, model assets, capture rasters, Orb resource/profile, and module-boundary checks: PASS.
- Exact product-source APK: `YuJian_P0_V1_3_26KF_Debug_94a26d6b.apk`, 200,151,583 bytes, SHA256 `df34d15bdf100473e2d8298c9034d06d74a025bb20a75fa2ba9db2351e8c9409`.
- Package, version, certificate, SourceRevision, detector/classifier/encoder/decoder asset identity, tensor contract, launcher icon, and APK asset checks: PASS.

## Exact-head CI packaging correction

- Initial exact-head Android CI Run `46698477291` at Main SHA `1a675d9cc3b94c5e2e8825ad04e2d27baa3d8ccd`: Control Plane Admission Run `46698477016` passed. JVM, Camera runtime harness tests, Debug/AndroidTest APK builds, packaged asset/model checks, lint, and Release Kotlin compile passed. The Delivery ZIP step then failed with exit code 127 because it called bare `aapt`, which is not on the runner PATH; no installable Debug APK or V1.3 Delivery ZIP artifact was uploaded in that run. The Actions log download endpoint returned Forbidden, so the failure classification uses the job step/exit annotation and the checked-in workflow command.
- Workflow fix commit `77caee17` resolves `aapt` beside the already pinned `YUJIAN_AAPT2` binary. The extracted exact packaging step was syntax-checked and run locally against the product-source APK: package metadata was read, all root/report checksums passed, ZIP CRC passed, and the embedded APK matched byte-for-byte. A corrected exact-head Android CI retry is pending.
- API36 device runtime remains NOT_RUN; the initial stale-head dispatch was stopped before the physical-device job. No Release or Tag was created.

## Required items still blocked

- Historical three-run replay and same-photo 77-point Mask baseline: BLOCKED (original evidence files missing).
- API36 model run, GPU/A-B/C render receipts, Orb/Glyph pixel evidence, and native memory: NOT_RUN pending an available registered runner/device.
- Five-round device stability: BLOCKED; a successful real end-to-end run has not been established.

Final contract state: `INFRA_BLOCKED_DEVICE_RUNTIME_PENDING`. See `EVIDENCE_INDEX.md` for exact absent inputs and the unblock action.
