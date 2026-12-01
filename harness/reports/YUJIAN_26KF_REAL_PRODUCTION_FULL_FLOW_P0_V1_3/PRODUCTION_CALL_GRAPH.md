# Production Call Graph

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **SOURCE_PATH_AND_LOGIC_TESTS_PASS**

The tested production route remains in the existing application owners:

```text
YujianApp Attempt/session/photo identity
  -> FishRecognitionPipeline
       -> Detector boundary
       -> DetectorRun + assessment
       -> synchronous Detector accepted receipt + Controller Detector Gate
       -> crop + Classifier boundary (TFLite tensor receipts)
       -> parallel ProcessingScene prewarm -> SlimSAM Vision Encoder
  -> RecognitionSubjectAttemptRunner
       -> FishSubjectPreviewEngine / SlimSamRuntimeManager
       -> SlimSamSegmenter.segment
            -> current cached real Encoder tensors + Detector prompt
            -> await CLASSIFIER READY and VISION_ENCODER READY
            -> validate attempt/photo/model hashes + prompt + Decoder session
            -> actual runMaskDecoder / ONNX session.run
            -> trusted Mask -> Contour/PStar -> FishPath dual-end commit
  -> existing renderer frame receipts -> shared scene stage clock -> Orb/Glyph
  -> RecognitionFullFlowOrchestrator -> Result snapshot/consumer/transaction
```

The new decoder boundary encloses the real `runMaskDecoder` call rather than a fixture/no-op. `VISION_ENCODER` readiness is published after `prepareImageEmbedding` has run and populated the Attempt's embedding cache. The branch barrier waits for both READY terminal states, fails closed on FAILED/TIMED_OUT, checks the shared Attempt deadline, then rechecks identity before Decoder admission.

Evidence limit: call-graph and JVM tests prove source ordering and ownership. They do not prove the installed APK executed ONNX, rendered GL pixels, or navigated a physical device to Result.
