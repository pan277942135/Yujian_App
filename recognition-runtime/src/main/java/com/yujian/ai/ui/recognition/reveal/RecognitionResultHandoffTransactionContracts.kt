package com.yujian.ai.ui.recognition.reveal

import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import java.security.MessageDigest

/** Attempt-scoped transaction envelope around the frozen Result event contract. */
data class RecognitionResultHandoffTransaction(
    val transactionId: String,
    val payloadHash: String,
    val snapshotId: String,
    val snapshotContentHash: String,
    val event: RecognitionResultHandoffEvent,
) {
    val sessionId: String get() = event.identity.sessionId
    val attemptId: String get() = event.identity.attemptId
    val imageId: String get() = event.identity.imageId
    val photoSha256: String get() = event.identity.photoSha256.orEmpty()
    val photoIdentity get() = event.identity.photoIdentity
    val eventSequence: Long get() = event.eventSequence
    val eventTimestampMs: Long get() = event.monotonicTimestampMs
    val substage: ResultHandoffSubstage get() = event.substage
    val resultIdentity: String get() = event.resultIdentity
    val geometryVersion: Long get() = event.geometryVersion

    fun isValid(): Boolean = sessionId.isNotBlank() && attemptId.isNotBlank() && imageId.isNotBlank() &&
        photoSha256.isNotBlank() && photoIdentity?.isValid() == true && eventSequence > 0L &&
        eventTimestampMs >= 0L && substage in ResultHandoffSubstage.entries &&
        resultIdentity.isNotBlank() && geometryVersion > 0L && snapshotId.isNotBlank() &&
        snapshotContentHash.matches(SHA256) && payloadHash.matches(SHA256) &&
        transactionId == transactionId(sessionId, attemptId, eventSequence, payloadHash) &&
        payloadHash == payloadHash(event, snapshotId, snapshotContentHash)

    companion object {
        private val SHA256 = Regex("(?i)^[a-f0-9]{64}$")

        fun create(
            event: RecognitionResultHandoffEvent,
            snapshotId: String,
            snapshotContentHash: String,
        ): RecognitionResultHandoffTransaction {
            val payloadHash = payloadHash(event, snapshotId, snapshotContentHash)
            return RecognitionResultHandoffTransaction(
                transactionId = transactionId(
                    event.identity.sessionId,
                    event.identity.attemptId,
                    event.eventSequence,
                    payloadHash,
                ),
                payloadHash = payloadHash,
                snapshotId = snapshotId,
                snapshotContentHash = snapshotContentHash,
                event = event,
            )
        }

        fun payloadHash(
            event: RecognitionResultHandoffEvent,
            snapshotId: String,
            snapshotContentHash: String,
        ): String {
            val stableReceipt = event.resultStableRenderReceipt?.let { receipt ->
                receipt.copy(
                    completedPrerequisites = receipt.completedPrerequisites
                        .sortedBy { it.ordinal }
                        .toCollection(linkedSetOf()),
                )
            }
            val canonicalEvent = event.copy(resultStableRenderReceipt = stableReceipt)
            val fields = listOf(
                "session" to event.identity.sessionId,
                "attempt" to event.identity.attemptId,
                "image" to event.identity.imageId,
                "photoSha256" to event.identity.photoSha256.orEmpty(),
                "photoIdentity" to event.identity.photoIdentity.toString(),
                "sequence" to event.eventSequence.toString(),
                "timestamp" to event.monotonicTimestampMs.toString(),
                "substage" to event.substage.name,
                "resultIdentity" to event.resultIdentity,
                "geometryVersion" to event.geometryVersion.toString(),
                "snapshotId" to snapshotId,
                "snapshotContentHash" to snapshotContentHash,
                "event" to canonicalEvent.toString(),
            )
            val canonical = buildString {
                fields.forEach { (name, value) -> append(name.length).append(':').append(name)
                    .append(value.length).append(':').append(value).append(';') }
            }
            return sha256(canonical)
        }

        fun transactionId(sessionId: String, attemptId: String, sequence: Long, payloadHash: String): String =
            "result:$sessionId:$attemptId:$sequence:$payloadHash"

        private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}

data class RecognitionControllerResultPreparedToken(
    val tokenId: String,
    val transactionId: String,
    val payloadHash: String,
    val eventSequence: Long,
    val controllerRevision: Long,
)

data class RecognitionSessionStoreResultPreparedToken(
    val tokenId: String,
    val transactionId: String,
    val payloadHash: String,
    val eventSequence: Long,
    val storeRevision: Long,
)

data class RecognitionControllerSceneOwnerPreparedToken(
    val tokenId: String,
    val receiptId: String,
    val controllerRevision: Long,
)

data class RecognitionSessionStoreSceneOwnerPreparedToken(
    val tokenId: String,
    val receiptId: String,
    val storeRevision: Long,
)

data class RecognitionResultHandoffEndpointState(
    val acceptedEvents: List<RecognitionResultHandoffEvent>,
    val completedSubstages: Set<ResultHandoffSubstage>,
    val lastEventSequence: Long,
    val lastEventTimestampMs: Long,
    val glyphReadiness: RecognitionGlyphReadiness,
    val resultSceneStable: Boolean,
    val stage: RecognitionSceneStage? = null,
    val sceneOwnerReceiptId: String? = null,
)

data class RecognitionResultHandoffTransactionLedgerEntry(
    val transactionId: String,
    val payloadHash: String,
    val eventSequence: Long,
    val substage: ResultHandoffSubstage,
    val controllerRevision: Long,
    val storeRevision: Long,
    val resultStatus: String,
    val rejectionReason: String? = null,
)

data class RecognitionResultHandoffCommitReceipt(
    val receiptId: String,
    val transactionId: String,
    val payloadHash: String,
    val eventSequence: Long,
    val controllerRevision: Long,
    val storeRevision: Long,
    val committedAtUptimeMs: Long,
) {
    fun isValid(): Boolean = receiptId.isNotBlank() && transactionId.isNotBlank() &&
        payloadHash.matches(Regex("(?i)^[a-f0-9]{64}$")) && eventSequence > 0L &&
        controllerRevision >= 0L && storeRevision >= 0L && committedAtUptimeMs >= 0L
}
