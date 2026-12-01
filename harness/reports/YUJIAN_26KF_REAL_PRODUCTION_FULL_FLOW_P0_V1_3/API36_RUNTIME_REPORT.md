# API36 Runtime Report

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **NOT_RUN_PENDING_EXACT_HEAD_PHYSICAL_WORKFLOW**

Local preflight: no `adb`, Android emulator executable, `/dev/kvm`, or attached API36 device was available in this workspace. No model inference or instrumentation test ran locally. The registered physical-device workflow uses `[self-hosted, yujian-android]`.

Workflow dispatch Run `46698534886` initially targeted stale SHA `1a675d9cc3b94c5e2e8825ad04e2d27baa3d8ccd`. It was canceled while the build job was still running, before the physical-device job began, because the same SHA had a failing ZIP-packaging gate. No device job or instrumentation ran. A fresh dispatch against the corrected final Main SHA is pending. The build/asset checks are not API36 runtime results. Until exact-source installation, instrumentation, model receipts and evidence bundle complete, API36 status is NOT_RUN/BLOCKED_INFRA, never PASS.
