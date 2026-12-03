# Geometry and Anchor Gate Report

Source audit confirmed identity-bound layout producers for Processing geometry and ORB_ANCHOR. RecognitionGateDeadlineTracker can retain valid layout measurement received before the gate begins, then accept the cached receipt after gate arm without rewriting its measured timestamp. Render/output receipts retain post-arm timing requirements.

Trusted geometry requires matching session, attempt, image id, PhotoIdentity hash, source dimensions and geometry version. Missing or mismatched anchor/transform receipts reject the reveal geometry; the path builder does not synthesize a fixed BBox or viewport.

Existing source tests cover cached layout timing and geometry trust. V1.4 device layout, anchor coordinates, producer/consumer event order and measured geometry receipts are NOT_GENERATED. Final status: NOT_RUN.
