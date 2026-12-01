# V1.2 R1 Source Lock and Call Chain Audit

## Source identity

- Repository/branch: `pan277942135/Yujian_App`, `main`.
- Exact Main admission checkpoint: `421949ffd572021fe5f82c6faa4957140f5f835c`; `origin/main` matched at the time of audit.
- Remote Control Plane Admission: Run `46609899687`, PASS at the exact checkpoint SHA.
- V1.2 product source parent: `400c614f62adf562e40693371732cf51faab8340` (parent `ea7a88b3aadcee360c9e5d00d07595a63b73230a`).
- V1.2 final state checkpoint: `ca978be3fa0db7a6a5779c5e7f1871a80a8f80f8`; its product-to-checkpoint diff contains only the two Main-owned state files.
- R1 registration and state-checkpoint commits after V1.2 changed task/control-plane/state files only. The diff from the V1.2 product parent contains no `app`, `application-core`, `recognition-domain`, `recognition-runtime`, `recognition-ui`, or `recognition-result-ui` source changes.
- Worktree was not clean because the V1.2 report files, generated Python cache files and `work/v12-tmp` scratch were already present. They were preserved; no production code was modified before this audit.
- `SOURCE_LOCK.json` records hashes for 22 protected source files and all 12 frozen model/runtime assets. Each protected source file and asset matches the V1.2 product parent byte-for-byte.

## Existing production call chain

1. `YujianApp` creates the active SessionStore, Scene Controller, path-binding coordinator, Gate tracker and one attempt-scoped `RecognitionFullFlowOrchestrator`. It binds the orchestrator to `RecognizingScreen` and exposes a Gate port backed by the existing tracker.
2. Native/model work is invoked through the production pipeline. The Orchestrator's model boundary checks active Attempt identity and the shared 60,000 ms Attempt deadline; Decoder admission also requires ready Detector, Classifier and Encoder evidence tied to the current photo.
3. Classifier, SlimSAM, Processing photo, path and presentation callbacks update the existing `RecognitionRevealSessionStore` and `RecognitionSceneAnimationController`. App/Compose event sites use Orchestrator dispatch wrappers, but delivery decisions and PStar retries are still split across `RecognitionRevealSessionStore`, `RecognitionRevealDecisionGate`, `RecognitionRevealPolicy` and `YujianApp`.
4. `RecognitionRevealSessionStore.decisionFor` joins the current Classifier, subject/mask, contour, Processing photo, PStar and bound FishPath. `completeAttempt` builds a `RecognitionRevealHandoff`, assembles the immutable domain `RecognitionResultSnapshot`, and commits it through the attempt-scoped `RecognitionSnapshotCommitter`.
5. Result screen events enter `RecognitionFullFlowOrchestrator.consumeResultHandoff`, then the production Consumer and `RecognitionResultHandoffCommitCoordinator` perform the two-endpoint Controller/SessionStore transaction. Scene-owner transfer is routed through the same Orchestrator, Consumer and transaction owners.
6. `RecognitionSceneAnimationController` owns Stage/SceneClock and transition state. `RecognitionGateDeadlineTracker` owns Gate identity, original monotonic start/deadline, receipt, retry and terminal state. `YujianApp` currently runs a `nextDeadlineUptimeMs()` supervisor for Gate expiry; the additional PStar retry path is scheduled separately from the 60-second Attempt deadline.

## Ownership retained for R1

| Owner | Existing responsibility | R1 rule |
|---|---|---|
| `RecognitionFullFlowOrchestrator` | Attempt-scoped event/model/path/result boundary | Extend this owner; do not add a second flow or state owner. |
| `RecognitionSceneAnimationController` | Stage, scene clock, scene receipts and scene-owner state | Remains authoritative. |
| `RecognitionGateDeadlineTracker` | Gate deadlines, terminal receipts, retries and accumulated blocking budget | Remains the only Gate tracker. |
| `RecognitionRevealSessionStore` | Current Attempt result, photo, subject, contour, PStar/path state and committed snapshot | Remains authoritative for recognition/session payload. |
| `RecognitionSnapshotCommitter` | Attempt-scoped snapshot commit-once semantics | All three delivery modes must pass through it. |
| Result Consumer / Commit Coordinator | Controller + SessionStore prepare/commit/compensation | Preserve existing two-endpoint transaction and add no bypass. |
| Model runtimes | Detector, Classifier, Encoder and Decoder execution/state | Do not modify model weights, tensor contracts, preprocess/postprocess or runtime configuration. |

## Confirmed R1 gaps in the V1.2 source

