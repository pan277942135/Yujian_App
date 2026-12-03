# Result Transaction Report

RecognitionResultHandoffConsumer coordinates a transaction across the Controller and SessionStore. Prepare tokens bind endpoint revisions and the same transaction payload. Commit failure compensates the first endpoint; failed compensation is marked in-doubt; exact retry is idempotent; Scene Owner Transfer requires a committed handoff acknowledgement.

RecognitionResultHandoffTransactionTest contains production-consumer tests for both-end commit, prepare rejection, controller/store commit failure, compensation, retry identity, token revision expiry and owner transfer. The all-module JVM test task passed in Android CI Run 47019056253 on exact product source 5eb88060e88cd652c84f6d481201acba4841c0a3. API36/runtime did not execute; the transaction suite is logic evidence only.

No V1.4 Android user journey reached Result through the production Home/Picker consumer on a device. Result 13.1–13.5 navigation and final transaction evidence are NOT_RUN.
