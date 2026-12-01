# Geometry and Anchor Gate Report

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **DETERMINISTIC_LOGIC_PASS_DEVICE_GEOMETRY_NOT_RUN**

The tracker now distinguishes `GATE_OUTPUT` from `LAYOUT_MEASUREMENT`. Only PROCESSING_GEOMETRY and ORB_ANCHOR accept cached layout measurements; every receipt still must be accepted after arm, before deadline/current time, with a nonnegative measurement timestamp and matching attempt/geometry/viewport identity. PHOTO_FIRST_FRAME and render receipts reject layout-kind evidence.

The controller carries the producer's original measuredAt for Photo Geometry and ORB Anchor rather than replacing it with callback submission time. G15 covers both 34 ms and 36 ms early measurements and checks that acceptedAt remains post-arm. G06b checks that a layout measurement cannot impersonate a first-frame render receipt.

All affected tests passed within the 751-test suite. The historical Geometry Version=0 event could not be re-read without the original ZIP; exact first cause remains NOT_CONFIRMED. Device layout/anchor measurements and visual acceptance remain NOT_RUN.
