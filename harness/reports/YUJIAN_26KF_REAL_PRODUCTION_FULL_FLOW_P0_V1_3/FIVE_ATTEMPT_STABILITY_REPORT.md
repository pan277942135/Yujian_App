# Five Attempt Stability Report

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **BLOCKED_DEVICE_AND_HISTORICAL_INPUTS**

No five-round production recognition sequence was run. The current workspace has no adb, Android emulator, `/dev/kvm`, or connected API36/physical device. The supplied historical photo/video evidence is also missing.

Attempt isolation, stale receipt rejection, one-shot branch admission, recreation and deadline behavior have JVM coverage, but these do not establish repeated native session safety or result stability. No five APK sessions, model output comparison, memory samples, crash/ANR data, or 1000 ms render stability windows were generated.
