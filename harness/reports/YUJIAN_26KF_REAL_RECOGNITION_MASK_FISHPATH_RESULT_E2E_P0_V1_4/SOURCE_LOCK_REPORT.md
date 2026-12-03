# Source Lock Report

| Field | Locked value |
|---|---|
| Repository / branch | pan277942135/Yujian_App / main |
| Main start for V1.4 | 22b60d3ea0576427b21758d01ee5722505c59e87 |
| V1.4 registration checkpoint | 048314af6a4c56d4685fe90b352a83dfad4df8d2 |
| Product fix source | 5eb88060e88cd652c84f6d481201acba4841c0a3 |
| Latest regression-test source | aff952a120c1b668ea8b4b1575fb888d7eb0955a |
| Parent V1.3 product source | 94a26d6b38f598eea7f1727ced392265bbfa338e |
| Parent V1.3 execution baseline | 5e3da1cf55ad8dd329dbd52ca24955db196b9cae |
| Control Plane revision | 048314af6a4c56d4685fe90b352a83dfad4df8d2 |
| Branching policy | Main-only; no product branch or PR |

V1.4 registration was committed in `b6e67f1ca7990611c50c9466e317210ad4f75f71` and `048314af6a4c56d4685fe90b352a83dfad4df8d2`. Exact registration Admission passed at `4ecae86a54a422fca19093d3d6d3e1dce122acc2`, Run 47015917850.

The product fix at 5eb preserves typed SlimSAM failure metadata through the Attempt boundary. It changed no model assets, tensor shapes, thresholds, preprocessing, class mapping, timing value or model lifecycle. Regression tests at aff952 add explicit N16 and N18 assertions plus the N20 GL-host instrumentation.

Exact-source Admission Run 47019056238 failed on 5eb because `WORK_EXECUTION_STATE.source_sha` still referenced the registration checkpoint. Local full Admission reproduced the source-provenance failure; Failure Gate id `a1b24b066cc5590a3740` recorded attempt 1. For retry, `WORK_EXECUTION_STATE.source_sha`, Project Master execution baseline, and exact test head identify aff952; product implementation remains source 5eb. Fresh Admission is pending.

Android CI Run 47019056253 completed successfully on exact product source 5eb. The all-module JVM tests, AndroidTest compilation, Debug assembly, assets, lint and Release Kotlin passed. API36 jobs were skipped. The report directory was not present at that checkout, so Delivery ZIP packaging was guarded off and upload/readback were skipped. The next Main checkpoint includes reports and tests; its exact-source CI and package/readback are pending.

The shared GitHub Actions page showed Sign in on 2026-12-03. No API36 physical UI dispatch was submitted. B010 historical originals are still missing. Preserve V1.3 P6/RUNNING and Goal V1.0 ACTIVE.
