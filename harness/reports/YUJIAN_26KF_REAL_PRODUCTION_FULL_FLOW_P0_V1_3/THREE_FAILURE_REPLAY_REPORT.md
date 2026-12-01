# Three Historical Failure Replay Report

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **BLOCKED_RAW_EVIDENCE_MISSING**

Required inputs `YuJian_Recognition_Evidence_4adf9e390096.zip`, `YuJian_Recognition_Evidence_a2434864d909.zip`, `YuJian_Recognition_Evidence_f3e96741fa31.zip`, and `299389.mp4` were not present in the mounted workspace and were not found in matching repository Actions/Release metadata during the registered source-lock investigation.

No raw JSONL, logcat, timeline, original photo SHA, Mask, contour, FishPath, GPU trace or video frame from those runs was available. The known descriptions in the supplied task are retained as unverified history; no replay was run and no exact historical root cause is marked confirmed.

Unblock: restore each original file with provenance and hashes; compare the original photo SHA; then replay the raw first-failure order without substituting another image.
