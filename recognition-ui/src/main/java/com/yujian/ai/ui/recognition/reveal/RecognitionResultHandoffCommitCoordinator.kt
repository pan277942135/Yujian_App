package com.yujian.ai.ui.recognition.reveal

import android.os.SystemClock
import android.util.Log
import com.yujian.ai.ui.waterlight.core.RecognitionSceneAnimationController
import com.yujian.ai.ui.waterlight.core.RecognitionSceneOwnerTransferReceipt

/** Failure injection is limited to transaction boundaries; endpoint validation always runs. */
interface RecognitionResultHandoffFailureInjector {
    fun beforeControllerCommit(transaction: RecognitionResultHandoffTransaction): String? = null
    fun beforeStoreCommit(transaction: RecognitionResultHandoffTransaction): String? = null
    fun beforeControllerCompensation(transaction: RecognitionResultHandoffTransaction): String? = null
    fun beforeStoreOwnerCommit(receipt: RecognitionSceneOwnerTransferReceipt): String? = null
}

object NoRecognitionResultHandoffFailures : RecognitionResultHandoffFailureInjector

data class RecognitionResultHandoffCommitOutcome(
    val commitReceipt: RecognitionResultHandoffCommitReceipt? = null,
    val rejectionReason: String? = null,
    val compensated: Boolean = false,
    val transactionInDoubt: Boolean = false,
) {
    val accepted: Boolean get() = commitReceipt?.isValid() == true && rejectionReason == null
}

