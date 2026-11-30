# Evidence Export Test Report

## JVM exporter verification

The full eight-module JVM suite ran `recognition-ui` tests containing `RecognitionEvidenceZipExporterTest`. The passing cases cover:

- unavailable evidence is marked instead of synthesized as empty files;
- archive copy preserves bytes for a document provider;
- archive entries match the manifest's content hashes;
- changed manifest and changed file hashes are rejected;
- original Mask PNG bytes and SHA survive packaging unchanged;
- a blocked Processing-stage snapshot still produces a verified diagnostic archive without invented Result evidence;
- concurrent writes do not corrupt immutable snapshot packaging or hashes;
- frame and logcat budgets and bounded command capture mark degraded/missing outcomes.

The suite validates the package/hash/content-verification logic with local fixtures. It does not execute the Android share/save picker, collect current device logcat or PixelCopy captures, or create a runtime ZIP from a Huawei Attempt.

## Result

`LOGIC_TEST_PASS` for the JVM archive packaging and verification helpers. Runtime device export is `NOT_RUN`; the task-supplied evidence ZIP was not present and its expected digest `b50ad3024f2ba65a522275425cb4b0511b9132db2f03a72846e8495cb44b9fd8` is not independently verified in this Work.

ZIP SHA256 for this report: `NOT_APPLICABLE` (tests use generated temporary fixture archives; no single test archive is retained as a deliverable).
