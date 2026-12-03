# Production Call Graph

```text
Camera / Photo Picker
  -> RecognitionImageStore canonical pixels + PhotoIdentity
  -> RecognitionSession + Attempt identity
  -> FishRecognitionPipeline real YOLOX Detector
  -> RecognitionFullFlowOrchestrator.acceptDetectorResultAndDispatch
       -> Controller Detector Gate + SessionStore Detector Accepted Receipt
       -> independent Classifier and SlimSAM Vision Encoder branches
  -> SlimSAM embedding + current Attempt Prompt
  -> decoder admission barrier (identity, embedding hash, prompt, session, deadline)
  -> SlimSamRuntimeManager / SlimSamSegmenter decoder
  -> trusted Mask file + SHA + geometry metadata
  -> RecognitionMaskContourExtractor -> closed Contour in canonical photo space
  -> PStar contact point and transformed FishPath candidate
  -> Controller and SessionStore FishPath Prepare / Commit
  -> RecognitionFishFocus Contour A / B / C draw receipts
  -> 1000 ms Fish Stability gate
  -> Orb return and stage-clock dissolve
  -> SpeciesNameReveal glyph path from classifier top1 speciesName
  -> Name Stable receipt
  -> RecognitionResultSnapshot
  -> RecognitionResultHandoffConsumer dual-end transaction and scene-owner transfer
  -> Result 13.1–13.5 consumer navigation
```

Key implementation points: RecognitionFullFlowOrchestrator.kt owns Detector acceptance, parallel join and decoder admission; RecognizingScreen.kt wires production events and geometry; RecognitionSubjectAttemptRunner.kt owns the subject attempt and failure boundary; RecognitionRevealSessionStore.kt and RecognitionRevealController.kt own shared state; RecognitionFishFocus.kt produces contour drawing receipts; RecognitionResultHandoffConsumer and RecognitionResultHandoffTransactionTest cover Result transaction semantics.

This is a source-level graph. The V1.4 runtime edge-by-edge event trace is NOT_GENERATED because no exact-source device execution was run.
