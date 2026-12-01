# Work P0 V1.3 — Final Report

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **INFRA_BLOCKED_DEVICE_RUNTIME_PENDING**

## Latest exact Main checkpoint

- Main checkpoint `c02bf31a9f38460c6367a173f6a49d73c8c02c49` passed Control Plane Admission Run [46748237066](https://github.com/pan277942135/Yujian_App/actions/runs/46748237066) and Android CI Run [46748237225](https://github.com/pan277942135/Yujian_App/actions/runs/46748237225). CI passed 751 all-module JVM tests, Camera runtime harness, Debug/AndroidTest packaging, model/resource/tensor checks, lint, Release Kotlin and Delivery ZIP validation.
- GitHub re-download/readback passed for APK artifact [15543265564](https://github.com/pan277942135/Yujian_App/actions/runs/46748237225/artifacts/15543265564): `YuJian_P0_V1_3_26KF_Debug_c02bf31a.apk`, 200,151,583 bytes, SHA256 `3c088e01e6438e6717a63545654717da9d2659f50c81f9d686b6a132c7fbb7e1`; and Delivery ZIP artifact [15540894854](https://github.com/pan277942135/Yujian_App/actions/runs/46748237225/artifacts/15540894854): `YuJian_P0_V1_3_26KF_Delivery_c02bf31a.zip`, 196,005,159 bytes, SHA256 `977314996178f12c240d9a6b501266d8f199ff480deb84b95b69ae789b3c3c08`. ZIP manifest/CRC passed and embedded APK matched byte-for-byte. Remote readback record: artifact `15543495258`.
- API36 retry Run `46752111001` passed AndroidTest packaging and APK/ZIP readback, repairing the earlier ZipFlinger heap failure. Follow-up dispatches `46753707577` and `46755274292` also built successfully, but all three skipped `recognition-result-handoff-api36-physical` because the requested boolean was not observed. The GitHub browser currently requires sign-in before an authenticated UI dispatch can be attempted. No workflow or production source change was made.

## Outcome

All local deterministic logic/build gates passed, and the exact product-source Debug APK was built and verified. The task is **not overall PASS**. The required original evidence ZIPs and `299389.mp4` are unavailable, and no local API36 device/emulator is attached. Real model execution, GPU PixelCopy/render receipts, historical replay, native-memory measurements, and five actual recognition attempts therefore remain BLOCKED or NOT_RUN.

## Completed

- Source audit and incremental production changes on Main. V1.2 R1 remains the sole product parent.
- Eight-module JDK 17 JVM regression: 751 passed; 0 failed, 0 errors, 0 skipped.
- `:app:lintDebug`: PASS. AndroidTest APK compile: PASS for application-core, waterlight-renderer, recognition-ui, and app.
- Classifier Tensor binding, model assets, capture rasters, Orb resource/profile, and module-boundary checks: PASS.
- Exact product-source APK: `YuJian_P0_V1_3_26KF_Debug_94a26d6b.apk`, 200,151,583 bytes, SHA256 `df34d15bdf100473e2d8298c9034d06d74a025bb20a75fa2ba9db2351e8c9409`.
- Package, version, certificate, SourceRevision, detector/classifier/encoder/decoder asset identity, tensor contract, launcher icon, and APK asset checks: PASS.

## Exact-head CI, artifacts, and readback

- Initial exact-head Android CI Run `46698477291` at Main SHA `1a675d9cc3b94c5e2e8825ad04e2d27baa3d8ccd`: Control Plane Admission Run `46698477016` passed. JVM, Camera runtime harness tests, Debug/AndroidTest APK builds, packaged asset/model checks, lint, and Release Kotlin compile passed. The Delivery ZIP step then failed with exit code 127 because it called bare `aapt`, which is not on the runner PATH; no installable Debug APK or V1.3 Delivery ZIP artifact was uploaded in that run. The Actions log download endpoint returned Forbidden, so the failure classification uses the job step/exit annotation and the checked-in workflow command.
- Workflow fix commit `77caee17` resolves `aapt` beside the already pinned `YUJIAN_AAPT2` binary. The extracted exact packaging step was syntax-checked and run locally against the product-source APK: package metadata was read, all root/report checksums passed, ZIP CRC passed, and the embedded APK matched byte-for-byte.
- Corrected exact Main checkpoint `50b549eff694326f85637014c556ae78b4d6a37c`: Control Plane Admission Run `46704410675` and Android CI Run `46704410753` both passed. The Android CI run completed all-module JVM tests (751), Camera runtime harness tests, Debug and AndroidTest APK builds, model/resource/package checks, lint, Release Kotlin compilation, ZIP integrity checks, and artifact uploads.
- The standalone APK artifact is [Run 46704410753 / artifact 15520150915](https://github.com/pan277942135/Yujian_App/actions/runs/46704410753/artifacts/15520150915); its downloaded bundle contains `YuJian-debug.apk` plus model provenance. The byte-identical APK inside the Delivery ZIP is named `YuJian_P0_V1_3_26KF_Debug_50b549ef.apk`. CI recorded the APK as 200,151,575 bytes with SHA256 `1fd1f16237ee7e502b4612d3f6d6726ca76ffe003608dfb8001c7589eef931b1`. GitHub's enclosing Actions archive is 196,148,360 bytes with archive digest `d5ab1d85edace27f6b31868e5fd7deefadc28de59c04abbc71c9523e6656873f`.
- The V1.3 Delivery ZIP artifact is [Run 46704410753 / artifact 15520125960](https://github.com/pan277942135/Yujian_App/actions/runs/46704410753/artifacts/15520125960). Its enclosing Actions archive is 196,049,707 bytes with archive digest `1918ffd05e7f6588fdf7fd78d209cd4d17606b7f6fdb139b8a168a9e3ba1d519`; that is the outer artifact digest, not the inner Delivery ZIP digest.
- Direct workspace readback of these C5 artifacts was blocked because GitHub redirects to `productionresultssa16.blob.core.windows.net`, which is outside the environment's enforced network allowlist; the environment change request was canceled. No inner Delivery ZIP hash or independent workspace download is claimed for C5. The Android workflow now contains separate GitHub artifact re-download steps that validate both inner files, SHA256/size, the Delivery ZIP manifest, and byte identity between standalone and embedded APK. The extracted verification script passed `bash -n` and a local simulation against the existing product-source APK/ZIP; that simulation validates the step logic but is not a GitHub readback.
- No Release or Tag was created under N009.

## Required items still blocked

- Historical three-run replay and same-photo 77-point Mask baseline: BLOCKED (original evidence files missing).
- API36 dispatch Run `46704451852` targeted exact Main checkpoint `50b549eff694326f85637014c556ae78b4d6a37c`. Its build failed at `:application-core:packageDebugAndroidTest` with `java.lang.OutOfMemoryError: Java heap space` in Android ZipFlinger (`NioFileInterceptors.intercept_readAllBytes` / `BytesSource`). The API36 physical job and all runtime steps were skipped. This is a hosted build-memory failure, not a runtime PASS or an API36 model result.
- API36 model run, GPU A/B/C render receipts, Orb/Glyph pixel evidence, and native memory: NOT_RUN. Build/package OOM was repaired at C8; an authenticated UI dispatch that starts the physical job and an available API36 runner are still required.
- Five-round device stability: BLOCKED; a successful real end-to-end run has not been established.

Final contract state: `INFRA_BLOCKED_DEVICE_RUNTIME_PENDING`. See `EVIDENCE_INDEX.md` for exact absent inputs and the unblock action.
