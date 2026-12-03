# V1.4 Evidence Index

Product fix source: `5eb88060e88cd652c84f6d481201acba4841c0a3`. Latest test source: `aff952a120c1b668ea8b4b1575fb888d7eb0955a`. V1.4 registration Admission: Run 47015917850 at exact source `4ecae86a54a422fca19093d3d6d3e1dce122acc2`. Exact product-source Admission Run 47019056238 failed once because WES source SHA lagged; Failure Gate id `a1b24b066cc5590a3740` records attempt 1. Android CI Run 47019056253 completed SUCCESS at exact product source 5eb; its API36/runtime jobs were skipped. Delivery ZIP upload/readback did not run because the report directory was absent from that checkout. A report-aware exact-source CI is pending for the next Main state checkpoint.

| Evidence | File | Current status |
|---|---|---|
| Final task status | WORK_FINAL_REPORT.md | IN_PROGRESS / blockers open |
| Source and provenance | SOURCE_LOCK_REPORT.md | Product source CI pass; latest test-source Admission/CI pending |
| 12 inherited findings | P0_ROOT_CAUSE_MATRIX.md | Audited; runtime not confirmed |
| Production call path | PRODUCTION_CALL_GRAPH.md | Source-level |
| First failure cause | FIRST_FAILURE_CAUSAL_GRAPH.md | P0-02 cause confirmed; no device first-failure trace |
| Model contracts and hashes | MODEL_CAUSAL_EXECUTION_REPORT.md, MODEL_ASSET_MANIFEST.json | Static checks; no model runtime |
| SlimSAM native execution | SLIMSAM_NATIVE_EXECUTION_REPORT.md | NOT_RUN |
| Geometry / anchor | GEOMETRY_ANCHOR_GATE_REPORT.md | JVM source/tests; no device measurement |
| Mask / Contour / FishPath | MASK_CONTOUR_FISHPATH_REPORT.md | NOT_RUN on a real V1.4 photo |
| GPU drawing | GPU_RENDER_RECEIPT_REPORT.md | PixelCopy/GPU receipt NOT_RUN |
| Orb / Glyph | ORB_DISSOLVE_GLYPH_REPORT.md | Component/JVM contracts only; runtime NOT_RUN |
| Modes / Result | RESULT_DELIVERY_MODE_REPORT.md, RESULT_TRANSACTION_REPORT.md | JVM behavior; runtime NOT_RUN |
| Negative cases | FULL_FLOW_INTEGRATION_REPORT.md | N01–N15 tests passed at 5eb; N16/N18/N20 additions await CI; N17/N19 partial; 20-case gate BLOCKED |
| Three historical failures | THREE_FAILURE_REPLAY_REPORT.md | BLOCKED by B010 |
| Five actual attempts | FIVE_ATTEMPT_STABILITY_REPORT.md | NOT_RUN |
| JVM and Android tests | UNIT_TEST_REPORT.md | Android CI 47019056253 passed build/test/compile; latest additions pending |
| API36 | API36_RUNTIME_REPORT.md | BLOCKED by B011 / NOT_RUN |
| Native memory | NATIVE_MEMORY_REPORT.md | NOT_RUN |
| APK identity | APK_BUILD_INFO.txt | Debug and runtime APK artifacts uploaded at 5eb; APK bytes/hash not read back here |
| Delivery package | APK_BUILD_INFO.txt | V1.4 Delivery ZIP absent from Run 47019056253; report-aware packaging/readback pending |
| Report checksums | SHA256SUMS.txt | Regenerated after final report edits; covers all report files except itself |

Raw runtime outputs including model inference trace, Mask JSON/PNG, result handoff trace, GPU/PixelCopy receipts, Native memory report and Evidence ZIP were not generated. Skipped jobs and uploaded APK metadata are not runtime or readback evidence.
