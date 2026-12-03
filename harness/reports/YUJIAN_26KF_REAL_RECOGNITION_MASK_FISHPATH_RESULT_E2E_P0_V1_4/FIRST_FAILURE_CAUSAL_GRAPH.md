# First Failure Causal Graph

## First V1.4 product defect observed: typed SlimSAM failure detail lost at Attempt boundary

```text
SlimSAM Native / model layer throws SlimSamModelException
  (errorCode, stage, message, tensorMetadata, original cause)
       |
       v
RecognitionSubjectAttemptRunner.toFishSubjectFailureResult(Throwable)
       |
       +-- before V1.4: only top-level RecognitionStageFailureException and
       |   StaleRecognitionAttemptException were typed
       +-- nested or direct SlimSamModelException fell through to
           MODEL_INFERENCE_FAILED
       |
       v
Attempt result lacked the SlimSAM code, stage, and tensor metadata needed
to identify the first native/model failure boundary
```

Root cause: CONFIRMED by source inspection of the actual producer and consumer. It is a diagnostic causal defect, not proof that a specific device crash occurred. Repair in 5eb88060e88cd652c84f6d481201acba4841c0a3: scan the bounded cause chain for typed stage, SlimSAM, and stale-attempt failures; forward SlimSAM code, message, stage, and tensor metadata; retain outer exception class, root cause and stack; preserve generic behavior for unknown exceptions. Two tests cover direct and wrapped SlimSamModelException.

## Separate control-plane failure during this run

```text
Source commit 5eb88060e88cd652c84f6d481201acba4841c0a3 pushed to Main
  -> WES.source_sha still 048314af registration checkpoint
  -> exact-head Admission rejected four changed code/workflow/test paths
  -> local validator reproduced stale provenance
  -> Failure Gate a1b24b066cc5590a3740 recorded first attempt
  -> WES.source_sha and Project Master execution baseline point to latest test source
     aff952a120c1b668ea8b4b1575fb888d7eb0955a
  -> product implementation parent remains 5eb88060e88cd652c84f6d481201acba4841c0a3
  -> report/state checkpoint is pending push; fresh Admission and report-aware CI follow
```

Actions job-log download returned Forbidden, so this report uses the remote run/job status plus local same-source reproduction, not an unseen hosted log. No runtime FIRST_FAILURE from Detector, ONNX, Mask, GPU or Result is available; those remain NOT_RUN.
