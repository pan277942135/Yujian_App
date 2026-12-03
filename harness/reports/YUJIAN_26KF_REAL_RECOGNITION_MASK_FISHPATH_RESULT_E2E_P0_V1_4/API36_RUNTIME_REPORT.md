# API36 Runtime Report

Latest V1.4 source requested for runtime: aff952a120c1b668ea8b4b1575fb888d7eb0955a (test additions atop product fix 5eb88060e88cd652c84f6d481201acba4841c0a3). Android CI Run 47019056253 passed its build at 5eb but skipped every API36/runtime job. No V1.4 API36 job has run on either source; skips are not passes.

Required UI action: GitHub Actions workflow Android CI, branch main / exact latest V1.4 source, input run_recognition_result_handoff=true. Target job: recognition-result-handoff-api36-physical, runner labels self-hosted and yujian-android. On 2026-12-03 the shared Chrome page loaded the workflow but displayed GitHub Sign in. No dispatch was submitted. B011 remains AUTH_REQUIRED. If sign-in succeeds but no runner queues, record BLOCKED_INFRA; do not retry indefinitely.

Local ADB could not start because adb attempted to create /home/agent/.android on a read-only path. API36, full business runtime, evidence ZIP, GPU/PixelCopy and memory acceptance are NOT_RUN.
