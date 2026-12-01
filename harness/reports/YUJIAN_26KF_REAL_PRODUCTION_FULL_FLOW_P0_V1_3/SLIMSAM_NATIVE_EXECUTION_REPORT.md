# SlimSAM Native Execution Report

- Task: `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`
- Repository/branch: `pan277942135/Yujian_App` / `main`
- Product source SHA: `94a26d6b38f598eea7f1727ced392265bbfa338e`
- V1.2 R1 product parent: `17a29a990a25b590ca7f7e61946172eae629456d`
- Report date: 2026-12-01 UTC
- Gate status: **ASSET_AND_ADMISSION_LOGIC_PASS_NATIVE_RUNTIME_NOT_RUN**

- Packaged Vision Encoder ONNX: 8,882,165 bytes, SHA256 `cce23c7b2e5d4f330932738fb67ba518e04b0d99ccdd1cccd22a7da4e01f2971`.
- Packaged prompt/Mask Decoder ONNX: 4,903,810 bytes, SHA256 `cb90b279f549d2cab7fd6e20c38522438c65d84bdcca3d2a764cff7d857fdce2`.
- SlimSAM assets and Tensor contracts are intact in the exact-source APK. Real Encoder receipts hash both full 1×256×64×64 float outputs; prompt evidence hashes actual prompt points; Decoder admission wraps native `session.run`.
- Original exception class, root cause and stack are retained in failure results and diagnostics. This makes a future device failure diagnosable; it is not evidence that the previous native error has been eliminated.
- No local device/ADB or API36 emulator exists. ONNX session initialization, `OrtSession.run`, Mask quality, native termination, and resource cleanup on actual hardware are NOT_RUN. No Native Heap/PSS/RSS values were measured.
