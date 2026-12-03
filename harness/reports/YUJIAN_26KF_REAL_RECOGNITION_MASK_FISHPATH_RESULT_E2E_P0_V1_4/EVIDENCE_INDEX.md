# V1.4 Evidence Index

## Current checkpoint — R1.2, 2026-12-03

The original Run `47026650336` / Artifact `15682369566` pair remains verified from R1.1; it was not re-extracted or rebuilt. R1.2 is blocked before VM mutation: no management identity is available, the current proxy reports Tailscale disabled, and the required `proxy:8088` TCP connection is refused before CONNECT. `QA_RUNNER_TOKEN` is absent, so no authentication request was sent. P0-04 to P0-06 were not run. Full details: `API36_RUNNER_INFRA_PREFLIGHT_2026-12-03_R1_2.json`.

The named historical `QA_RUNNER_TAILSCALE_CONNECTIVITY_GATE_R1` evidence was not present in the current Cloud diagnostics index. The available QA Platform R1.2 record shows Tailscale ready but endpoint CONNECT/health 503, not a successful TLS/Bearer/device readback. Current R1.2 read-only status and explicit-proxy results take precedence for this Work.

## R1.1 original APK handoff

Original Artifact `15682369566` from Run `47026650336` was recovered using Sediment Library file IDs. Manifest SHA256, each of the 12 chunks, exact reassembly SHA256/size, ZIP CRC, App/Test APK hashes and sizes, embedded SHA256SUMS, and `model_release_contract.build_sha` all pass. Details are in `API36_ARTIFACT_HANDOFF_2026-12-03_R1_1.json`.

App APK: 200151991 bytes / `125e86f388484993e0ddd18ddd9d6c95f2efa6e7ef2984043b6a1b709b50e0ce`. AndroidTest APK: 4664613 bytes / `a49bf6f3af3ce2a94ad410da2251b2630d83ab6862c9e0505202f916e1eb5da8`. Both came from the same original ZIP; no replacement build was used.

Runner 0.1.3 package hashes verify, but VM activation and live health/device/API checks remain unverified. R1.1's unauthenticated HTTPS 8443 probe failed at proxy CONNECT 403 before TLS. No authenticated Runner request was sent. Fixed Job ID is `NOT_CREATED`; AndroidTest is `NOT_STARTED`; Evidence ZIP is `NONE`. The previous `API36_RUNNER_PREFLIGHT_2026-12-03.json` remains a historical pre-Library-handoff snapshot.

R2 remains a historical V1.3 pre-install blocker record. Its correction does not establish V1.4 runtime acceptance.

## Historical V1.4 registration and source notes

The following matrix retains earlier source, design and logic observations. The R1.1 execution status is above.

| Evidence | File | Current status |
|---|---|---|
| Final task status | WORK_FINAL_REPORT.md | Artifact pair verified; R1.2 blocked at P0-01/P0-02; no Job; Goal ACTIVE |
| Source and provenance | SOURCE_LOCK_REPORT.md | Candidate source 3f45 / Run 47026650336 / Artifact 15682369566; R1.2 infra recheck blocked |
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
| JVM and Android tests | UNIT_TEST_REPORT.md | Work client CI 47051101230 and local 11/11 passed; original Test APK verified; device runtime not run |
| API36 | API36_RUNTIME_REPORT.md, API36_RUNNER_INFRA_PREFLIGHT_2026-12-03_R1_2.json | Original pair retained from R1.1; R1.2 stopped before Runner mutation or Job |
| Native memory | NATIVE_MEMORY_REPORT.md | NOT_RUN |
| APK identity | APK_BUILD_INFO.txt | App/Test APK hashes and sizes verified from same original ZIP; no other build substituted |
| Delivery package | APK_BUILD_INFO.txt | Work client commit 1509 Delivery ZIP readback passed; original Run 47026650336 pair locally verified from Library chunks |
| Report checksums | SHA256SUMS.txt | Regenerated after final report edits; covers all report files except itself |

Raw runtime outputs including model inference trace, Mask JSON/PNG, result handoff trace, GPU/PixelCopy receipts, Native memory report and Evidence ZIP were not generated. Skipped jobs and uploaded APK metadata are not runtime or readback evidence.
