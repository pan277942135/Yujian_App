# Result Snapshot Contract Audit

Source: `17a29a990a25b590ca7f7e61946172eae629456d`. Snapshot schema is version 2 and canonical content hashing includes the explicit outcome.

| Outcome | Required facts | Rejected cases |
|---|---|---|
| FULL_REVEAL | Ready Classifier, trusted Mask, closed Contour, current PStar and valid bound FishPath | Missing/stale identity or geometry/path evidence |
| ORB_ONLY | Ready Classifier, current photo, untrusted/failed Mask, no trusted contour claim, no FishPath | Trusted Mask or forged/stale path |
| STATIC_RESULT | Ready Classifier and valid Session/Attempt/Photo/Model/Detector/Classifier identities; actual Mask/Contour states preserved; optional PStar/Path validated if present | Classifier failure, invalid identity, forged PStar/FishPath, stale Attempt |
| CLASSIFICATION_FAILED | Existing failed-classifier contract | Navigation/static fallback |

Tests using the real SnapshotCommitter cover trusted full reveal, untrusted OrbOnly, trusted and untrusted static outcomes, pending mask, failed classifier rejection, invalid photo, fabricated path, idempotent retry, same-attempt conflict and stale attempt. Repeated exact commit is idempotent; altered contents conflict.

Repository search found no durable serialized `RecognitionResultSnapshot` read path requiring migration. The schema bump is explicit; no speculative migration reader was added.
