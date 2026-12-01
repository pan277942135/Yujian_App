package com.yujian.ai.ui.recognition.reveal

import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.yujian.ai.ui.waterlight.core.RecognitionSceneAnimationController
import com.yujian.ai.ui.waterlight.core.RecognitionSceneOwnerTransferReceipt

fun interface RecognitionMainThreadGuard {
    fun isMainThread(): Boolean
}

fun interface RecognitionMonotonicClock {
    fun uptimeMillis(): Long
}

object AndroidRecognitionMainThreadGuard : RecognitionMainThreadGuard {
    override fun isMainThread(): Boolean = Looper.myLooper() == Looper.getMainLooper()
}

object AndroidRecognitionMonotonicClock : RecognitionMonotonicClock {
    override fun uptimeMillis(): Long = SystemClock.uptimeMillis()
}

/** Single production consumer for all Result handoff events, including injected JVM fixtures. */
class RecognitionResultHandoffConsumer(
    private val mainThreadGuard: RecognitionMainThreadGuard = AndroidRecognitionMainThreadGuard,
    private val monotonicClock: RecognitionMonotonicClock = AndroidRecognitionMonotonicClock,
    val commitCoordinator: RecognitionResultHandoffCommitCoordinator = RecognitionResultHandoffCommitCoordinator(
        monotonicNowMs = monotonicClock::uptimeMillis,
    ),
) {
    fun consume(
        key: RecognitionRevealKey,
        event: RecognitionResultHandoffEvent,
        store: RecognitionRevealSessionStore,
        controller: RecognitionSceneAnimationController,
        preflightRejection: String? = null,
    ): RecognitionResultHandoffReceipt {
        if (!mainThreadGuard.isMainThread()) return reject(store, key, event, "HANDOFF_TRANSACTION_NOT_ON_MAIN_THREAD")
        val current = store.snapshot?.takeIf { it.matches(key) }
            ?: return reject(store, key, event, "STALE_ATTEMPT")
        val resultSnapshot = current.committedResultSnapshot
            ?: return reject(store, key, event, "RESULT_SNAPSHOT_MISSING")
        val transaction = RecognitionResultHandoffTransaction.create(
            event = event,
            snapshotId = resultSnapshot.snapshotId,
            snapshotContentHash = resultSnapshot.contentHash,
        )
        val outcome = commitCoordinator.commit(key, transaction, store, controller, preflightRejection)
        if (!outcome.accepted) {
            val reason = outcome.rejectionReason ?: "RESULT_TRANSACTION_REJECTED"
            store.recordRejectedResultHandoffEvent(key, event, reason)
            logWarning(
                "event=RESULT_CONSUMER_REJECTED accepted=false sessionId=${transaction.sessionId} " +
                    "attemptId=${transaction.attemptId} imageId=${transaction.imageId} photoSha256=${transaction.photoSha256} " +
                    "eventSequence=${transaction.eventSequence} substage=${transaction.substage.name} " +
                    "transactionId=${transaction.transactionId} payloadHash=${transaction.payloadHash} " +
                    "controllerRevision=${controller.resultHandoffTransactionRevision()} " +
                    "storeRevision=${store.resultHandoffTransactionRevision()} eventTimestamp=${transaction.eventTimestampMs} " +
                    "resultStatus=REJECTED rejectionReason=$reason compensated=${outcome.compensated} " +
                    "in_doubt=${outcome.transactionInDoubt}",
            )
            return RecognitionResultHandoffReceipt(
                accepted = false,
                rejectionReason = reason,
                resultSceneStable = store.snapshot?.resultHandoffState?.resultSceneStable == true,
            )
        }
        logInfo(
            "event=RESULT_CONSUMER_ACCEPTED accepted=true sessionId=${transaction.sessionId} " +
                "attemptId=${transaction.attemptId} imageId=${transaction.imageId} photoSha256=${transaction.photoSha256} " +
                "eventSequence=${transaction.eventSequence} substage=${transaction.substage.name} " +
                "transactionId=${transaction.transactionId} payloadHash=${transaction.payloadHash} " +
                "controllerRevision=${outcome.commitReceipt?.controllerRevision ?: controller.resultHandoffTransactionRevision()} " +
                "storeRevision=${outcome.commitReceipt?.storeRevision ?: store.resultHandoffTransactionRevision()} " +
                "eventTimestamp=${transaction.eventTimestampMs} resultStatus=ACCEPTED rejectionReason=NONE " +
                "committedAt=${outcome.commitReceipt?.committedAtUptimeMs}",
        )
        return RecognitionResultHandoffReceipt(
            accepted = true,
            resultSceneStable = store.snapshot?.resultHandoffState?.resultSceneStable == true,
        )
    }

    fun transferSceneOwner(
        key: RecognitionRevealKey,
        receipt: RecognitionSceneOwnerTransferReceipt,
        store: RecognitionRevealSessionStore,
        controller: RecognitionSceneAnimationController,
    ): Boolean = mainThreadGuard.isMainThread() &&
        commitCoordinator.transferSceneOwner(key, receipt, store, controller)

    private fun reject(
        store: RecognitionRevealSessionStore,
        key: RecognitionRevealKey,
        event: RecognitionResultHandoffEvent,
        reason: String,
    ): RecognitionResultHandoffReceipt {
        store.recordRejectedResultHandoffEvent(key, event, reason)
        logWarning(
            "accepted=false substage=${event.substage.name} reason=$reason sequence=${event.eventSequence} " +
                "session=${event.identity.sessionId} attempt=${event.identity.attemptId}",
        )
        return RecognitionResultHandoffReceipt(
            accepted = false,
            rejectionReason = reason,
            resultSceneStable = store.snapshot?.resultHandoffState?.resultSceneStable == true,
        )
    }

    private fun logInfo(message: String) {
        runCatching { Log.i(TAG, message) }
    }

    private fun logWarning(message: String) {
        runCatching { Log.w(TAG, message) }
    }

    companion object {
        private const val TAG = "RecognitionResultHandoff"
        private val productionConsumer by lazy { RecognitionResultHandoffConsumer() }

        /** Compatibility entry point used by Android Result Hosts; delegates to this same Consumer. */
        fun consume(
            key: RecognitionRevealKey,
            event: RecognitionResultHandoffEvent,
            store: RecognitionRevealSessionStore,
            controller: RecognitionSceneAnimationController,
        ): RecognitionResultHandoffReceipt = productionConsumer.consume(key, event, store, controller)

        fun transferSceneOwner(
            key: RecognitionRevealKey,
            receipt: RecognitionSceneOwnerTransferReceipt,
            store: RecognitionRevealSessionStore,
            controller: RecognitionSceneAnimationController,
        ): Boolean = productionConsumer.transferSceneOwner(key, receipt, store, controller)
    }
}
