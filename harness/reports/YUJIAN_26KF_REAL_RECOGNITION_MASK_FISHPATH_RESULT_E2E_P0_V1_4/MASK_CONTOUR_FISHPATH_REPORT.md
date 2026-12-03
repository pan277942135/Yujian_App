# Mask, Contour and FishPath Report

The source chain accepts only a READY subject result with GOOD quality, valid Mask dimensions, current photo/session/attempt identity and a SHA-256 matching both the Mask metadata and actual file bytes. The contour extractor requires a closed contour, a valid termination reason and a minimum point count, then maps segments into canonical-photo coordinates.

PStar contact derives from the Mask-bound photo snapshot. FishPath candidates use the measured source-to-viewport transform and current identity. Controller and SessionStore both prepare the same binding; a commit receipt is required before the path is considered bound. Existing tests cover identity mismatch and compensation when one endpoint rejects.

No V1.4 real Mask PNG, Contour JSON, PStar contact, or two-end FishPath commit receipt was produced. Hashes, paths and identity continuity are NOT_RUN at runtime.
