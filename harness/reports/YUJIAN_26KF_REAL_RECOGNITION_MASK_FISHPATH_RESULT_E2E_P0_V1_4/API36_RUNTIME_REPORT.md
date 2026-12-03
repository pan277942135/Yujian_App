# API36 Runtime Report

## Current V1.4 receipt — 2026-12-03

The first UI test remains **NOT_STARTED**. The locked candidate is App source `3f45dac423947120a12709df9d41a11f01f456fe`, CI Run `47026650336`, Artifact `15682369566`, tested only by the original build/packaging workflow. The `build` job passed and its API36/runtime jobs were skipped.

| Package | SHA-256 | Bytes | Status |
|---|---|---:|---|
| App APK | `125e86f388484993e0ddd18ddd9d6c95f2efa6e7ef2984043b6a1b709b50e0ce` | 200,151,991 | Verified |
| AndroidTest APK | Not available | Not available | Artifact bytes not materialized; CI log confirmed packaging but did not print the checksum or size |
| Original artifact ZIP | `89d7fc45fea21767f484df1b3b67c98fd2ffb37ccf8f7ae475794096fc859b22` (GitHub API metadata) | 200,666,715 (metadata) | Local bytes unavailable; digest/size comparison not run |

The GitHub artifact connector returned a temporary File Service reference, but the Cloud workspace could not materialize its ZIP bytes. A mismatched local build pair was rejected earlier and was not used. No CI-generated package from another source was substituted.

After the user authorized the existing QA Runner 0.1.3 VM upgrade and secure use of the existing Token, I checked the current Cloud route without sending credentials. `GET https://ai-orb-qa-runner.taild037a8.ts.net:8443/health` returned `curl exit 56`, HTTP `000`, `CONNECT tunnel failed, response 403`. The current startup policy reports no configured Tailscale VPN, no automatic Tailscale access, no Runner egress rule, and no TCP grants. Cloud status has no Runner Token binding/Vault reference and no outbound VM identity. The policy tool accepts hostnames only, so it cannot limit a Runner host grant to HTTPS 8443; no broader grant was requested.

Runner 0.1.3 remains offline-validated and hash-verified, but the VM upgrade and live Runner-version check were not performed. Authenticated device discovery was not attempted. No Runner request was made, so the fixed AndroidTest Job ID is `NOT_CREATED`; result JSON and Evidence ZIP are `NONE`. No business failure was observed because the test did not start.

Detailed sanitized receipt: `API36_RUNNER_PREFLIGHT_2026-12-03.json`. No GitHub Blob-domain grant, public port, firewall/Tailscale ACL change, resource addition, or Token read/rotation/injection occurred.

## Exact next input

Provide either a workspace-readable ZIP for the original Run `47026650336` / Artifact `15682369566`, or a local Library JSON chunk manifest plus every referenced chunk. The existing Runner must also be reachable from this Work on a route restricted to HTTPS 8443, and the existing `QA_RUNNER_TOKEN` must be securely bound through its Vault reference; do not send the Token value in chat. Then resume this same candidate, verify both APK hashes and sizes, query Runner API 36 device identity, and start only the allowlisted method.

## Historical physical-device and local fallback notes

The separate V1.3 B011 GitHub UI dispatch still requires the registered authenticated `run_recognition_result_handoff=true` workflow input on its self-hosted physical runner. That gate is distinct from this fixed QA Runner Job and remains open. An earlier local ADB attempt also could not create `/home/agent/.android` in the read-only home directory; it is not evidence of this Runner's device status.

API36, real recognition, Result handoff, camera entry, export-log ZIP, five-round stability, GPU/PixelCopy, native-memory and physical Huawei evidence remain NOT_RUN.
