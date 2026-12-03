# V1.4 Work Final Report

Task: `YUJIAN_26KF_REAL_RECOGNITION_MASK_FISHPATH_RESULT_E2E_P0_V1_4`
Parent V1.3: P6 / RUNNING; Goal V1.0: ACTIVE.

## Current status — 2026-12-03

V1.4 remains **BLOCKED before the first fixed API36 AndroidTest**. No original APK pair was installed, the existing Runner 0.1.3 VM was not upgraded, API36 discovery was not run, and no Job ID, result JSON, or Evidence ZIP exists. No business failure was observed because the UI test did not start. Business, camera/export, five-round stability, historical replay, Huawei, GPU and native-memory gates remain open or unrun.

### First UI test receipt

| Item | Result |
|---|---|
| Candidate source | `3f45dac423947120a12709df9d41a11f01f456fe` |
| CI Run / Artifact | `47026650336` / `15682369566` |
| Artifact ZIP | API metadata: 200,666,715 bytes, SHA-256 `89d7fc45fea21767f484df1b3b67c98fd2ffb37ccf8f7ae475794096fc859b22`; actual bytes not materialized, so comparison not run |
| App APK | 200,151,991 bytes, SHA-256 `125e86f388484993e0ddd18ddd9d6c95f2efa6e7ef2984043b6a1b709b50e0ce` — verified |
| AndroidTest APK | CI packaged it in the same artifact; local SHA-256 and byte size unavailable |
| Job / result / evidence | `NOT_CREATED` / `NOT_STARTED` / `NONE` |
| First block | Original ZIP bytes unavailable; current Runner egress and secure Token binding unavailable |

The decoded exact-source CI log confirms that the App and AndroidTest APKs were non-empty and a `SHA256SUMS` file was created inside the runtime APK artifact. The log did not expose the Test APK values. The original artifact connector returned a File Service reference, but the workspace could not materialize its bytes. A mismatched local build was rejected; CI-generated APKs from later commits were not substituted.

### Runner route and authorization preflight

The user authorized the existing Runner 0.1.3 VM upgrade and secure use of the existing Token, retaining rollback. The current unauthenticated HTTPS `:8443/health` probe returned `curl exit 56`, HTTP `000`, `CONNECT tunnel failed, response 403`. Environment startup state reports no configured Tailscale VPN, automatic Tailscale access, Runner egress rule or TCP grant. Cloud environment status has no `QA_RUNNER_TOKEN` binding/Vault reference and no outbound VM deployment identity. The egress interface accepts hostnames but cannot restrict this grant to port 8443; no broader rule was requested. No Token request/read/print/rotation/injection or VM mutation occurred.

The 0.1.3 package remains offline-verified and hash-verified. The VM was not upgraded and its deployed version/device list were not queried. Full sanitized receipt is `API36_RUNNER_PREFLIGHT_2026-12-03.json`.

## Verified progress

- V1.4 product fix at `5eb88060e88cd652c84f6d481201acba4841c0a3` preserves typed SlimSAM failure metadata through the Attempt boundary without changing the frozen model or timing contract.
- Regression additions at `aff952a120c1b668ea8b4b1575fb888d7eb0955a` cover N16, N18 and N20.
- Work client commit `1509b7c33bd6f4e1263121d5cef4c82f9da0e8b5` supports verified local ZIP or Library chunk-manifest input and checkpoint reuse across input routes. Targeted checks passed 11/11.
- Exact-head Admission Run `47051101244` and Android CI Run `47051101230` passed for the Work client commit. The runtime/API36 jobs were skipped; their CI-produced APKs were not used for this receipt.
- R2 was corrected to remain a historical V1.3 pre-install blocker record. Its missing historical blocker ZIP/SHA256SUMS are recorded as not independently re-readable; R2 does not represent a V1.4 device test.

## Exact next input

Provide either a workspace-readable original ZIP for Run `47026650336` / Artifact `15682369566`, or a Library JSON chunk manifest and all referenced chunk files. Also expose the existing Runner route restricted to HTTPS 8443 and bind the already-existing `QA_RUNNER_TOKEN` through its Vault reference; do not send the secret value. Then continue with the same candidate, verify both APK hashes and sizes, discover API 36, and submit only `com.yujian.ai.RecognitionResultHandoffProductionNavigationTest#hostedApi36HomePickerAutoRecognitionCompletesResultHandoff`.

No GitHub Blob allowlist, public port, firewall/Tailscale ACL change, added resource, rebuilt-pair substitution, or Goal closure is authorized or recorded.
