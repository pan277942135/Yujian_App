# Deadline Recovery Audit

Frozen values retained: PStar `MASK_CONTOUR_PSTAR=2000ms`, OrbOnly return path `1500ms` with one retry, Attempt `60000ms`, non-model blocked budget `10000ms`, and no change to the 13-stage / 6000ms scene schedule.

The Orchestrator reconcile path arms the PStar Gate when the decision reaches the selected PStar wait, regardless of whether Classifier or SlimSAM completes first. Duplicate callbacks/recomposition keep the original tracker start and deadline. A receipt-validated terminal expiry marks the selected route unavailable and recomputes the decision to STATIC_RESULT. Selected OrbOnly expiry likewise falls back; an unselected optional path does not affect a full reveal. `expirePendingPathBinding()` retains the independent 60s Attempt protection. Late callbacks are rejected after a snapshot freezes.

D03, D04, D06-D12 passed in the full local JVM suite. Gate handling uses the existing tracker. Runtime/device timing was not measured.