/** Serializes the two endpoint commits and owns the idempotent transaction receipt ledger. */
class RecognitionResultHandoffCommitCoordinator(
    private val failures: RecognitionResultHandoffFailureInjector = NoRecognitionResultHandoffFailures,
    private val monotonicNowMs: () -> Long = SystemClock::uptimeMillis,
) {
    private val committed = linkedMapOf<String, RecognitionResultHandoffCommitReceipt>()
    private val payloadBySequence = linkedMapOf<String, String>()
    private val ledger = linkedMapOf<String, RecognitionResultHandoffTransactionLedgerEntry>()

    @Synchronized
    fun ledgerSnapshot(): List<RecognitionResultHandoffTransactionLedgerEntry> = ledger.values.toList()

    @Synchronized
    fun commit(
        key: RecognitionRevealKey,
        transaction: RecognitionResultHandoffTransaction,
        store: RecognitionRevealSessionStore,
        controller: RecognitionSceneAnimationController,
        preflightRejection: String? = null,
    ): RecognitionResultHandoffCommitOutcome {
        logTransaction("RESULT_TRANSACTION_BEGIN", transaction, controller, store, "STARTED", null)
        if (!transaction.isValid()) return reject(transaction, "TRANSACTION_CONTRACT_INVALID")
        if (transaction.sessionId != key.recognitionSessionId || transaction.attemptId != key.recognitionAttemptId) {
            return reject(transaction, "STALE_ATTEMPT")
        }
        if (store.isResultTransactionInDoubt(key) || controller.isResultTransactionInDoubt()) {
            return reject(transaction, "TRANSACTION_IN_DOUBT", inDoubt = true)
        }
        if (preflightRejection != null) return reject(transaction, preflightRejection)

        val existing = committed[transaction.transactionId]
        if (existing != null) {
            return if (existing.payloadHash == transaction.payloadHash) {
                RecognitionResultHandoffCommitOutcome(commitReceipt = existing)
            } else reject(transaction, "TRANSACTION_ID_PAYLOAD_CONFLICT")
        }

        val beforeController = controller.resultHandoffEndpointStateSnapshot()
        val beforeStore = store.resultHandoffEndpointStateSnapshot(key)
        val sequenceKey = "${transaction.sessionId}:${transaction.attemptId}:${transaction.eventSequence}"
        val payloadAtSequence = payloadBySequence[sequenceKey]
        val controllerEvent = beforeController.acceptedEvents.firstOrNull { it.eventSequence == transaction.eventSequence }
        val storeEvent = beforeStore.acceptedEvents.firstOrNull { it.eventSequence == transaction.eventSequence }
        if (payloadAtSequence != null && payloadAtSequence != transaction.payloadHash) {
            return reject(transaction, "EVENT_SEQUENCE_PAYLOAD_CONFLICT")
        }
        if (controllerEvent != null || storeEvent != null) {
            val exactAlreadyCommitted = controllerEvent == transaction.event && storeEvent == transaction.event &&
                controller.acceptedResultTransactionPayload(transaction.transactionId) == transaction.payloadHash &&
                store.acceptedResultTransactionPayload(transaction.transactionId) == transaction.payloadHash &&
                endpointsMatch(beforeController, beforeStore)
            if (!exactAlreadyCommitted) return reject(transaction, "EVENT_SEQUENCE_ALREADY_ACCEPTED")
            val receipt = makeReceipt(transaction, controller.resultHandoffTransactionRevision(), store.resultHandoffTransactionRevision())
            committed[transaction.transactionId] = receipt
            payloadBySequence[sequenceKey] = transaction.payloadHash
            ledger[transaction.transactionId] = transaction.entry(receipt, "COMMITTED_IDEMPOTENT")
            return RecognitionResultHandoffCommitOutcome(commitReceipt = receipt)
        }

        val controllerToken = controller.prepareResultHandoffTransaction(transaction)
        logTransaction("RESULT_CONTROLLER_PREPARE", transaction, controller, store,
            if (controllerToken != null) "ACCEPTED" else "REJECTED",
            if (controllerToken == null) "CONTROLLER_PREPARE_REJECTED" else null)
        if (controllerToken == null) return reject(transaction, "CONTROLLER_PREPARE_REJECTED")
        val storeToken = store.prepareResultHandoffTransaction(key, transaction)
        logTransaction("RESULT_STORE_PREPARE", transaction, controller, store,
            if (storeToken != null) "ACCEPTED" else "REJECTED",
            if (storeToken == null) "SESSION_STORE_PREPARE_REJECTED" else null)
        if (storeToken == null) {
            controller.abortPreparedResultHandoffTransaction(controllerToken)
            return reject(transaction, "SESSION_STORE_PREPARE_REJECTED")
        }
        if (!controller.isPreparedResultHandoffCurrent(controllerToken) ||
            !store.isPreparedResultHandoffCurrent(storeToken)
        ) {
            controller.abortPreparedResultHandoffTransaction(controllerToken)
            store.abortPreparedResultHandoffTransaction(storeToken)
            return reject(transaction, "PREPARED_TOKEN_EXPIRED")
        }

        val injectedControllerFailure = failures.beforeControllerCommit(transaction)
        if (injectedControllerFailure != null) {
            controller.abortPreparedResultHandoffTransaction(controllerToken)
            store.abortPreparedResultHandoffTransaction(storeToken)
            logTransaction("RESULT_CONTROLLER_COMMIT", transaction, controller, store, "REJECTED", injectedControllerFailure)
            return reject(transaction, injectedControllerFailure)
        }
        val controllerReceipt = controller.commitPreparedResultHandoffTransaction(controllerToken)
        logTransaction("RESULT_CONTROLLER_COMMIT", transaction, controller, store,
            if (controllerReceipt.accepted) "ACCEPTED" else "REJECTED", controllerReceipt.rejectionReason)
        if (!controllerReceipt.accepted) {
            controller.abortPreparedResultHandoffTransaction(controllerToken)
            store.abortPreparedResultHandoffTransaction(storeToken)
            return reject(transaction, controllerReceipt.rejectionReason ?: "CONTROLLER_COMMIT_REJECTED")
        }

        val injectedStoreFailure = failures.beforeStoreCommit(transaction)
        val storeReceipt = if (injectedStoreFailure == null) {
            store.commitPreparedResultHandoffTransaction(storeToken)
        } else RecognitionResultHandoffReceipt(false, injectedStoreFailure)
        logTransaction("RESULT_STORE_COMMIT", transaction, controller, store,
            if (storeReceipt.accepted) "ACCEPTED" else "REJECTED", storeReceipt.rejectionReason)
        if (!storeReceipt.accepted) {
            val controllerCompensated = failures.beforeControllerCompensation(transaction) == null &&
                controller.compensateResultHandoffTransaction(controllerToken)
            store.abortPreparedResultHandoffTransaction(storeToken)
            val restored = controllerCompensated &&
                sameEndpointBusinessState(controller.resultHandoffEndpointStateSnapshot(), beforeController) &&
                sameEndpointBusinessState(store.resultHandoffEndpointStateSnapshot(key), beforeStore)
            if (!restored) {
                controller.markResultTransactionInDoubt()
                store.markResultTransactionInDoubt(key)
                logTransaction("RESULT_TRANSACTION_COMPENSATION_FAILED", transaction, controller, store,
                    "TRANSACTION_IN_DOUBT", "COMPENSATION_FAILED_TRANSACTION_IN_DOUBT")
                return reject(transaction, "COMPENSATION_FAILED_TRANSACTION_IN_DOUBT", inDoubt = true)
            }
            logTransaction("RESULT_TRANSACTION_COMPENSATED", transaction, controller, store, "RESTORED",
                injectedStoreFailure ?: storeReceipt.rejectionReason)
            return reject(transaction, injectedStoreFailure ?: storeReceipt.rejectionReason ?: "SESSION_STORE_COMMIT_REJECTED", compensated = true)
        }

        val afterController = controller.resultHandoffEndpointStateSnapshot()
        val afterStore = store.resultHandoffEndpointStateSnapshot(key)
        if (!endpointsMatch(afterController, afterStore)) {
            val controllerCompensated = controller.compensateResultHandoffTransaction(controllerToken)
            val storeCompensated = store.compensateResultHandoffTransaction(storeToken)
            val restored = controllerCompensated && storeCompensated &&
                sameEndpointBusinessState(controller.resultHandoffEndpointStateSnapshot(), beforeController) &&
                sameEndpointBusinessState(store.resultHandoffEndpointStateSnapshot(key), beforeStore)
            if (!restored) {
                controller.markResultTransactionInDoubt()
                store.markResultTransactionInDoubt(key)
                logTransaction("RESULT_TRANSACTION_COMPENSATION_FAILED", transaction, controller, store,
                    "TRANSACTION_IN_DOUBT", "ENDPOINT_STATE_MISMATCH_COMPENSATION_FAILED")
                return reject(transaction, "ENDPOINT_STATE_MISMATCH_COMPENSATION_FAILED", inDoubt = true)
            }
            logTransaction("RESULT_TRANSACTION_COMPENSATED", transaction, controller, store, "RESTORED", "ENDPOINT_STATE_MISMATCH")
            return reject(transaction, "ENDPOINT_STATE_MISMATCH", compensated = true)
        }

        if (!store.publishCommittedResultHandoffTransaction(transaction, key)) {
            val controllerCompensated = controller.compensateResultHandoffTransaction(controllerToken)
            val storeCompensated = store.compensateResultHandoffTransaction(storeToken)
            val restored = controllerCompensated && storeCompensated &&
                sameEndpointBusinessState(controller.resultHandoffEndpointStateSnapshot(), beforeController) &&
                sameEndpointBusinessState(store.resultHandoffEndpointStateSnapshot(key), beforeStore)
            if (!restored) {
                controller.markResultTransactionInDoubt()
                store.markResultTransactionInDoubt(key)
                logTransaction("RESULT_TRANSACTION_COMPENSATION_FAILED", transaction, controller, store,
                    "TRANSACTION_IN_DOUBT", "PUBLISH_FAILED_COMPENSATION_FAILED")
                return reject(transaction, "PUBLISH_FAILED_COMPENSATION_FAILED", inDoubt = true)
            }
            logTransaction("RESULT_TRANSACTION_COMPENSATED", transaction, controller, store, "RESTORED", "STORE_PUBLISH_REJECTED")
            return reject(transaction, "STORE_PUBLISH_REJECTED", compensated = true)
        }

        // Gate receipts are published only after both commits; an unsuccessful observer leaves a retryable Controller outbox.
        controller.publishCommittedResultHandoffTransaction(transaction)
        val receipt = makeReceipt(transaction, controller.resultHandoffTransactionRevision(), store.resultHandoffTransactionRevision())
        committed[transaction.transactionId] = receipt
        payloadBySequence[sequenceKey] = transaction.payloadHash
        ledger[transaction.transactionId] = transaction.entry(receipt, "COMMITTED")
        logTransaction("RESULT_TRANSACTION_COMMITTED", transaction, controller, store, "ACCEPTED", null)
        logTransaction("RESULT_${transaction.substage.contractId.replace(".", "_")}_ACCEPTED", transaction,
            controller, store, "ACCEPTED", null)
        return RecognitionResultHandoffCommitOutcome(commitReceipt = receipt)
    }

    @Synchronized
    fun transferSceneOwner(
        key: RecognitionRevealKey,
        receipt: com.yujian.ai.ui.waterlight.core.RecognitionSceneOwnerTransferReceipt,
        store: RecognitionRevealSessionStore,
        controller: RecognitionSceneAnimationController,
    ): Boolean {
        logOwnerTransfer("SCENE_OWNER_TRANSFER_PREPARE", key, receipt, controller, store, "STARTED", null)
        if (store.isResultTransactionInDoubt(key) || controller.isResultTransactionInDoubt() || !receipt.isValid()) return false
        val controllerOwner = controller.resultHandoffEndpointStateSnapshot().sceneOwnerReceiptId
        val storeOwner = store.resultHandoffEndpointStateSnapshot(key).sceneOwnerReceiptId
        if (controllerOwner == receipt.receiptId && storeOwner == receipt.receiptId) return true
        if (controllerOwner != null || storeOwner != null) return false
        val controllerToken = controller.prepareSceneOwnerTransfer(receipt) ?: return false
        val storeToken = store.prepareSceneOwnerTransfer(key, receipt)
        if (storeToken == null) {
            controller.abortPreparedSceneOwnerTransfer(controllerToken)
            return false
        }
        if (!controller.isPreparedSceneOwnerTransferCurrent(controllerToken) ||
            !store.isPreparedSceneOwnerTransferCurrent(storeToken)
        ) {
            controller.abortPreparedSceneOwnerTransfer(controllerToken)
            store.abortPreparedSceneOwnerTransfer(storeToken)
            return false
        }
        logOwnerTransfer("SCENE_OWNER_TRANSFER_PREPARE", key, receipt, controller, store, "ACCEPTED", null)
        if (!controller.commitPreparedSceneOwnerTransfer(controllerToken)) {
            controller.abortPreparedSceneOwnerTransfer(controllerToken)
            store.abortPreparedSceneOwnerTransfer(storeToken)
            return false
        }
        val storeAccepted = failures.beforeStoreOwnerCommit(receipt) == null &&
            store.commitPreparedSceneOwnerTransfer(storeToken)
        if (!storeAccepted) {
            val compensated = controller.compensateSceneOwnerTransfer(controllerToken)
            store.abortPreparedSceneOwnerTransfer(storeToken)
            logOwnerTransfer(
                if (compensated) "SCENE_OWNER_TRANSFER_COMPENSATED" else "RESULT_TRANSACTION_COMPENSATION_FAILED",
                key, receipt, controller, store,
                if (compensated) "RESTORED" else "TRANSACTION_IN_DOUBT",
                "STORE_OWNER_COMMIT_REJECTED",
            )
            if (!compensated) {
                controller.markResultTransactionInDoubt()
                store.markResultTransactionInDoubt(key)
            }
            return false
        }
        val committedControllerOwner = controller.resultHandoffEndpointStateSnapshot().sceneOwnerReceiptId
        val committedStoreOwner = store.resultHandoffEndpointStateSnapshot(key).sceneOwnerReceiptId
        if (committedControllerOwner != receipt.receiptId || committedStoreOwner != receipt.receiptId) {
            val controllerRestored = controller.compensateSceneOwnerTransfer(controllerToken)
            val storeRestored = store.compensateSceneOwnerTransfer(storeToken)
            if (!controllerRestored || !storeRestored) {
                controller.markResultTransactionInDoubt()
                store.markResultTransactionInDoubt(key)
            }
            logOwnerTransfer(
                if (controllerRestored && storeRestored) "SCENE_OWNER_TRANSFER_COMPENSATED" else "RESULT_TRANSACTION_COMPENSATION_FAILED",
                key, receipt, controller, store,
                if (controllerRestored && storeRestored) "RESTORED" else "TRANSACTION_IN_DOUBT",
                "OWNER_ENDPOINT_MISMATCH",
            )
            return false
        }
        logOwnerTransfer("SCENE_OWNER_TRANSFER_COMMIT", key, receipt, controller, store, "ACCEPTED", null)
        return true
    }

    private fun reject(
        transaction: RecognitionResultHandoffTransaction,
        reason: String,
        compensated: Boolean = false,
        inDoubt: Boolean = false,
    ): RecognitionResultHandoffCommitOutcome {
        runCatching {
            Log.w(
                TAG,
                "event=${if (inDoubt) "RESULT_TRANSACTION_COMPENSATION_FAILED" else if (compensated) "RESULT_TRANSACTION_COMPENSATED" else "RESULT_TRANSACTION_ABORTED"} " +
                    "sessionId=${transaction.sessionId} attemptId=${transaction.attemptId} imageId=${transaction.imageId} " +
                    "photoSha256=${transaction.photoSha256} eventSequence=${transaction.eventSequence} " +
                    "substage=${transaction.substage.name} transactionId=${transaction.transactionId} " +
                    "payloadHash=${transaction.payloadHash} controllerRevision=-1 storeRevision=-1 " +
                    "eventTimestamp=${transaction.eventTimestampMs} resultStatus=${if (inDoubt) "TRANSACTION_IN_DOUBT" else if (compensated) "RESTORED" else "REJECTED"} " +
                    "rejectionReason=$reason",
            )
        }
        ledger[transaction.transactionId] = RecognitionResultHandoffTransactionLedgerEntry(
            transactionId = transaction.transactionId,
            payloadHash = transaction.payloadHash,
            eventSequence = transaction.eventSequence,
            substage = transaction.substage,
            controllerRevision = -1L,
            storeRevision = -1L,
            resultStatus = if (inDoubt) "TRANSACTION_IN_DOUBT" else "REJECTED",
            rejectionReason = reason,
        )
        return RecognitionResultHandoffCommitOutcome(
            rejectionReason = reason,
            compensated = compensated,
            transactionInDoubt = inDoubt,
        )
    }

    private fun makeReceipt(
        transaction: RecognitionResultHandoffTransaction,
        controllerRevision: Long,
        storeRevision: Long,
    ) = RecognitionResultHandoffCommitReceipt(
        receiptId = "result-commit:${transaction.transactionId}",
        transactionId = transaction.transactionId,
        payloadHash = transaction.payloadHash,
        eventSequence = transaction.eventSequence,
        controllerRevision = controllerRevision,
        storeRevision = storeRevision,
        committedAtUptimeMs = monotonicNowMs().coerceAtLeast(0L),
    )

    private fun RecognitionResultHandoffTransaction.entry(
        receipt: RecognitionResultHandoffCommitReceipt,
        status: String,
    ) = RecognitionResultHandoffTransactionLedgerEntry(
        transactionId = transactionId,
        payloadHash = payloadHash,
        eventSequence = eventSequence,
        substage = substage,
        controllerRevision = receipt.controllerRevision,
        storeRevision = receipt.storeRevision,
        resultStatus = status,
    )

    private fun endpointsMatch(
        controller: RecognitionResultHandoffEndpointState,
        store: RecognitionResultHandoffEndpointState,
    ): Boolean = controller.acceptedEvents == store.acceptedEvents &&
        controller.completedSubstages == store.completedSubstages &&
        controller.lastEventSequence == store.lastEventSequence &&
        controller.lastEventTimestampMs == store.lastEventTimestampMs &&
        controller.glyphReadiness == store.glyphReadiness &&
        controller.resultSceneStable == store.resultSceneStable

    private fun sameEndpointBusinessState(
        actual: RecognitionResultHandoffEndpointState,
        expected: RecognitionResultHandoffEndpointState,
    ): Boolean = actual.acceptedEvents == expected.acceptedEvents &&
        actual.completedSubstages == expected.completedSubstages &&
        actual.lastEventSequence == expected.lastEventSequence &&
        actual.lastEventTimestampMs == expected.lastEventTimestampMs &&
        actual.glyphReadiness == expected.glyphReadiness &&
        actual.resultSceneStable == expected.resultSceneStable &&
        actual.sceneOwnerReceiptId == expected.sceneOwnerReceiptId

    private fun logTransaction(
        eventName: String,
        transaction: RecognitionResultHandoffTransaction,
        controller: RecognitionSceneAnimationController,
        store: RecognitionRevealSessionStore,
        resultStatus: String,
        rejectionReason: String?,
    ) {
        runCatching {
            Log.i(
                TAG,
                "event=$eventName sessionId=${transaction.sessionId} attemptId=${transaction.attemptId} " +
                    "imageId=${transaction.imageId} photoSha256=${transaction.photoSha256} " +
                    "eventSequence=${transaction.eventSequence} substage=${transaction.substage.name} " +
                    "transactionId=${transaction.transactionId} payloadHash=${transaction.payloadHash} " +
                    "controllerRevision=${controller.resultHandoffTransactionRevision()} " +
                    "storeRevision=${store.resultHandoffTransactionRevision()} " +
                    "eventTimestamp=${transaction.eventTimestampMs} resultStatus=$resultStatus " +
                    "rejectionReason=${rejectionReason ?: "NONE"}",
            )
        }
    }

    private fun logOwnerTransfer(
        eventName: String,
        key: RecognitionRevealKey,
        receipt: RecognitionSceneOwnerTransferReceipt,
        controller: RecognitionSceneAnimationController,
        store: RecognitionRevealSessionStore,
        resultStatus: String,
        rejectionReason: String?,
    ) {
        runCatching {
            Log.i(
                TAG,
                "event=$eventName sessionId=${key.recognitionSessionId} attemptId=${key.recognitionAttemptId} " +
                    "imageId=${receipt.photoId} photoSha256=${receipt.photoIdentityHash} " +
                    "eventSequence=${receipt.handoffAckEventSequence} substage=RESULT_SCENE_HANDOFF " +
                    "transactionId=owner:${receipt.receiptId} payloadHash=${receipt.snapshotContentHash} " +
                    "controllerRevision=${controller.resultHandoffTransactionRevision()} " +
                    "storeRevision=${store.resultHandoffTransactionRevision()} " +
                    "eventTimestamp=${receipt.transferredAtUptimeMs} resultStatus=$resultStatus " +
                    "rejectionReason=${rejectionReason ?: "NONE"}",
            )
        }
    }

    private companion object {
        const val TAG = "RecognitionResultTxn"
    }
}
