# Evidence Index

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **C8_EXACT_HEAD_BUILD_AND_REMOTE_READBACK_PASS; API36_PHYSICAL_RUNTIME_NOT_RUN; HISTORICAL_INPUTS_MISSING**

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

## Exact-head CI package and artifacts

### Latest verified Main checkpoint C8

- Exact Main SHA `c02bf31a9f38460c6367a173f6a49d73c8c02c49` passed Control Plane Admission Run [46748237066](https://github.com/pan277942135/Yujian_App/actions/runs/46748237066) and Android CI Run [46748237225](https://github.com/pan277942135/Yujian_App/actions/runs/46748237225). The CI passed 751 JVM tests, Camera runtime harness, Debug/AndroidTest packaging, model/resource/tensor checks, lint, Release Kotlin and Delivery ZIP validation.
- APK artifact [15543265564](https://github.com/pan277942135/Yujian_App/actions/runs/46748237225/artifacts/15543265564): `YuJian_P0_V1_3_26KF_Debug_c02bf31a.apk`, 200151583 bytes, SHA256 `3c088e01e6438e6717a63545654717da9d2659f50c81f9d686b6a132c7fbb7e1`.
- Delivery ZIP artifact [15540894854](https://github.com/pan277942135/Yujian_App/actions/runs/46748237225/artifacts/15540894854): `YuJian_P0_V1_3_26KF_Delivery_c02bf31a.zip`, 196005159 bytes, SHA256 `977314996178f12c240d9a6b501266d8f199ff480deb84b95b69ae789b3c3c08`. ZIP manifest/CRC passed and embedded APK matched byte-for-byte. GitHub re-download record artifact `15543495258` passed.
- API36 dispatch `46752111001` fixed the earlier package OOM and passed build/readback; follow-up dispatches `46753707577` and `46755274292` also completed build, but all three skipped the physical job. The authenticated GitHub UI dispatch remains pending because the browser session shows Sign in. No source/workflow change was made.

- The first exact-head Android CI Run `46698477291` on `1a675d9cc3b94c5e2e8825ad04e2d27baa3d8ccd` failed the Delivery ZIP step with exit 127 (`aapt` missing from PATH). Workflow fix `77caee17` derives `aapt` from the pinned `YUJIAN_AAPT2` path; its extracted step passed local ZIP, SHA manifest, and embedded APK checks.
- Corrected checkpoint `50b549eff694326f85637014c556ae78b4d6a37c` passed Control Plane Admission Run `46704410675` and Android CI Run `46704410753`. The Android CI run passed 751 JVM tests, Camera runtime harness tests, Debug/AndroidTest APK compilation, packaged model/resource checks, lint, Release Kotlin compilation, and artifact upload.
- The standalone APK artifact contains `YuJian-debug.apk` plus model provenance: [GitHub artifact 15520150915](https://github.com/pan277942135/Yujian_App/actions/runs/46704410753/artifacts/15520150915). CI records the APK bytes also included in the Delivery ZIP as `YuJian_P0_V1_3_26KF_Debug_50b549ef.apk`, `200151575` bytes, SHA256 `1fd1f16237ee7e502b4612d3f6d6726ca76ffe003608dfb8001c7589eef931b1`. The enclosing Actions artifact archive is `196148360` bytes; its digest is `d5ab1d85edace27f6b31868e5fd7deefadc28de59c04abbc71c9523e6656873f`.
- Delivery ZIP artifact: [GitHub artifact 15520125960](https://github.com/pan277942135/Yujian_App/actions/runs/46704410753/artifacts/15520125960). The enclosing Actions archive is `196049707` bytes; its digest is `1918ffd05e7f6588fdf7fd78d209cd4d17606b7f6fdb139b8a168a9e3ba1d519`. This is the outer artifact archive digest; the inner Delivery ZIP SHA/size was not independently read back for this run.
- A direct workspace download of these two large artifacts was denied after GitHub redirected to `productionresultssa16.blob.core.windows.net`, which is absent from the enforced network allowlist. The environment grant request was canceled. The Android workflow now re-downloads both artifacts inside GitHub Actions, verifies their byte counts and SHA256 values against the staged files, checks the ZIP manifest, and compares standalone APK bytes to the embedded APK. The extracted check script passed syntax validation and a local APK/ZIP simulation; neither is claimed as remote readback.

## Historical exact-head API36 dispatch

Dispatch Run `46704451852` on the same checkpoint `50b549eff694326f85637014c556ae78b4d6a37c` failed at `:application-core:packageDebugAndroidTest` with `java.lang.OutOfMemoryError: Java heap space` in Android ZipFlinger. The physical API36 job and subsequent runtime steps were skipped. No model/GPU/runtime evidence is implied by the passing Android CI build.

The required original evidence ZIPs and `299389.mp4` remain absent. Historical replay, five real attempts, API36 model execution, GPU receipts, Orb/Glyph pixels, and native-memory acceptance are still blocked or not run.
