# V1.2 Source Lock and Call Chain Audit

- Repository: `pan277942135/Yujian_App`
- Branch: `main`
- Main and `origin/main`: `34e59d638cfce3507c2e9356e2c91170b38a3da6`
- Control Plane revision: `25b109f0c613d9e8c7cc930937170c10b5459328`
- Task baseline at registration: `8c14b4e97a789489893c3135271fd50428c83977`
- Prior product source baseline: `18e1a2ff1043723d4466ef8f5ca504124a5ced33`
- Source lock status: **LOCKED BEFORE PRODUCTION EDITS**

## Call chain observed

`YujianApp` owns the ViewModel `RecognitionRevealSessionStore`, the shared `SceneMotionCoordinator` (a typealias for `RecognitionSceneAnimationController`), the `RecognitionPathBindingCommitCoordinator`, and an Attempt-scoped `RecognitionGateDeadlineTracker`. `RecognizingScreen` receives the shared scene controller and performs stage, geometry, mask, glyph, and render-receipt mutations directly from Compose effects. `RecognitionResultScreen` reports Result events through an app callback; that callback calls the object `RecognitionResultHandoffConsumer` and then performs Controller and SessionStore scene-owner transfer directly.

The Result Consumer enforces the Android Main Looper, checks Store and Controller admission, commits the Controller, then commits the Store. If the Store rejects after the Controller commit, the current code records a rejected trace and returns failure without restoring Controller event sequence, accepted events, completed substages, glyph readiness, stable state, stage closure, or Gate receipt effects. This reproduces the P0-02 gap in the task contract.

## State ownership to preserve

- Session/Attempt payload: existing `YujianApp` and `RecognitionRevealSessionStore` responsibilities.
- Scene stage and SceneClock: `RecognitionSceneAnimationController`.
- Gate state: `RecognitionGateDeadlineTracker`.
- Result geometry: existing `RecognitionResultRuntime` contracts/runtime.
- Result event boundary: existing `RecognitionResultHandoffConsumer`, to be injected and coordinated rather than duplicated.

## Frozen inputs verified

All 12 packaged model/metadata assets in the V1.1 manifest match their byte sizes and SHA256 values in this Main checkout. The classifier tensor-contract hash remains `78f74bd1deddfb4815e2a80db7ae83774abc10be4e68b822902172ed91c9fd1b`. The 13 scene stages and stage-local durations match the frozen 6000 ms total. The shared model Attempt deadline is 60000 ms. No protected production-path commits exist between product baseline `18e1a2ff` and locked Main `34e59d638cfce3507c2e9356e2c91170b38a3da6`.

## Protected source hashes

See [`SOURCE_LOCK.json`](SOURCE_LOCK.json) for exact byte counts and SHA256 of every protected source file and frozen asset.

## Baseline checks

- `git branch --show-current`: `main`
- `HEAD == origin/main`: **PASS**
- Initial worktree clean: **FAIL**
- Six-layer Control Plane Admission at exact Main `34e59d638cfce3507c2e9356e2c91170b38a3da6`: **PASS** (local); Control Plane GitHub run `46540342354`: **SUCCESS**.
- Exact-head Android CI run `46540342440`: **IN_PROGRESS at lock time**; no PASS claim.
- API36/emulator/device/visual tests: **NOT RUN**, excluded by task.
