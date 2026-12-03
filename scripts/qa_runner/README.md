# API 36 fixed recognition Job

`api36_handoff.py` is the Work-side one-command path for the pinned V1.4 build. It downloads the Actions artifact using `GH_TOKEN`/`GITHUB_TOKEN`, verifies the embedded `SHA256SUMS` and build SHA, checks App/Test APK hashes and sizes, validates Runner HTTPS/auth/device/API36, uploads the pair, starts only the allowlisted AndroidTest method, polls the same idempotent Job after reconnect, validates the returned Evidence ZIP, and saves its Job checkpoint under `work/`.

The default source is `3f45dac423947120a12709df9d41a11f01f456fe`, CI run `47026650336`, and same-run artifact `15682369566`. Run from this checkout:

```sh
python3 scripts/qa_runner/api36_handoff.py
```

The current Work environment must inject valid `GH_TOKEN`/`GITHUB_TOKEN`, a secure `QA_RUNNER_TOKEN`, and provide normal TLS access to `api.github.com` and `ai-orb-qa-runner.taild037a8.ts.net:8443`. The client never disables TLS validation or prints credentials. `--poll-only` queries the saved Job ID without starting a second test.

For a later same-run pair, pass its `--source-sha`, `--ci-run-id`, and `--artifact-id`; keep the workflow artifact from the exact same Android CI run. The client has no option for an arbitrary test class, method, ADB command, or app route.
