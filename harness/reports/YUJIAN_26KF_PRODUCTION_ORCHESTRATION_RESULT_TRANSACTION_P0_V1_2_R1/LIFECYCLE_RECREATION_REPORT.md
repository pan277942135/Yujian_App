# Lifecycle Recreation Report

`RecognitionAttemptRuntimeViewModel` retains the current Attempt runtime so SessionStore, Scene Controller, Gate tracker, Orchestrator and original Attempt deadline remain the same owner graph through Activity recreation. The app screen reuses the retained runtime and restores Classifier/subject result state instead of creating a second state owner or restarting model work.

The recreation suite covers Photo Selected, Detector complete, Classifier complete, SlimSAM in progress, FishPath complete, before Result Handoff and Result visible checkpoints. It asserts owner identity, no duplicate Attempt/Result commit, and preservation of completed outcome.

`RecognitionOrchestratorRecreationTest`: 2 tests passed within recognition-ui's 289/289. This is JVM/Robolectric lifecycle logic only, not a real Activity/device lifecycle run.
