# Result Transaction Audit

R1 reuses the V1.2 `RecognitionResultHandoffCommitCoordinator` and real production Consumer. It does not add an alternate submit path or replace the transaction owner.

```text
validate identity / sequence / revisions
 -> Controller PREPARE
 -> SessionStore PREPARE
 -> dual-endpoint revalidation
 -> Controller COMMIT
 -> SessionStore COMMIT
 -> final endpoint equality check
 -> COMMITTED receipt and publish
```

On second-end commit failure, the coordinator compensates the first endpoint and aborts the other prepare. Compensation is idempotent. A failed compensation is recorded as `TRANSACTION_IN_DOUBT` and blocks later events and Scene Owner transfer. Scene Owner transfer continues through the same Orchestrator, Consumer and coordinator.
