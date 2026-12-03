# V1.4 Work Status — R1.2

Task: `YUJIAN_26KF_REAL_RECOGNITION_MASK_FISHPATH_RESULT_E2E_P0_V1_4`
Parent V1.3 remains P6 / RUNNING; Goal V1.0 remains ACTIVE.

## R1.2 result

The first unpassed execution prerequisite is P0-01: this Work has no existing GCP outbound identity, GCP credentials, SSH agent, SSH config or SSH key candidates. No VM management connection or mutation was attempted. The ordered current-runtime network recheck also failed at P0-02: `proxy:8099/status` reports Tailscale disabled; the required `proxy:8088` TCP connection was refused before HTTP CONNECT. `/health` returned HTTP `000` at curl exit 7; TLS was not reached. `QA_RUNNER_TOKEN` is missing, so no Bearer request was made. Runner activation, API36 discovery and AndroidTest were not run. There is no Job ID or Evidence ZIP, and no product failure was observed.

The supplied successful historical Gate is not present in the current Cloud diagnostics index. The checked QA Platform R1.2 report records a prior Tailscale `Running/routing_ready=true` state but TCP CONNECT and HTTPS health returned 503; that report does not establish TLS/Bearer/device success. No Tailscale, ACL, firewall, Vault binding, token, VM, APK or product change was made in R1.2.

**Minimum resume condition:** run this Work with its previously successful existing Tailscale/Vault runtime profile and expose the already-authorized VM management identity through its existing secure path. Do not create a new identity, reconfigure Tailscale, change ACL/firewall, rebind or rotate the Token, or request new network permissions. Then recheck P0-01/P0-02 before any VM or Job action.

# V1.4 Work Status — R1.1

Task: `YUJIAN_26KF_REAL_RECOGNITION_MASK_FISHPATH_RESULT_E2E_P0_V1_4`
Parent V1.3 remains P6 / RUNNING; Goal V1.0 remains ACTIVE.

## Status

The original V1.4 App/Test APK pair has now been delivered through Library/Sediment and fully verified. Runner 0.1.3 activation is **BLOCKED** because the current Cloud Work has no VM deployment identity, no Runner route on HTTPS 8443, and no QA token binding. The fixed AndroidTest has not started. Job ID is `NOT_CREATED`; result JSON and Evidence ZIP are `NONE`. No business failure has been observed.

## Original artifact receipt

- Repository/source: `pan277942135/Yujian_App` / `3f45dac423947120a12709df9d41a11f01f456fe`.
- CI Run / Artifact: `47026650336` / `15682369566`. GitHub API confirms the exact artifact name, unexpired status, 200,666,715-byte size and SHA-256 `89d7fc45fea21767f484df1b3b67c98fd2ffb37ccf8f7ae475794096fc859b22`.
- Manifest file ID `file_00000000834c82109d92ea2eabbb0fd8` passed SHA-256 `4e78042924c95107564e06ae4fcbf0e8b8e8464577df01e175541d2ec3eba039`.
- All 12 supplied chunk file IDs were read and checked against Manifest index, length, and SHA-256; `SHA256SUMS` passed. Ascending no-separator reassembly matched the expected whole-ZIP hash and length; `unzip -t` passed.
- App APK: 200,151,991 bytes / `125e86f388484993e0ddd18ddd9d6c95f2efa6e7ef2984043b6a1b709b50e0ce`.
- AndroidTest APK: 4,664,613 bytes / `a49bf6f3af3ce2a94ad410da2251b2630d83ab6862c9e0505202f916e1eb5da8`.
- Both APKs were extracted from the same original ZIP and passed the embedded checksum file. `model_release_contract.build_sha` is the locked `3f45dac` source. No GitHub Blob request or replacement build was used.

## Runner activation and current block

Runner 0.1.3 deployment ZIP/TAR hashes pass the QA Platform `SHA256SUMS`; the deployment ZIP passes CRC and the upgrade script passes shell syntax validation. No VM action was performed. User-supplied prior diagnostics say the current symlink and process remain 0.1.2 and `/health` reports 0.1.0; this turn could not independently query the VM.

An unauthenticated `GET https://ai-orb-qa-runner.taild037a8.ts.net:8443/health` returned curl exit 56 / HTTP `000`, proxy `CONNECT 403` before TLS. Current Cloud status exposes no outbound identity; `gcloud`, SSH agent, private key, `GITHUB_TOKEN`, and `QA_RUNNER_TOKEN` are absent. `GH_TOKEN` is present for GitHub API metadata. No Bearer request, `/api/v1/device`, `/api/v1/emulator`, service restart or Runner version check occurred. The egress configuration is hostname-only, so a broader host grant was not requested.

The read-only probe was repeated at `2026-12-03T08:32:29Z` and again failed at proxy CONNECT before TLS. The current network snapshot confirms no Tailscale access or allowed Runner hostname; no token was present or sent.

The first unmet gate is the already-authorized VM management path and Runner HTTPS 8443/TLS route plus secure binding of the existing `QA_RUNNER_TOKEN` through Vault. Do not send the token value. Once exposed to this Work, activate 0.1.3 with the existing rollback mechanism, confirm `/health` version and fixed Job API, discover the unique API36 device, then run the fixed test using the verified local Manifest.

## Acceptance state

Artifact handoff: **PASS**. Runner activation/connectivity/auth/device discovery: **BLOCKED / NOT_RUN**. Fixed UI AndroidTest: **NOT_STARTED**. Business acceptance, camera→Result, export-log ZIP, five-round stability, Huawei, B010 replay, GPU/PixelCopy, native memory and visual gates remain open or NOT_RUN. Goal stays ACTIVE.
