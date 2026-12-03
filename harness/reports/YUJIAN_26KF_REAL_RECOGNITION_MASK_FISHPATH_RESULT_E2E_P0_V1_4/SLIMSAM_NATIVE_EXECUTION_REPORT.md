# SlimSAM Native Execution Report

The app owns one SlimSamRuntimeManager. RecognitionRevealProductionRuntimeTest starts application preload, checks Vision Encoder and Decoder session readiness, defers full Encoder execution until the first photo, then uses FishSubjectPreviewEngine.generate/prepare in the production flow. The test records native session counts, leases, error paths, memory samples and model event timing when executed.

The runtime manifest pins the quantized CPU ONNX models and tensor contracts. Static test coverage includes SlimSamRuntimeCoordinatorTest, SlimSamNativeRunLifecycleTest, SlimSamNativePoisonClosureTest, SlimSamSessionReadinessTest, SlimSamDecoderAdmissionContractTest and SlimSamMemoryTelemetryTest.

No Android device/API36 instrumentation was run on V1.4 source. Thus Session READY, native run count, real embedding, decoder mask output, shutdown/leak state, and native-memory delta are NOT_RUN, not PASS. The existing production instrumentation source is not execution evidence.
