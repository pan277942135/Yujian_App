# P0 Root Cause Matrix

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **PARTIAL_SOURCE_CONFIRMED_RUNTIME_BLOCKED**

Raw historical logs were unavailable, so the original three attempts' FIRST_FAILURE and per-run root cause cannot be confirmed. “Source finding” below is limited to directly observed code behavior and deterministic regressions; it does not claim a historical device diagnosis.

| P0 | Supplied symptom | Source-level finding/change | Deterministic evidence | Runtime status |
|---|---|---|---|---|
| 01 Detector ordering | Detector READY arrived after SlimSAM began | Pipeline now carries the exact DetectorRun into OUTLINE; the active Attempt stores a validated receipt and accepts the Controller gate synchronously before crop/Classifier dispatch | `productionDetectorAcceptanceRecordsReceiptAndOpensControllerGate`; stale/unmatched output negative | Logic PASS; historical/device replay BLOCKED |
| 02 exception flattening | SlimSAM errors lost native cause | Failure result retains exception class, bounded cause summary and stack trace | `slimSamFailureEvidenceRetainsTheOriginalExceptionCauseAndStack` | Logic PASS; actual ONNX error cause NOT_RUN |
| 03 early Anchor | Real measurement preceded Gate arm by 34/36 ms | Explicit layout-measurement kind is allowed only for Geometry/Anchor; original measuredAt is preserved while acceptedAt must be after arm and before deadline | G15 verifies 34 ms and 36 ms; render Gate rejects layout receipt | Logic PASS; device replay BLOCKED |
| 04 Geometry version 0 | Historical Geometry receipt reported version 0 | Existing scene geometry identity remains part of producer receipt; this delta preserves the immutable measurement timestamp and prevents treating layout data as a render receipt | Gate-order regressions pass | Historical first cause NOT_CONFIRMED; device BLOCKED |
| 05 Mask/Contour | SlimSAM failed; no mask/contour | Decoder call now requires current Attempt identity, verified Classifier receipt, ready Encoder branch, hashed embedding/prompt and ready Decoder session before native call | Decoder barrier, stale evidence and branch failure tests | Real Encoder/Decoder/Mask NOT_RUN |
| 06 FishPath | No accepted path | V1.2 R1 dual-endpoint path ownership retained; current full-flow logic tests cover commit/identity contracts | Full module suite PASS | Real mask-to-path unavailable; BLOCKED |
| 07 A/B/C renderer | No frame receipts | No GPU success inferred from source/tests; existing renderer receipt path remains guarded | JVM contract tests only | GPU/PixelCopy NOT_RUN |
| 08 Orb completion | Completion hard-coded to zero | Completion follows authoritative stage and ORB_TO_NAME progress | Orb stage helper and visibility tests in 751-test suite | Pixel animation NOT_RUN |
| 09 Chinese Glyph | No actual Glyph draw observed | Existing Glyph/result flow remains; no new evidence proves a device draw | JVM logic only | Glyph pixels NOT_RUN |
| 10 STATIC_RESULT name | Name held until reveal handoff | STATIC_RESULT now releases species name while pending/full/orb-only behavior remains governed by existing policy | `RecognitionResultNameVisibilityTest` in full suite | Logic PASS; screen rendering NOT_RUN |
| 11 Result handoff mode | Delivery branch risk | Existing FULL_REVEAL/ORB_ONLY/STATIC_RESULT orchestration and transaction contracts retained; no device handoff claimed | Full-flow/transaction JVM tests in complete run | Runtime NOT_RUN |
| 12 test vs production timing | JVM did not establish real Compose/model scheduling | Added identity-causal branch boundary and decoder barrier tests; they prove logical ordering, not native/GPU scheduling | 751 JVM tests PASS | Real production trace BLOCKED |

No historical row is marked runtime PASS. See replay and runtime reports for unblock requirements.
