# Cross-Layer Call Graph

```text
YujianApp / RecognizingScreen callbacks
    -> RecognitionFullFlowOrchestrator.dispatch/reconcile
       -> validate session + attempt + photo identity
       -> RecognitionSceneAnimationController (stage / SceneClock / receipts)
       -> RecognitionRevealSessionStore (classifier, mask, contour, paths)
       -> RecognitionGateDeadlineTracker (original Gate clocks)
       -> RecognitionRevealDecisionGate
       -> select FULL_REVEAL | ORB_ONLY | STATIC_RESULT | CLASSIFICATION_FAILED
       -> RecognitionSnapshotCommitter (schema v2; commit-once)
       -> RecognitionResultHandoffCommitCoordinator / production Consumer
          -> Controller PREPARE + SessionStore PREPARE
          -> Controller COMMIT + SessionStore COMMIT
          -> compensation/abort on partial failure
       -> attach committed result and transfer Scene Owner through the same Orchestrator
```

Model boundary after valid Detector: Classifier and Vision Encoder may overlap; Decoder admission requires current attempt embedding, prompt, photo/model identity, READY decoder session and the shared Attempt deadline. Test evidence uses deterministic `TEST_FIXTURE` adapters at model native I/O and physical-frame presentation boundaries. No device inference is claimed.
