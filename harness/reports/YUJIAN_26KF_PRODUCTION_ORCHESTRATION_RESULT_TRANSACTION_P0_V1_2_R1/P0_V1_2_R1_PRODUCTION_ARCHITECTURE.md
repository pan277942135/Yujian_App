# P0 V1.2 R1 Production Architecture

- Product source: `17a29a990a25b590ca7f7e61946172eae629456d`; parent checkpoint: `23797337ee2e55bde1db1f33c7b886a5bf8f6b5b`.
- V1.2 product source parent remains `400c614f62adf562e40693371732cf51faab8340`; R1 only changes orchestration, delivery contracts, deadline reconciliation, runtime owner retention and tests.
- Existing RecognitionFullFlowOrchestrator remains the only recognition business orchestrator. No second mutable state owner or model session was introduced.

## Owners

| Owner | Responsibility | R1 behavior |
|---|---|---|
| `YujianApp` | Production composition and navigation | Hosts the retained attempt runtime and routes callbacks through the orchestrator. |
| `RecognitionFullFlowOrchestrator` | Attempt identity, event/model boundaries, reconcile and result handoff | Reconciles reveal decision, gate state and delivery mode idempotently. |
| `RecognitionRevealSessionStore` | Current session, attempt payload, true mask/contour/path evidence and committed snapshot | Selects and commits the matching delivery outcome without rewriting observed model/geometry state. |
| `RecognitionSceneAnimationController` | Scene stage, clock and receipts | Remains authoritative for animated stages and receipts. |
| `RecognitionGateDeadlineTracker` | Gate identity, original time/deadline, terminal state | Remains the single gate tracker; original deadlines are preserved. |
| `RecognitionSnapshotCommitter` | Immutable result snapshot commit-once | Validates FULL_REVEAL, ORB_ONLY and STATIC_RESULT. |
| Result Consumer/Commit Coordinator | Controller + SessionStore prepare/commit/compensation | Reused from V1.2; same-consumer N01-N12 remain. |
| Model runtimes | Detector, Classifier, SlimSAM encoder/decoder | Reused; weights, tensor contracts, preprocess/postprocess, threads and memory knobs unchanged. |

## Delivery outcomes

- `FULL_REVEAL`: high confidence plus valid trusted mask, closed contour, PStar and bound FishPath.
- `ORB_ONLY`: ready Classifier, untrusted/failed mask and a real valid OrbOnly return path.
- `STATIC_RESULT`: ready Classifier and current photo when the selected visual route is unavailable or the decision is low/medium confidence. The snapshot preserves actual mask/contour states and does not fabricate visual receipts.
- `CLASSIFICATION_FAILED`: remains non-navigable and cannot be recast as STATIC_RESULT.

The local test suite passed. Device/native/API36 outcomes remain `NOT_RUN` by contract.
