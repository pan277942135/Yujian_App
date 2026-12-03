# Unit and Android Test Report

## Registration baseline

Android CI Run 47015917927 passed 751 JVM tests at exact SHA `4ecae86a54a422fca19093d3d6d3e1dce122acc2`, plus AndroidTest APK compilation, lint, Release Kotlin, model/asset checks, APK/package integrity and GitHub readback. API36/runtime jobs were skipped. This run predates the V1.4 implementation.

## V1.4 product source

Android CI Run 47019056253 completed **SUCCESS** on exact product source `5eb88060e88cd652c84f6d481201acba4841c0a3`. The all-module JVM test step, Camera runtime harness, AndroidTest APK compilation, Debug APK assembly, model/asset/tensor checks, lint and Release Kotlin compilation passed. The run summary does not expose an exact JVM case count; GitHub job logs were denied from this workspace, so no new total is inferred. Local targeted Gradle execution had previously stopped before test execution because the Java build client could not resolve the remote Gradle plugin through the workspace proxy.

All API36 preflight/runtime jobs were **SKIPPED**. The package step concluded success but emitted the report-directory guard because this report directory was not present in the 5eb checkout. Consequently the V1.4 Delivery ZIP upload, GitHub ZIP/APK redownload, byte comparison and readback record were all skipped. The run did upload exact-source Debug APK, runtime APK pair, Full-Surface APK, Recognition Processing QA APK and compiler diagnostics artifacts.

## Added checks awaiting CI

Test source commit `aff952a120c1b668ea8b4b1575fb888d7eb0955a` adds:

- N16: changed Geometry Version rejected by the production Result Consumer without mutating accepted state.
- N18: STATIC_RESULT's Result snapshot retains the classified species key and name.
- N20: Android instrumentation for the real GL host to verify it stops drawing after resource release.

These checks have not run in CI yet. N20 also has not run on an API36 device. Existing N17 Orb completion, N19 orchestration recreation/branch de-duplication and the N01–N15 JVM integration tests were included in the successful 5eb all-module JVM run, subject to the coverage limits in FULL_FLOW_INTEGRATION_REPORT.md.

## Gate status

V1.4 runtime test result: **NOT_RUN**. The added regression checks await exact-source CI, and physical/runtime gates remain blocked or unrun. Do not count skipped API36 jobs as passes.
