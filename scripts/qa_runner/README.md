# API 36 fixed recognition Job

`api36_handoff.py` is the Work-side one-command path for the pinned V1.4 build. It accepts a local Actions ZIP, a local Library chunk manifest, or (when permitted) fetches the Actions artifact. Each path first verifies the exact GitHub artifact ID, workflow run, source SHA, published ZIP digest, and byte count through the GitHub API; only the fallback downloads the binary. Every source then passes ZIP CRC, build SHA, embedded `SHA256SUMS`, and App/Test pair checks before Runner contact. It then validates Runner HTTPS/auth/device/API36, uploads the pair, starts only the allowlisted AndroidTest method, polls the same idempotent Job after reconnect, validates the returned Evidence ZIP, and saves its Job checkpoint under `work/`.

The default source is `3f45dac423947120a12709df9d41a11f01f456fe`, CI run `47026650336`, and same-run artifact `15682369566`. Run from this checkout:

```sh
python3 scripts/qa_runner/api36_handoff.py
```

Use an existing local ZIP while querying only the GitHub API for the artifact's trusted run/source/digest metadata (this avoids the artifact-storage redirect):

```sh
python3 scripts/qa_runner/api36_handoff.py --artifact-zip /path/to/v1.4-run-47026650336-artifact-15682369566.zip
```

For Library chunked delivery, save all chunk files beside a JSON manifest and pass `--chunk-manifest /path/to/library-chunks.json`. The manifest format is:

```json
{
  "schema_version": 1,
  "artifact": {
    "repository": "pan277942135/Yujian_App",
    "source_sha": "3f45dac423947120a12709df9d41a11f01f456fe",
    "ci_run_id": "47026650336",
    "artifact_id": "15682369566",
    "archive_size_bytes": 123456,
    "archive_sha256": "<64 lowercase hex characters>"
  },
  "chunks": [
    {"index": 0, "path": "chunk-0000.bin", "size_bytes": 123456, "sha256": "<64 lowercase hex characters>"}
  ]
}
```

Indexes must be contiguous from zero. Paths are relative to the manifest and cannot escape its directory. The client verifies each chunk’s byte count and SHA-256, reassembled ZIP length and SHA-256, ZIP CRC, source SHA, and the embedded APK checksums. `--artifact-zip` and `--chunk-manifest` are mutually exclusive. Without either option, the existing `GH_TOKEN`/`GITHUB_TOKEN` download path is used.

The Work environment must inject `GH_TOKEN`/`GITHUB_TOKEN` for trusted artifact metadata, securely inject `QA_RUNNER_TOKEN`, and provide normal TLS access to `ai-orb-qa-runner.taild037a8.ts.net:8443`. The client never disables TLS validation or prints credentials. `--poll-only` queries the saved Job ID without starting a second test.

For a later same-run pair, pass its `--source-sha`, `--ci-run-id`, and `--artifact-id`; keep the workflow artifact from the exact same Android CI run. The client has no option for an arbitrary test class, method, ADB command, or app route.
