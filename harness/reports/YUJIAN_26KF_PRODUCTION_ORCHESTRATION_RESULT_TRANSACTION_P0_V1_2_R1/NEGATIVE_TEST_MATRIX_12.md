# V1.2 Negative Test Matrix N01-N12

All 12 tests passed in `RecognitionFullFlowOrchestrationIntegrationTest` through `RecognitionFullFlowOrchestrator` and the production Result Consumer/Commit Coordinator with real Controller and SessionStore endpoints.

| ID | Rejected condition | Test | Result |
|---|---|---|---|
| N01 | Orb anchor measurement precedes Gate arm | `n01OrbAnchorMeasurementBeforeGateArmCannotSatisfyGate` | PASS |
| N02 | Untrusted mask cannot authorize FULL_REVEAL | `n02ClassifierSuccessWithUntrustedMaskDoesNotBecomeFullReveal` | PASS |
| N03 | Expired Decoder Attempt publishes no handoff | `n03ExpiredDecoderAttemptCannotPublishAResultHandoff` | PASS |
| N04 | FishPath prepare failure leaves no partial binding | `n04FishPathPrepareFailureLeavesNoPartialResultBinding` | PASS |
| N05 | Second FishPath endpoint failure compensates first | `n05SecondFishPathEndpointFailureCompensatesTheFirstEndpoint` | PASS |
| N06 | Missing Contour receipt cannot authorize stage | `n06MissingContourReceiptCannotAuthorizeContourStage` | PASS |
| N07 | Geometry change at 999ms invalidates Gold receipt | `n07GeometryChangeAt999MsInvalidatesTheFishGoldReceipt` | PASS |
| N08 | Missing Glyph path/draw receipt cannot stabilize name | `n08GlyphPathOrDrawReceiptMissingCannotStabilizeName` | PASS |
| N09 | Orb return receipt for another path is rejected | `n09OrbReturnReceiptForAnotherPathIsRejected` | PASS |
| N10 | Missing Result geometry rejects handoff | `n10MissingResultGeometryRejectsHandoff` | PASS |
| N11 | Result stable before Handoff ACK is rejected | `n11FinalStableMilestoneWithoutPriorHandoffAcknowledgementIsRejected` | PASS |
| N12 | Old Attempt event cannot mutate current snapshot | `n12OldAttemptEventCannotMutateTheCurrentSnapshot` | PASS |
