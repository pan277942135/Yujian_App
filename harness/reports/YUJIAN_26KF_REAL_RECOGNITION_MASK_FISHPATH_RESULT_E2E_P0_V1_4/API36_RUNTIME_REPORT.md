# API36 Runtime Report

## R1.2 current infrastructure recheck — 2026-12-03

The current Cloud environment does not expose the VM management identity: `gcloud`, `GOOGLE_APPLICATION_CREDENTIALS`, `CLOUDSDK_CONFIG`, `SSH_AUTH_SOCK`, `~/.ssh`, SSH config, and private-key candidates are absent; Cloud status lists no outbound identity. No VM connection or mutation was attempted.

The named historical `QA_RUNNER_TAILSCALE_CONNECTIVITY_GATE_R1` record was not available in this environment's diagnostic index (`history_status=not_found`, zero records). The available QA Platform R1.2 record reports Tailscale `Running` / `routing_ready=true` / route present, but TCP CONNECT on `:22` and `:8443` and HTTPS `/health` returned HTTP 503; it did not verify TLS, Bearer authentication or the device APIs. The successful history stated in the latest instruction remains user-supplied and was not independently re-read.

For the current-runtime recheck, `http://proxy:8099/status` returned Tailscale `state=disabled`; `routing_ready` was not reported. With the required explicit proxy `http://proxy:8088`, the TCP connection was refused from both the command sandbox and the approved outer-executor retry. The fixed HTTPS `/health` request ended at curl exit 7 / HTTP `000`: HTTP CONNECT was not established, TLS and hostname verification were not reached, and no health JSON was received. No local DNS lookup was used to reject the path. No alternate proxy or network reconfiguration was attempted.

`QA_RUNNER_TOKEN` is `TOKEN_MISSING` in this current Work. No Bearer request was sent. P0-01 VM management identity and P0-02 current proxy route are blocked; P0-04 Runner activation, P0-05 API36 discovery and P0-06 AndroidTest were not run. The Runner is not reported active as 0.1.3, and no Job, Attempt, runtime evidence, or Evidence ZIP exists. No APK was re-extracted or rebuilt; the verified original pair below remains the R1.1 baseline.

**Resume condition:** use this same Work with the already-existing runtime profile that supplied the Tailscale proxy and Vault binding, plus the already-authorized VM management identity through its existing secure path. Do not recreate Tailscale, change ACL/firewall, rebind or rotate the Token, or request new network permissions. Resume at P0-01/P0-02.

## R1.1 current receipt — 2026-12-03

The original Run `47026650336` / Artifact `15682369566` pair was recovered from the supplied Sediment Library inputs. All 12 chunks passed the Manifest size/SHA256 checks; chunks were concatenated in ascending index order with no separators. The resulting ZIP matched both GitHub API metadata and the frozen values: 200,666,715 bytes, SHA-256 `89d7fc45fea21767f484df1b3b67c98fd2ffb37ccf8f7ae475794096fc859b22`; `unzip -t` passed.

Both APKs were extracted from that same ZIP and passed a fresh file-level hash, size, and embedded `SHA256SUMS` check:

| Package | Bytes | SHA-256 | Result |
|---|---:|---|---|
| App (`app-debug.apk`) | 200,151,991 | `125e86f388484993e0ddd18ddd9d6c95f2efa6e7ef2984043b6a1b709b50e0ce` | PASS |
| AndroidTest (`app-debug-androidTest.apk`) | 4,664,613 | `a49bf6f3af3ce2a94ad410da2251b2630d83ab6862c9e0505202f916e1eb5da8` | PASS |

`model_release_contract.json` reports `build_sha=3f45dac423947120a12709df9d41a11f01f456fe`. The Library Manifest SHA-256 is `4e78042924c95107564e06ae4fcbf0e8b8e8464577df01e175541d2ec3eba039`; all Sediment file IDs and per-chunk checks are recorded in `API36_ARTIFACT_HANDOFF_2026-12-03_R1_1.json`. No GitHub Blob download was attempted.

## R1.1 Runner 0.1.3 activation and API preflight — historical

The 0.1.3 deployment ZIP and TAR hashes match the QA Platform `SHA256SUMS`; the deployment ZIP CRC and upgrade script syntax pass. They are not deployed. The prior VM diagnostic supplied with this Work reports the `current` symlink and process at 0.1.2, with `/health` reporting 0.1.0. This attempt could not independently read the VM because the selected Cloud environment lacks the existing VM route and deployment identity.

The current unauthenticated `GET https://ai-orb-qa-runner.taild037a8.ts.net:8443/health` failed before TLS with curl exit 56 / HTTP `000`: proxy `CONNECT tunnel failed, response 403`. Current policy has no Tailscale VPN/access, no Runner egress or TCP grant; Cloud status has no outbound identity or `QA_RUNNER_TOKEN` binding/Vault reference. `GH_TOKEN` is present for GitHub API access; `GITHUB_TOKEN` and `QA_RUNNER_TOKEN` are absent from this environment. No Bearer-authenticated request was sent. The egress control accepts hostnames but cannot express an HTTPS-8443-only host rule, so no broader rule was requested.

A repeat read-only `/health` probe at `2026-12-03T08:32:29Z` returned the same curl exit 56 / HTTP `000` / proxy CONNECT 403. Current network snapshot confirms Tailscale and automatic access are disabled and the Runner hostname has no allowed host rule. `QA_RUNNER_TOKEN` remains absent; no authentication attempt was made.

Consequently, the VM symlink was not changed, `qa-runner.service` was not restarted, live version/fixed Job API were not queried, and `/api/v1/device` / `/api/v1/emulator` were not called. API36 discovery was not run. The fixed AndroidTest command was intentionally not invoked before Runner activation/auth/device preflight.

## First UI test receipt

- Candidate: `3f45dac423947120a12709df9d41a11f01f456fe`, Run `47026650336`, Artifact `15682369566`.
- App/Test APK pair: verified above from the same original ZIP.
- Runner version: not read live; prior diagnostic reports 0.1.2 process/current and 0.1.0 health. 0.1.3 is **not activated**.
- API36 unique online device: `NOT_DISCOVERED`.
- Job ID / AndroidTest result / Evidence ZIP: `NOT_CREATED` / `NOT_STARTED` / `NONE`.
- No product failure has been observed; test execution has not begun.

**Sole current execution blocker:** expose this Work to the existing authorized VM management path plus the Runner HTTPS 8443 route and existing Vault binding for `QA_RUNNER_TOKEN`, without sending the token value or changing firewall/Tailscale ACL/public exposure. After that, activate 0.1.3 with the existing rollback script; verify live `/health` version and fixed Job API; confirm unique API36 device; then run the same candidate with the local chunk manifest at `/workspace/work/v14_r1_artifact_15682369566/Yujian_App_V1.4_Artifact_15682369566_MANIFEST.json`.

Historical B010/B011, physical Huawei, camera→Result, export-log ZIP, five-round stability, GPU/PixelCopy, native-memory and visual gates remain separately open or NOT_RUN.
