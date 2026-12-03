# Source Lock Report

| Field | Locked value |
|---|---|
| Repository / branch | pan277942135/Yujian_App / main |
| Main start for V1.4 | 22b60d3ea0576427b21758d01ee5722505c59e87 |
| V1.4 registration checkpoint | 048314af6a4c56d4685fe90b352a83dfad4df8d2 |
| Product fix source | 5eb88060e88cd652c84f6d481201acba4841c0a3 |
| Latest regression-test source | aff952a120c1b668ea8b4b1575fb888d7eb0955a |
| Parent V1.3 product source | 94a26d6b38f598eea7f1727ced392265bbfa338e |
| Parent V1.3 execution baseline | 5e3da1cf55ad8dd329dbd52ca24955db196b9cae |
| Control Plane revision | 048314af6a4c56d4685fe90b352a83dfad4df8d2 |
| Branching policy | Main-only; no product branch or PR |

V1.4 registration was committed in `b6e67f1ca7990611c50c9466e317210ad4f75f71` and `048314af6a4c56d4685fe90b352a83dfad4df8d2`. Exact registration Admission passed at `4ecae86a54a422fca19093d3d6d3e1dce122acc2`, Run 47015917850.

The product fix at 5eb preserves typed SlimSAM failure metadata through the Attempt boundary. It changed no model assets, tensor shapes, thresholds, preprocessing, class mapping, timing value or model lifecycle. Regression tests at aff952 add explicit N16 and N18 assertions plus the N20 GL-host instrumentation.

Exact-source Admission Run 47019056238 failed on 5eb because `WORK_EXECUTION_STATE.source_sha` still referenced the registration checkpoint. Local full Admission reproduced the source-provenance failure; Failure Gate id `a1b24b066cc5590a3740` recorded attempt 1. For retry, `WORK_EXECUTION_STATE.source_sha`, Project Master execution baseline, and exact test head identify aff952; product implementation remains source 5eb. Fresh Admission is pending.

Android CI Run 47019056253 completed successfully on exact product source 5eb. The all-module JVM tests, AndroidTest compilation, Debug assembly, assets, lint and Release Kotlin passed. API36 jobs were skipped. The report directory was not present at that checkout, so Delivery ZIP packaging was guarded off and upload/readback were skipped. The next Main checkpoint includes reports and tests; its exact-source CI and package/readback are pending.

The shared GitHub Actions page showed Sign in on 2026-12-03. No API36 physical UI dispatch was submitted. B010 historical originals are still missing. Preserve V1.3 P6/RUNNING and Goal V1.0 ACTIVE.

## Historical API36 handoff checkpoint before Library transfer — 2026-12-03

The Work-side local artifact input, chunk reassembly, identity checks and idempotent reconnect behavior are implemented at Main commit `1509b7c33bd6f4e1263121d5cef4c82f9da0e8b5`; targeted checks passed 11/11. Exact-head Admission Run `47051101244` and Android CI Run `47051101230` passed for that Work client commit. The candidate under test remains the original same-run App/Test pair from source `3f45dac423947120a12709df9d41a11f01f456fe`, CI Run `47026650336`, Artifact `15682369566`; no newer build was substituted.

The App APK is verified at 200151991 bytes / SHA-256 `125e86f388484993e0ddd18ddd9d6c95f2efa6e7ef2984043b6a1b709b50e0ce`. GitHub API metadata for the ZIP reports 200666715 bytes / SHA-256 `89d7fc45fea21767f484df1b3b67c98fd2ffb37ccf8f7ae475794096fc859b22`, but the actual ZIP cannot be materialized here. The AndroidTest APK was staged and its SHA256SUMS entry created in CI, but neither its hash nor size is readable from the available logs.

A current unauthenticated Runner health probe to HTTPS 8443 returned proxy CONNECT 403. Startup policy has no Tailscale VPN, Runner egress or TCP grant; environment status has no existing QA token binding/Vault reference or outbound deployment identity. Since the policy tool cannot express port-scoped HTTP egress, no host-wide rule was requested. QA Runner 0.1.3 remains package-verified but is not deployed. The fixed UI Job is `NOT_CREATED`, and no Evidence ZIP exists. See `API36_RUNNER_PREFLIGHT_2026-12-03.json`.

## R1.1 Library handoff verified — 2026-12-03

GitHub API re-read confirmed Artifact 15682369566 is unexpired and bound to Run 47026650336, Main source `3f45dac423947120a12709df9d41a11f01f456fe`, name `YuJian-runtime-apks-3f45dac423947120a12709df9d41a11f01f456fe-MODEL_CROP_M1_v0.2`, ZIP digest `89d7fc45fea21767f484df1b3b67c98fd2ffb37ccf8f7ae475794096fc859b22`, and 200666715 bytes. Sediment Manifest and all 12 listed chunk IDs were read; every chunk index, byte count and SHA256 passed, as did whole-ZIP SHA256 and CRC. App/Test hashes and byte sizes were recalculated from the same ZIP and match its embedded SHA256SUMS. `model_release_contract.build_sha` matches the locked source. No Blob request or build substitution occurred.

Runner 0.1.3 package hashes pass the QA Platform checksum manifest. Live activation remains blocked at proxy CONNECT 403 before TLS; the current Cloud environment has no VM management identity or QA token binding. The fixed AndroidTest command was not invoked. See `API36_ARTIFACT_HANDOFF_2026-12-03_R1_1.json`.

## R1.2 current infrastructure gate — 2026-12-03

The current Cloud Work still has no VM management identity. Current proxy status reports Tailscale disabled; the explicit `proxy:8088` TCP connect is refused before CONNECT and TLS. `QA_RUNNER_TOKEN` is missing, so Bearer authentication is not attempted. No Tailscale/Vault configuration or VM was changed. R1.2 stops before Runner deployment and Job creation. See `API36_RUNNER_INFRA_PREFLIGHT_2026-12-03_R1_2.json`.
