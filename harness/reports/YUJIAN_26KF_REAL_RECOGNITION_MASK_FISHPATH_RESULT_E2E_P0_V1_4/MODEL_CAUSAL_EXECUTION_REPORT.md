# Model Causal Execution Report

## Static model contract

- Detector: YOLOX_NANO / DET_FISH_v0.3; 416x416 input, one fish class, output shape 1x3549x6; contract strong confidence 0.35, weak confidence 0.20, NMS IoU 0.45.
- Classifier: MODEL_CROP_M1_v0.2; TFLite input 1x3x224x224 float32, output 1x15 float32; class map contains 15 species.
- SlimSAM: Xenova/slimsam-77-uniform revision 5850ab45f587c112167512ffef949107115e26a0, Q8 quantized ONNX, CPU provider. Encoder outputs current-photo embeddings and positional embeddings; decoder consumes them with a current-attempt prompt.
- SHA-256 and byte sizes are in MODEL_ASSET_MANIFEST.json. Asset and tensor contracts were checked by the registration CI; exact-source Android CI was still running while this report was prepared.

## Causal source path

Detector Accepted is receipt-gated before downstream branches. Classifier and Encoder are launched through separate coroutine branches and joined at the Decoder barrier. Decoder admission binds the current session, attempt, PhotoIdentity, embedding digest and prompt evidence. A typed SlimSAM failure now crosses the Attempt boundary with its errorCode, stage and tensor metadata intact.

## Runtime evidence

Actual model invocation on a user photo, classifier top1, Encoder/Classifier overlap timing, Decoder input/output tensors, Mask PNG bytes/SHA, and native return codes are NOT_GENERATED for V1.4. A compiled test or model file is not a runtime invocation. No model threshold or asset was changed.
