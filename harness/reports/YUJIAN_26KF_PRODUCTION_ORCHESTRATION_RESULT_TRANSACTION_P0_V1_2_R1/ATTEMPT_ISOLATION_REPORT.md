# Attempt Isolation Report

The five-round integration test exercises A success, B photo replacement, C mask failure, D timeout and E success. It verifies SessionStore snapshot replacement, photo/model identity, Mask/Embedding/Path/Result isolation, old event rejection, and successful delivery on the new Attempt. The R1 ViewModel test also proves the same Attempt runtime/deadline is retained across recreation while a new Attempt receives a distinct 60,000ms deadline.

Test class: `RecognitionFullFlowOrchestrationIntegrationTest`; result: PASS as part of 289/289 recognition-ui JVM tests. All payloads are `TEST_FIXTURE`; no native runtime lifecycle was exercised.
