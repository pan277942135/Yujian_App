# V1.4 Evidence Index

## Current checkpoint — 2026-12-03

The frozen runtime candidate remains source `3f45dac423947120a12709df9d41a11f01f456fe`, CI Run `47026650336`, Artifact `15682369566`. The App APK is verified at 200151991 bytes / SHA-256 `125e86f388484993e0ddd18ddd9d6c95f2efa6e7ef2984043b6a1b709b50e0ce`. Artifact ZIP API metadata is 200666715 bytes / SHA-256 `89d7fc45fea21767f484df1b3b67c98fd2ffb37ccf8f7ae475794096fc859b22`; actual ZIP bytes and AndroidTest APK SHA/size are not available locally. The original CI staged both APKs and uploaded the same-build pair but skipped API36 runtime.

Work-side client commit `1509b7c33bd6f4e1263121d5cef4c82f9da0e8b5` adds locally verified ZIP and Library chunk-manifest inputs. Targeted checks passed 11/11, Admission Run `47051101244` passed, and Android CI Run `47051101230` passed build/tests/package/readback. Those CI outputs were not substituted for the locked original artifact.

The first fixed UI test was not submitted. A current unauthenticated probe to the existing Runner HTTPS 8443 route returned proxy `CONNECT 403`; the environment has no configured Tailscale route, Runner egress/TCP grant, QA token binding/Vault reference, or outbound VM deployment identity. The hostname-only egress interface cannot express the authorized 8443-only rule, so no broader grant was requested. Runner 0.1.3 remains package-verified but undeployed. Job ID: `NOT_CREATED`; Result JSON/Evidence ZIP: `NONE`. Detailed receipt: `API36_RUNNER_PREFLIGHT_2026-12-03.json`.

R2 remains a historical V1.3 pre-install blocker record. Its R2 status correction preserves the fact that historical blocker ZIP/SHA256SUMS files are absent in the current checkout; it is not evidence for the V1.4 test.

## Historical V1.4 registration and source notes

The following rows preserve earlier design, JVM and artifact observations. Current execution truth is the checkpoint above and the detailed runtime receipt.

| Evidence | File | Current status |
|---|---|---|
| Final task status | WORK_FINAL_REPORT.md | BLOCKED before original artifact verification and Runner job submission; Goal V1.0 ACTIVE |
| Source and provenance | SOURCE_LOCK_REPORT.md | Product source 5eb; regression source aff952; Work client 1509; exact Admission/Android CI passed on Work client commit |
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
| JVM and Android tests | UNIT_TEST_REPORT.md | Android CI 47051101230 passed exact Work client build/tests/AndroidTest compile; local Work client checks 11/11; device runtime not run |
| API36 | API36_RUNTIME_REPORT.md, API36_RUNNER_PREFLIGHT_2026-12-03.json | NOT_STARTED; no Job ID, route preflight CONNECT 403, original Test APK bytes/hash unavailable |
| Native memory | NATIVE_MEMORY_REPORT.md | NOT_RUN |
| APK identity | APK_BUILD_INFO.txt | Original candidate App APK hash/bytes verified; AndroidTest APK hash/bytes not read; no other build substituted |
| Delivery package | APK_BUILD_INFO.txt | Work client commit 1509 Delivery ZIP readback passed; original Run 47026650336 pair ZIP remains unavailable locally |
| Report checksums | SHA256SUMS.txt | Regenerated after final report edits; covers all report files except itself |

Raw runtime outputs including model inference trace, Mask JSON/PNG, result handoff trace, GPU/PixelCopy receipts, Native memory report and Evidence ZIP were not generated. Skipped jobs and uploaded APK metadata are not runtime or readback evidence.
