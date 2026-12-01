# Evidence Index

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **LOCAL_ARTIFACTS_VERIFIED_REAL_RUNTIME_FILES_NOT_GENERATED**

## Generated and verified for this exact product source

- `APK_BUILD_INFO.txt`, `MODEL_ASSET_MANIFEST.json`, `APK_MODEL_TRACE.json`, and `SHA256SUMS.txt`.
- `UNIT_TEST_REPORT.md`: 751/751 JVM results, lint pass, four-module AndroidTest APK compile.
- Detector receipt, Classifier tensor, branch overlap/Decoder barrier, Gate timing, Orb stage, and STATIC_RESULT name logic evidence is in the test report and source references.
- Local exact-source APK was packaged; package/signature/model/resource checks passed. Delivery ZIP is created separately and byte-checked against this APK.

## Explicitly NOT_GENERATED

| Evidence file/input | Status | Root cause / unblock |
|---|---|---|
| `YuJian_Recognition_Evidence_4adf9e390096.zip` | NOT_GENERATED/NOT_FOUND | Restore the original archive and provenance |
| `YuJian_Recognition_Evidence_a2434864d909.zip` | NOT_GENERATED/NOT_FOUND | Restore the original archive and provenance |
| `YuJian_Recognition_Evidence_f3e96741fa31.zip` | NOT_GENERATED/NOT_FOUND | Restore the original archive and provenance |
| `299389.mp4` | NOT_GENERATED/NOT_FOUND | Restore exact video and source-photo identity |
| Original/processed Mask, metadata and SHA | NOT_GENERATED | No real model run or historical ZIP available |
| Closed contour, PStar, FishPath snapshots | NOT_GENERATED | No trusted Mask result from this APK |
| GPU A/B/C draw receipts and PixelCopy | NOT_GENERATED | No API36/device/GL runtime |
| Orb/Glyph continuous frame or video proof | NOT_GENERATED | No device render run |
| Five-round attempt logs | NOT_GENERATED | No physical/API36 run and missing source photo evidence |
| Java/Native Heap, PSS, RSS, GPU memory samples | NOT_GENERATED | No device/profiler execution |
| API36 instrumentation/runtime ZIP | NOT_GENERATED | Exact-source physical workflow not yet completed |

No empty files or fixture images are presented as substitutes. A CI build artifact is not a real-flow evidence artifact.

## Exact-head CI package attempt

Run `46698477291` on SHA `1a675d9cc3b94c5e2e8825ad04e2d27baa3d8ccd` passed local-independent build/test/resource stages through Release Kotlin compilation, then failed the ZIP step with exit 127 on bare `aapt`. It uploaded neither final Debug APK nor V1.3 Delivery ZIP. Workflow fix `77caee17` passed local execution of the exact extracted packaging step (checksums, ZIP CRC, and embedded APK byte comparison); corrected exact-head CI is pending. This does not establish API36 runtime evidence.
