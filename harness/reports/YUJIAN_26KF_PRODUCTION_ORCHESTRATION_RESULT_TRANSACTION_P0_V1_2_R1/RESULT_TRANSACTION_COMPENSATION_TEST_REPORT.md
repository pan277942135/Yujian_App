# Result Transaction Compensation Test Report

The full `recognition-ui:testDebugUnitTest` suite passed. `RecognitionResultHandoffTransactionTest` and the existing coordinator tests exercised transaction identity/hash stability, prepare rejection without endpoint mutation, retry idempotency, valid two-end commit, Controller commit failure, Store commit failure with compensation, revision/sequence conflict, repeated compensation, compensation failure/in-doubt, and Scene Owner transfer rejection/acceptance. All tests use the production Consumer and coordinator with deterministic failure injection; endpoint state is checked before and after each failure.

Exact module result: 289/289 passed, 0 failures, 0 errors, 0 skips. Evidence class is `TEST_FIXTURE`; no device transaction is claimed.
