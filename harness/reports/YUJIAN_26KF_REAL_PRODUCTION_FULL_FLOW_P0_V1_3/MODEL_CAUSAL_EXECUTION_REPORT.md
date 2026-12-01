# Model Causal Execution Report

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **LOGIC_PASS_MODEL_RUNTIME_NOT_RUN**

- Detector output is now tied to one `RecognitionSceneIdentity` (session, attempt, image, canonical photo SHA/version), model ID/version/SHA, normalized box/confidence, canonical detection-output SHA and receipt ID.
- Production pipeline invokes the OUTLINE callback before proceeding to crop/Classifier; the UI accepts that exact detector result into SessionStore and Controller before downstream branch execution.
- Classifier evidence requires valid input and output receipts, same inference ID/model identity, current session/attempt/photo/canonical pixel SHA, model SHA, and the actual prediction model ID.
- Classifier and Vision Encoder remain independent concurrent branches. The Decoder boundary waits for both READY states and rejects failure, timeout, stale Attempt, deadline expiry or invalid evidence.
- Encoder evidence passed into Decoder is hashed from the full content of both real embedding buffers. Prompt hash is deterministic from normalized prompt point values/labels. Model/session hashes come from the loaded SlimSAM runtime.
- Tests: parallel branch overlap, Decoder barrier while each branch is RUNNING, stale Classifier output rejection, stale embedding/prompt rejection, and pre-Detector rejection passed in the 751-test regression.

`MODEL_ASSET_MANIFEST.json` and APK packaging checks confirm bytes/identity. They do not establish an inference occurred. Actual Detector/Classifier/Encoder/Decoder invocation, latency and output tensors remain NOT_RUN pending API36/device execution.