1. `recognition-domain/.../RecognitionResultSnapshot.kt` has `FULL_REVEAL`, `ORB_ONLY` and `CLASSIFICATION_FAILED`, but no `STATIC_RESULT`. The validator therefore cannot accept the required truthful static payload.
2. `RecognitionRevealSessionStore.completeAttempt` supplies `FULL_REVEAL` for a full animation and `ORB_ONLY` for every other navigable handoff, including `STATIC_RESULT`. The domain `ORB_ONLY` validator intentionally rejects trusted/closed mask geometry and pending mask states; consequently low-confidence or timeout static results can fail snapshot commit.
3. Business delivery mode is not represented separately from reveal visual eligibility. The decision gate can choose low-confidence `STATIC_RESULT`, while the visual policy and `completeAttempt` can still derive `TITLE_FADE_ONLY` or an invalid `ORB_ONLY` snapshot.
4. `RecognitionRevealDecisionGate` maps terminal PStar unavailability to `ORB_ONLY_READY`. The Store then requires a valid OrbOnly return path, although a trusted-mask PStar timeout must settle as `STATIC_RESULT`.
5. `RecognitionGateDeadlinePolicyV1` already freezes `MASK_CONTOUR_PSTAR` at 2,000 ms with no retry, `ORB_ONLY_RETURN_PATH` at 1,500 ms with one retry, Attempt at 60,000 ms, and the non-model cumulative block budget at 10,000 ms. `YujianApp.schedulePStarDeadlineRetry` instead waits until the remaining Attempt deadline and calls `expirePendingPathBinding`; that Store method correctly refuses to terminate before the 60-second Attempt deadline. R1 must add receipt-backed Gate termination without weakening this protection.
6. The existing App Gate-failure collector routes stage-affecting failures to the Scene Controller and records optional failures. It does not provide one Orchestrator reconciliation path that selects STATIC fallback for an expired *selected* OrbOnly path while ignoring an unselected optional path failure.
7. The V1.2 suite covers production orchestration, transactions, N01-N12, model barriers, Decoder prerequisites and five Attempts. Independent R1 D01-D12, three-mode payload checks, receipt-free static delivery and Activity Recreation recovery are not yet covered.
8. The two-endpoint Result transaction and Scene Owner transfer already exist in V1.2. They remain in scope for regression across all three delivery modes; no replacement transaction is justified.

## Frozen decision and timing inputs

- Classifier confidence is unchanged: Top1 `< 0.45` LOW; `>= 0.45` with Top1-Top2 gap `< 0.12` MEDIUM; otherwise HIGH.
- LOW/MEDIUM with a real READY Classifier result must immediately choose `STATIC_RESULT`, independent of Mask progress.
- HIGH may choose `FULL_REVEAL` only with current identity, trusted Mask, closed contour, PStar and FishPath.
- `ORB_ONLY` requires a READY Classifier, current photo, untrusted/failed Mask and a real valid OrbOnly return path. If that selected path expires, reconcile to `STATIC_RESULT`.
- A PStar timeout after selecting the full path reconciles to `STATIC_RESULT`. Classifier failure, invalid photo identity, fabricated path and fabricated stage/Glyph receipts remain rejected.
- Frozen timings remain 13 stages / 6,000 ms visual budget, 1,000 ms fish stability, 2,000 ms PStar Gate, 1,500 ms OrbOnly path Gate with one retry, 60,000 ms Attempt and 10,000 ms maximum non-model blocked wait.
- API36, Android Instrumentation execution, device, GPU and visual acceptance remain `NOT_RUN` by the active R1 contract.

## Admission result and next phase

Control Plane Admission passed locally on exact Main checkpoint `421949ffd572021fe5f82c6faa4957140f5f835c` and remotely as Run `46609899687`. R1 Source Lock is complete. The next implementation phase is to add the truthful snapshot outcome and an explicit delivery mode, then route all Classifier/Mask/Contour/PStar/OrbOnly terminal updates through one idempotent Orchestrator reconcile path backed by the existing Gate tracker.


## Implementation source and artifact lock

- Product implementation commit: `17a29a990a25b590ca7f7e61946172eae629456d`; parent: `23797337ee2e55bde1db1f33c7b886a5bf8f6b5b`; remote `main` matched after ordinary fast-forward push.
- Changed source/test paths: 16 committed paths; exact list is in `SOURCE_LOCK.json`.
- The R1 implementation changed the result snapshot schema to v2 and adds the explicit STATIC_RESULT outcome/delivery mode. The 12 frozen model/runtime assets remain byte-identical to the V1.2 product parent and were re-hashed from the final APK.
- Final-source Debug APK: `YuJian_P0_V1_2_R1_Debug_17a29a99.apk`, 200409482 bytes, SHA256 `fa6b9fc81101387cfb55722f1f74f5adaac66e04711e8d77808a72d107bd8516`.
- Local implementation logic, eight-module JVM, Lint and APK packaging gates passed. Android CI Run `46627067087` passed on the product SHA and uploaded debug artifact `15477623421`. Independent artifact readback returned HTTP 403. Initial state Admission Run `46627067074` failed at the Admission step; its log endpoint returned Forbidden. Local inspection identified the stale Work State source pointer (`bdfa36f...`); the recovery checkpoint binds state to the product SHA, and the report retains the original failed attempt.
