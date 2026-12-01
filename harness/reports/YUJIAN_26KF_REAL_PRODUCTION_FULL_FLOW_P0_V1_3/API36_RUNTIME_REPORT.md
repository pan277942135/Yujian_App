# API36 Runtime Report

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Corrected dispatch source checkpoint: `50b549eff694326f85637014c556ae78b4d6a37c`
- Report date: 2026-12-01 UTC
- API36 status: **BLOCKED_BUILD_INFRA_OUT_OF_MEMORY; DEVICE_RUNTIME_NOT_RUN**

## Local preflight

This workspace has no `adb`, Android emulator executable, `/dev/kvm`, or attached API36 device. No local model inference or instrumentation test ran.

## Exact-head Android CI

Control Plane Admission Run `46704410675` passed for Main checkpoint `50b549eff694326f85637014c556ae78b4d6a37c`. Android CI Run `46704410753` succeeded at that exact SHA, including the all-module JVM suite, AndroidTest APK compilation, model/resource checks, lint, Release Kotlin compilation, and delivery artifact uploads. This proves the build/package gates only; it is not device runtime evidence.

## API36 dispatch result

Dispatch Run `46704451852` targeted the same exact Main checkpoint and selected the registered runtime path. The hosted `build` job assembled the Debug APK, then failed at `:application-core:packageDebugAndroidTest` while packaging the AndroidTest APK. The Gradle stack trace ends with `java.lang.OutOfMemoryError: Java heap space` at `NioFileInterceptors.intercept_readAllBytes` / `com.android.zipflinger.BytesSource`. The test APK, packaged-model checks, and later jobs were skipped. The `recognition-result-handoff-api36-physical` job was also skipped because the build dependency failed.

The same AndroidTest APK compile passed in exact-head Android CI Run `46704410753`; the dispatch failure is recorded as hosted build-memory instability, not a source-level test failure and not an API36 runtime result. No KVM classification, emulator/device installation, instrumentation, model execution, GPU receipt, or five-attempt evidence was produced by Run `46704451852`.

## Evidence still required

- The original three Recognition Evidence ZIPs and `299389.mp4` remain unavailable, so historical raw replay and the 77-point Mask baseline are blocked.
- API36 real-model inference, Mask/Contour/FishPath, A/B/C GPU draw receipts, Orb/Glyph pixels, Result runtime, native memory, and five actual attempts remain **NOT_RUN**.
- The Android workflow now has a separate GitHub artifact re-download gate for APK and Delivery ZIP checksums, ZIP manifest, and embedded APK identity. Run `46704410753` predates that gate; consult the subsequent exact-head run for its result.

No Release or Tag was created under N009. Do not promote these build results to `REAL_PRODUCTION_FULL_FLOW_PASS_APK_READY_FOR_FINAL_DEVICE_ACCEPTANCE`.
