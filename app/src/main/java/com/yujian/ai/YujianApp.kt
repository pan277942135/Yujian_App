package com.yujian.ai

import android.net.Uri
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import android.content.ClipData
import android.content.ClipboardManager
import androidx.core.content.FileProvider
import com.yujian.ai.ai.RecognitionAttemptDiagnostics
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import com.yujian.ai.ui.home.CaptureEntryButtonHandoff
import com.yujian.ai.ui.home.CaptureNavigationTransition
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.yujian.ai.ai.FishRecognitionPipeline
import com.yujian.ai.ai.RecognitionModelIdentity
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.ai.subject.FishSubjectPreviewEngine
import com.yujian.ai.ai.subject.SlimSamDecoderExecutionBoundary
import com.yujian.ai.ai.subject.SlimSamDecoderRuntimeEvidence
import com.yujian.ai.ai.subject.FishSubjectModelManager
import com.yujian.ai.ai.subject.SubjectModelState
import com.yujian.ai.ai.subject.SubjectModelStatus
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.auth.ApiException
import com.yujian.ai.auth.AuthRepository
import com.yujian.ai.catches.CatchRepository
import com.yujian.ai.catches.CatchLocalOverlayStore
import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.catches.BsideStatus
import com.yujian.ai.catches.GuestCatchRepository
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.feedback.FeedbackRepository
import com.yujian.ai.inference.InferenceAsset
import com.yujian.ai.inference.InferenceRecorder
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.knowledge.FishKnowledgeDetail
import com.yujian.ai.knowledge.FishKnowledgeRepository
import com.yujian.ai.model.DemoData
import com.yujian.ai.model.RecognitionPrediction
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.session.UserSessionManager
import com.yujian.ai.presentation.presentationSpeciesName
import com.yujian.ai.privacy.AccountPrivacyCapabilities
import com.yujian.ai.privacy.PrivacyPromptFrequency
import com.yujian.ai.privacy.PrivacyPromptFrequencyStore
import com.yujian.ai.privacy.canPrompt
import com.yujian.ai.privacy.recordDismissal
import com.yujian.ai.privacy.suppressAfterManualWithdrawal
import com.yujian.ai.ui.screens.FishGuideHomeScreen
import com.yujian.ai.ui.screens.FishSpeciesDetailScreen
import com.yujian.ai.ui.screens.HomeScreen
import com.yujian.ai.ui.screens.IdentifyScreen
import com.yujian.ai.ui.auth.LoginV2Screen
import com.yujian.ai.ui.auth.RegisterV2Screen
import com.yujian.ai.ui.screens.MyScreen
import com.yujian.ai.ui.recorddate.RecordCalendarScreen
import com.yujian.ai.ui.screens.MyCatchesDayDetailScreen
import com.yujian.ai.ui.screens.AccountMyScreen
import com.yujian.ai.ui.screens.AccountLoginScreen
import com.yujian.ai.ui.screens.AboutYujianScreen
import com.yujian.ai.ui.screens.ChangePasswordScreen
import com.yujian.ai.ui.screens.ComingSoonKind
import com.yujian.ai.ui.screens.ComingSoonSheet
import com.yujian.ai.ui.screens.CorrectionConsentPromptSheet
import com.yujian.ai.ui.screens.DataPrivacyScreen
import com.yujian.ai.ui.screens.EditProfileScreen
import com.yujian.ai.ui.screens.LegalDocumentScreen
import com.yujian.ai.ui.screens.RecognitionIssueScreen
import com.yujian.ai.ui.screens.RecognitionResultScreen
import com.yujian.ai.ui.recognition.diagnostics.RecognitionEvidenceIdentity
import com.yujian.ai.ui.recognition.diagnostics.RecognitionSessionEvidenceRecorder
import com.yujian.ai.ui.recognition.diagnostics.RecognitionPixelCopyGateEvent
import com.yujian.ai.ui.screens.RecognitionSaveDestination
import com.yujian.ai.ui.identify.RecognitionUiState
import com.yujian.ai.ui.identify.RecognitionFirstCaptureGuideStore
import com.yujian.ai.ui.identify.RecognitionFirstCaptureGuideOverlay
import com.yujian.ai.ui.identify.RecognitionCaptureEntryDestination
import com.yujian.ai.ui.identify.resolveFirstCaptureEntryDestination
import com.yujian.ai.ui.identify.resolveRecognitionResultState
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealKey
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealHandoff
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealSessionStore
import com.yujian.ai.ui.recognition.reveal.RecognitionAttemptRuntimeViewModel
import com.yujian.ai.ui.recognition.reveal.matches
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionGate
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import com.yujian.ai.ui.recognition.reveal.RecognitionResultNavigationReadiness
import com.yujian.ai.ui.recognition.reveal.RecognitionFullFlowOrchestrator
import com.yujian.ai.ui.recognition.reveal.RecognitionModelBranch
import com.yujian.ai.ui.recognition.reveal.RecognitionDecoderAdmissionEvidence
import com.yujian.ai.ui.recognition.reveal.RecognitionDecoderPromptEvidence
import com.yujian.ai.ui.recognition.reveal.RecognitionDecoderSessionEvidence
import com.yujian.ai.ui.recognition.reveal.RecognitionModelOutputEvidence
import com.yujian.ai.ui.recognition.reveal.RecognitionOrchestratorGatePort
import com.yujian.ai.ui.recognition.reveal.RecognitionGateSatisfaction
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultProductionEvidenceWriter
import com.yujian.ai.ui.screens.RecognizingScreen
import com.yujian.ai.ui.screens.RecognitionSubjectAttemptRunner
import com.yujian.ai.ui.waterlight.core.RecognitionProgressDisplayMode
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStageEvent
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStageEventAction
import com.yujian.ai.ui.waterlight.core.RecognitionGateDeadlinePolicyV1
import com.yujian.ai.ui.waterlight.core.RecognitionGateEvent
import com.yujian.ai.ui.waterlight.core.RecognitionGateId
import com.yujian.ai.ui.waterlight.core.RecognitionGateIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionGateRunStatus
import com.yujian.ai.ui.waterlight.core.RecognitionGateReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionGateProducerEvent
import com.yujian.ai.ui.waterlight.core.RecognitionSceneGateRequirements
import com.yujian.ai.ui.waterlight.core.isActiveForGateArm
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneOwnerTransferReceipt
import com.yujian.ai.ui.home.CatchArchiveState
import com.yujian.ai.ui.home.HomeState
import com.yujian.ai.ui.home.resolveHomeState
import com.yujian.ai.ui.home.validHomeRecords
import com.yujian.ai.ui.components.GuestRegistrationDialog
import com.yujian.ai.ui.recorddetail.FishRecordDetailPresentation
import com.yujian.ai.ui.recorddetail.FishRecordDetailScreen
import com.yujian.ai.ui.recorddetail.FishRecordDetailRoute
import com.yujian.ai.ui.recorddetail.FishRecordEditSheet
import com.yujian.ai.ui.recorddetail.FishMemoryCaptureMode
import com.yujian.ai.ui.recorddetail.FishMemoryCaptureScreen
import com.yujian.ai.ui.theme.WarmBackground
import com.yujian.ai.ui.theme.WaterTeal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong


@Suppress("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun YujianApp(productionAutoPlayback: Boolean = true) {
    val activityContext = LocalContext.current
    val context = LocalContext.current.applicationContext
    val revealSessionStore: RecognitionRevealSessionStore = viewModel()
    val recognitionRuntimeViewModel: RecognitionAttemptRuntimeViewModel = viewModel()
    var diagnosticReturnRevision by remember(revealSessionStore) { mutableIntStateOf(0) }
    var diagnosticDisplayMode by remember(revealSessionStore) {
        mutableStateOf(
            if (BuildConfig.DEBUG && !productionAutoPlayback) RecognitionProgressDisplayMode.STEP_DIAGNOSTIC
            else RecognitionProgressDisplayMode.NORMAL_PROGRESS,
        )
    }
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val sessionManager = remember { UserSessionManager(context) }
    val guestId = remember { sessionManager.guestId() }
    val authRepository = remember { AuthRepository() }
    val promptFrequencyStore = remember { PrivacyPromptFrequencyStore(context) }
    val catchRepository = remember { CatchRepository() }
    val localCatchOverlays = remember(context) { CatchLocalOverlayStore(context) }
    val guestCatchRepository = remember(guestId) { GuestCatchRepository(context) }
    val slimSamRuntime = remember(context) { (context as YujianApplication).slimSamRuntimeManager }
    val slimSamRuntimeState by slimSamRuntime.state.collectAsState()
    val recognitionPipeline = remember { FishRecognitionPipeline(context) }
    val subjectPreviewEngine = remember(slimSamRuntime) { FishSubjectPreviewEngine(slimSamRuntime) }
    val subjectAttemptRunner = remember(scope, subjectPreviewEngine) {
        RecognitionSubjectAttemptRunner(scope, subjectPreviewEngine)
    }
    val subjectModelManager = remember(slimSamRuntime) { FishSubjectModelManager(slimSamRuntime) }
    val feedbackRepository = remember { FeedbackRepository(context) }
    val inferenceRecorder = remember { InferenceRecorder(context) }
    val recognitionEvidenceRecorder = remember(context) { RecognitionSessionEvidenceRecorder(context) }
    val fishKnowledgeRepository = remember { FishKnowledgeRepository() }
    var session by remember { mutableStateOf(sessionManager.current()) }
    var authLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var catchesState by remember {
        val initialOwner = session?.userId ?: "guest:$guestId"
        val initialCatches = if (session == null) {
            localCatchOverlays.apply(guestCatchRepository.listCatchesDirect())
        } else {
            emptyList()
        }
        val initialStats = if (session == null) {
            guestCatchRepository.statistics(initialCatches)
        } else {
            CatchStatistics()
        }
        mutableStateOf(
            CatchArchiveState(
                catches = initialCatches,
                statistics = initialStats,
                resolved = session == null,
                ownerKey = initialOwner,
            )
        )
    }
    var catchReload by remember { mutableIntStateOf(0) }
    var recognitionSessionId by remember(revealSessionStore) {
        mutableStateOf(revealSessionStore.snapshot?.recognitionSessionId)
    }
    var sessionImage by remember(revealSessionStore) { mutableStateOf(revealSessionStore.snapshot?.image) }
    var productionResult by remember(revealSessionStore) { mutableStateOf(revealSessionStore.snapshot?.productionResult) }
    var recognitionTechnicalFailure by remember { mutableStateOf(false) }
    val recognitionDiagnostics = remember(activityContext) { RecognitionAttemptDiagnostics(activityContext) }
    val terminalLoggedAttempts = remember(activityContext) {
        java.util.Collections.synchronizedSet(mutableSetOf<String>())
    }
    var subjectResult by remember(revealSessionStore) {
        mutableStateOf(revealSessionStore.snapshot?.subjectResult ?: FishSubjectResult(SubjectStatus.IDLE))
    }
    var subjectModelState by remember { mutableStateOf(SubjectModelState()) }
    LaunchedEffect(slimSamRuntimeState) {
        subjectModelState = subjectModelManager.checkStatus()
    }
    var prediction by remember(revealSessionStore) { mutableStateOf(revealSessionStore.snapshot?.prediction) }
    var inferenceAsset by remember(revealSessionStore) { mutableStateOf(revealSessionStore.snapshot?.inferenceAsset) }
    var activeRecognitionAttemptId by remember(revealSessionStore) {
        mutableStateOf(revealSessionStore.snapshot?.recognitionAttemptId)
    }
    val activeOrchestrationKey = remember(recognitionSessionId, activeRecognitionAttemptId) {
        if (recognitionSessionId.isNullOrBlank() || activeRecognitionAttemptId.isNullOrBlank()) null
        else RecognitionRevealKey(recognitionSessionId!!, activeRecognitionAttemptId!!)
    }
    val activeRecognitionRuntime = activeOrchestrationKey?.let { key ->
        recognitionRuntimeViewModel.runtimeFor(key, revealSessionStore)
    }
    val diagnosticPlaybackController = activeRecognitionRuntime?.controller
        ?: recognitionRuntimeViewModel.idleController
    val gateDeadlineTracker = activeRecognitionRuntime?.gateDeadlineTracker
    val recognitionAttemptDeadline = activeRecognitionRuntime?.attemptDeadline
    val gateDeadlineWake = remember(gateDeadlineTracker) { Channel<Unit>(Channel.CONFLATED) }
    val gateEventSequence = activeRecognitionRuntime?.gateEventSequence ?: remember { AtomicLong(0L) }
    val acceptedGateGeometryVersions = activeRecognitionRuntime?.acceptedGateGeometryVersions
        ?: remember(activeRecognitionRuntime) { mutableMapOf<RecognitionGateId, Long>() }
    val acceptedGateViewportIdentities = activeRecognitionRuntime?.acceptedGateViewportIdentities
        ?: remember(activeRecognitionRuntime) { mutableMapOf<RecognitionGateId, String>() }
    var activeGateGeometryVersion by (activeRecognitionRuntime?.activeGateGeometryVersionState
        ?: remember(activeRecognitionRuntime) { mutableStateOf<Long?>(null) })
    var activeGateViewportIdentity by (activeRecognitionRuntime?.activeGateViewportIdentityState
        ?: remember(activeRecognitionRuntime) { mutableStateOf<String?>(null) })
    var gateFallbackRetryAttempt by (activeRecognitionRuntime?.gateFallbackRetryAttemptState
        ?: remember(activeRecognitionRuntime) { mutableStateOf<String?>(null) })
    fun gateIdentity(gateId: RecognitionGateId? = null): RecognitionGateIdentity? {
        val attemptId = activeRecognitionAttemptId ?: return null
        val image = sessionImage
        val committed = revealSessionStore.snapshot?.committedResultSnapshot
        return RecognitionGateIdentity(
            attemptId = attemptId,
            photoIdentityHash = image?.photoIdentity?.canonicalPixelSha256,
            snapshotId = committed?.snapshotId,
            snapshotContentHash = committed?.contentHash,
            recognitionSessionId = recognitionSessionId,
            photoId = image?.imageId,
            geometryVersion = activeGateGeometryVersion.takeIf {
                gateId in setOf(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateId.ORB_ANCHOR)
            },
            viewportIdentity = activeGateViewportIdentity.takeIf {
                gateId in setOf(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateId.ORB_ANCHOR)
            },
        )
    }
    fun armRecognitionGate(gateId: RecognitionGateId, blocksAutoPlayback: Boolean = true): Boolean {
        val tracker = gateDeadlineTracker ?: return false
        val identity = gateIdentity(gateId) ?: return false
        val now = SystemClock.uptimeMillis()
        val existing = tracker.snapshot(now).gates[gateId]
        if (existing != null) {
            val active = existing.status.isActiveForGateArm()
            if (!active) {
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "GATE_ARM_REJECTED",
                    mapOf("gateId" to gateId.name, "status" to existing.status.name, "reason" to "GATE_NOT_ARMABLE"),
                )
            }
            return active
        }
        when (tracker.armDisposition(gateId)) {
            com.yujian.ai.ui.waterlight.core.RecognitionGateArmDisposition.READY -> Unit
            com.yujian.ai.ui.waterlight.core.RecognitionGateArmDisposition.PARENT_PENDING -> {
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "GATE_ARM_DEFERRED_PARENT_PENDING",
                    mapOf("gateId" to gateId.name, "parentStates" to tracker.parentStatesSnapshot(gateId)),
                )
                return false
            }
            com.yujian.ai.ui.waterlight.core.RecognitionGateArmDisposition.UPSTREAM_FAILED -> {
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "GATE_BLOCKED_BY_UPSTREAM_FAILURE",
                    mapOf("gateId" to gateId.name, "failureCode" to tracker.snapshot(now).firstFailure?.failureCode),
                )
                return false
            }
        }
        val spec = RecognitionGateDeadlinePolicyV1.spec(gateId)
        val sequence = gateEventSequence.incrementAndGet()
        val run = tracker.armOnce(
            gateId = gateId,
            nowUptimeMs = now,
            identity = identity,
            startEvent = RecognitionGateEvent(spec.startEvent, sequence, identity),
            blocksAutoPlayback = blocksAutoPlayback,
        )
        val started = run?.status?.isActiveForGateArm() == true
        if (!started) {
            recognitionEvidenceRecorder.recordGateDiagnostic(
                "GATE_ARM_REJECTED",
                mapOf("gateId" to gateId.name, "status" to run?.status?.name, "failureCode" to run?.failureCode),
            )
        }
        gateDeadlineWake.trySend(Unit)
        return started
    }
    fun satisfyRecognitionGate(
        gateId: RecognitionGateId,
        sourceEventId: String,
        stageId: String = diagnosticPlaybackController.currentStage.name,
        kfId: String? = null,
        geometryVersion: Long? = null,
        contentHash: String? = null,
        snapshotId: String? = null,
        snapshotContentHash: String? = null,
        resultStatus: String = "ACCEPTED",
        eventTimestampUptimeMs: Long = SystemClock.uptimeMillis(),
    ): Boolean {
        val tracker = gateDeadlineTracker ?: return false
        val identity = gateIdentity(gateId) ?: return false
        val observedAt = SystemClock.uptimeMillis()
        val current = tracker.snapshot(observedAt).gates[gateId] ?: return false
        if (current.status !in setOf(RecognitionGateRunStatus.WAITING, RecognitionGateRunStatus.RETRYING)) return false
        val acceptedAt = SystemClock.uptimeMillis()
        val spec = RecognitionGateDeadlinePolicyV1.spec(gateId)
        val sequence = gateEventSequence.incrementAndGet()
        val receipt = RecognitionGateReceipt(
            receiptId = "${identity.attemptId}:${gateId.name}:$sequence",
            receiptType = "PRODUCTION_SUCCESS",
            gateId = gateId,
            producerId = spec.producerId,
            producerVersion = spec.producerVersion,
            recognitionSessionId = identity.recognitionSessionId.orEmpty(),
            attemptId = identity.attemptId,
            photoId = identity.photoId.orEmpty(),
            photoIdentityHash = identity.photoIdentityHash.orEmpty(),
            snapshotId = snapshotId ?: identity.snapshotId,
            snapshotContentHash = snapshotContentHash ?: identity.snapshotContentHash,
            sourceEventId = sourceEventId,
            eventSequence = sequence,
            stageId = stageId,
            kfId = kfId,
            geometryVersion = geometryVersion ?: identity.geometryVersion,
            contentHash = contentHash,
            monotonicTimestampMs = acceptedAt,
            resultStatus = resultStatus,
            viewportIdentity = identity.viewportIdentity,
            measuredAtMonotonicMs = eventTimestampUptimeMs,
            acceptedAtMonotonicMs = acceptedAt,
            gateStartedAtMonotonicMs = current.startedAtUptimeMs,
        )
        val accepted = tracker.acceptReceipt(receipt, acceptedAt)
        gateDeadlineWake.trySend(Unit)
        return accepted
    }

    fun acceptControllerGateProducerEvent(event: RecognitionGateProducerEvent): Boolean {
        val tracker = gateDeadlineTracker ?: return false
        val identity = gateIdentity(event.gateId) ?: return false
        val observedAt = SystemClock.uptimeMillis()
        if (event.attemptId != identity.attemptId || event.recognitionSessionId != identity.recognitionSessionId ||
            event.photoId != identity.photoId || event.photoIdentityHash != identity.photoIdentityHash
        ) {
            recognitionEvidenceRecorder.recordGateDiagnostic(
                "GATE_RECEIPT_REJECTED",
                mapOf("gateId" to event.gateId.name, "reason" to "STALE_SESSION_ATTEMPT_OR_PHOTO"),
            )
            return false
        }
        if (event.gateId in setOf(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateId.ORB_ANCHOR) &&
            (event.geometryVersion != activeGateGeometryVersion ||
                event.viewportIdentity != activeGateViewportIdentity)
        ) {
            recognitionEvidenceRecorder.recordGateDiagnostic(
                "GATE_RECEIPT_REJECTED",
                mapOf(
                    "gateId" to event.gateId.name,
                    "reason" to "GEOMETRY_VERSION_MISMATCH",
                    "expectedGeometryVersion" to activeGateGeometryVersion,
                    "actualGeometryVersion" to event.geometryVersion,
                    "expectedViewportIdentity" to activeGateViewportIdentity,
                    "actualViewportIdentity" to event.viewportIdentity,
                ),
            )
            return false
        }
        if (tracker.snapshot(observedAt).gates[event.gateId] == null && event.gateId in setOf(
                RecognitionGateId.REVEAL_DECISION,
                RecognitionGateId.GLYPH_PATH,
            )
        ) {
            if (tracker.armDisposition(event.gateId) ==
                com.yujian.ai.ui.waterlight.core.RecognitionGateArmDisposition.READY
            ) {
                val spec = RecognitionGateDeadlinePolicyV1.spec(event.gateId)
                val sequence = gateEventSequence.incrementAndGet()
                val armed = tracker.armOnce(
                    gateId = event.gateId,
                    nowUptimeMs = observedAt,
                    identity = identity,
                    startEvent = RecognitionGateEvent(spec.startEvent, sequence, identity),
                    blocksAutoPlayback = true,
                )
                if (armed?.status?.isActiveForGateArm() != true) {
                    recognitionEvidenceRecorder.recordGateDiagnostic(
                        "GATE_ARM_REJECTED",
                        mapOf("gateId" to event.gateId.name, "status" to armed?.status?.name),
                    )
                }
                gateDeadlineWake.trySend(Unit)
            } else {
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "GATE_ARM_DEFERRED_PARENT_PENDING",
                    mapOf("gateId" to event.gateId.name, "sourceEventId" to event.sourceEventId),
                )
            }
        }
        val gateRun = tracker.snapshot(SystemClock.uptimeMillis()).gates[event.gateId]
        if (gateRun?.status?.isActiveForGateArm() != true) {
            recognitionEvidenceRecorder.recordGateDiagnostic(
                "GATE_RECEIPT_REJECTED",
                mapOf("gateId" to event.gateId.name, "reason" to "GATE_NOT_ARMED_OR_NOT_ACTIVE"),
            )
            return false
        }
        val acceptedAt = SystemClock.uptimeMillis()
        val sequence = gateEventSequence.incrementAndGet()
        val receipt = RecognitionGateReceipt(
            receiptId = "${identity.attemptId}:${event.gateId.name}:$sequence",
            receiptType = "PRODUCTION_SUCCESS",
            gateId = event.gateId,
            measurementKind = event.measurementKind,
            producerId = event.producerId,
            producerVersion = event.producerVersion,
            recognitionSessionId = event.recognitionSessionId,
            attemptId = event.attemptId,
            photoId = event.photoId,
            photoIdentityHash = event.photoIdentityHash,
            snapshotId = event.snapshotId,
            snapshotContentHash = event.snapshotContentHash,
            sourceEventId = event.sourceEventId,
            eventSequence = sequence,
            stageId = event.stageId,
            kfId = event.kfId,
            geometryVersion = event.geometryVersion,
            contentHash = event.contentHash,
            monotonicTimestampMs = acceptedAt,
            resultStatus = event.resultStatus,
            viewportIdentity = event.viewportIdentity,
            measuredAtMonotonicMs = event.measuredAtMonotonicMs,
            acceptedAtMonotonicMs = acceptedAt,
            gateStartedAtMonotonicMs = gateRun.startedAtUptimeMs,
        )
        val accepted = tracker.acceptReceipt(receipt, acceptedAt)
        val acceptedGeometryVersion = event.geometryVersion
        if (accepted && acceptedGeometryVersion != null && event.gateId in setOf(
                RecognitionGateId.PROCESSING_GEOMETRY,
                RecognitionGateId.ORB_ANCHOR,
            )
        ) {
            acceptedGateGeometryVersions[event.gateId] = acceptedGeometryVersion
            event.viewportIdentity?.let { acceptedGateViewportIdentities[event.gateId] = it }
        }
        recognitionEvidenceRecorder.recordGateDiagnostic(
            if (accepted) "GATE_RECEIPT_ACCEPTED" else "GATE_RECEIPT_REJECTED",
            mapOf(
                "receiptId" to receipt.receiptId,
                "gateId" to receipt.gateId.name,
                "producerId" to receipt.producerId,
                "measurementKind" to receipt.measurementKind.name,
                "sourceEventId" to receipt.sourceEventId,
                "eventSequence" to receipt.eventSequence,
                "stageId" to receipt.stageId,
                "geometryVersion" to receipt.geometryVersion,
                "contentHash" to receipt.contentHash,
            ),
        )
        gateDeadlineWake.trySend(Unit)
        return accepted
    }
    fun failRecognitionGate(gateId: RecognitionGateId, failureCode: String): Boolean {
        val tracker = gateDeadlineTracker ?: return false
        val identity = gateIdentity() ?: return false
        val accepted = tracker.markFailed(
            gateId,
            failureCode,
            RecognitionGateEvent(failureCode, gateEventSequence.incrementAndGet(), identity),
            SystemClock.uptimeMillis(),
        )
        gateDeadlineWake.trySend(Unit)
        return accepted
    }
    val recognitionFullFlowOrchestrator = activeRecognitionRuntime?.orchestrator
    fun armOrchestratedGate(gateId: RecognitionGateId, blocksAutoPlayback: Boolean = true): Boolean =
        recognitionFullFlowOrchestrator?.armGate(gateId, blocksAutoPlayback) == true
    fun satisfyOrchestratedGate(
        gateId: RecognitionGateId,
        sourceEventId: String,
        stageId: String = diagnosticPlaybackController.currentStage.name,
        kfId: String? = null,
        geometryVersion: Long? = null,
        contentHash: String? = null,
        snapshotId: String? = null,
        snapshotContentHash: String? = null,
        resultStatus: String = "ACCEPTED",
        eventTimestampUptimeMs: Long = SystemClock.uptimeMillis(),
    ): Boolean = recognitionFullFlowOrchestrator?.satisfyGate(
        RecognitionGateSatisfaction(
            gateId = gateId,
            sourceEventId = sourceEventId,
            stageId = stageId,
            keyframeId = kfId,
            geometryVersion = geometryVersion,
            contentHash = contentHash,
            snapshotId = snapshotId,
            snapshotContentHash = snapshotContentHash,
            resultStatus = resultStatus,
            eventTimestampUptimeMs = eventTimestampUptimeMs,
        ),
    ) == true
    fun failOrchestratedGate(gateId: RecognitionGateId, failureCode: String): Boolean =
        recognitionFullFlowOrchestrator?.failGate(gateId, failureCode) == true
    fun <T> dispatchOrchestratedStoreEvent(eventName: String, operation: () -> T): T? =
        recognitionFullFlowOrchestrator?.dispatchSessionStoreEvent(eventName, operation)
    fun requiredGatesForStage(stage: RecognitionSceneStage): Set<RecognitionGateId>? =
        RecognitionSceneGateRequirements.forStage(stage, diagnosticPlaybackController.currentRevealDecision())
    fun gateAffectsCurrentStage(gateId: RecognitionGateId?): Boolean {
        return RecognitionSceneGateRequirements.failureAffectsStage(
            failedGate = gateId,
            stage = diagnosticPlaybackController.currentStage,
            revealDecision = diagnosticPlaybackController.currentRevealDecision(),
        )
    }
    DisposableEffect(gateDeadlineWake) {
        onDispose { gateDeadlineWake.close() }
    }
    LaunchedEffect(gateDeadlineTracker, gateDeadlineWake, recognitionEvidenceRecorder) {
        val tracker = gateDeadlineTracker ?: return@LaunchedEffect
        val diagnosticRecorded = mutableSetOf<String>()
        val propagationAttempted = mutableSetOf<String>()
        while (true) {
            val now = SystemClock.uptimeMillis()
            tracker.evaluateTimeouts(now)
            val trackerSnapshot = tracker.snapshot(now)
            listOf(RecognitionGateId.MASK_CONTOUR_PSTAR, RecognitionGateId.ORB_ONLY_RETURN_PATH)
                .mapNotNull(trackerSnapshot.gates::get)
                .filter { it.status in setOf(RecognitionGateRunStatus.EXPIRED, RecognitionGateRunStatus.FAILED) }
                .forEach { terminalGate ->
                    val accepted = recognitionFullFlowOrchestrator?.onGateTerminal(terminalGate, now) == true
                    val activeAttempt = activeRecognitionAttemptId
                    if (accepted && activeAttempt == terminalGate.identity.attemptId &&
                        revealSessionStore.snapshot?.deliveryMode == com.yujian.ai.recognition.domain.RecognitionDeliveryMode.STATIC_RESULT
                    ) gateFallbackRetryAttempt = activeAttempt
                }
            val currentStage = diagnosticPlaybackController.currentStage
            val currentRequired = requiredGatesForStage(currentStage).orEmpty()
            val nextStage = RecognitionSceneStage.entries.getOrNull(currentStage.ordinal + 1)
            val nextRequired = nextStage?.let(::requiredGatesForStage).orEmpty()
            tracker.failureRecordsSnapshot().forEach { failure ->
                val failureId = "${failure.attemptId}:${failure.eventSequence}:${failure.gateId?.name}:${failure.failureCode}"
                val affectsStage = gateAffectsCurrentStage(failure.gateId)
                val isObservational = failure.gateId?.let(RecognitionGateDeadlinePolicyV1.specs::get)
                    ?.category == com.yujian.ai.ui.waterlight.core.RecognitionGateCategory.OBSERVATIONAL
                val isOptional = failure.gateId?.let(RecognitionGateDeadlinePolicyV1.specs::get)
                    ?.category == com.yujian.ai.ui.waterlight.core.RecognitionGateCategory.OPTIONAL
                if (diagnosticRecorded.add(failureId)) {
                    if (trackerSnapshot.firstFailure == failure) {
                        recognitionEvidenceRecorder.recordGateDiagnostic(
                            "FIRST_FAILURE",
                            mapOf(
                                "failureId" to failureId,
                                "gateId" to failure.gateId?.name,
                                "failureCategory" to failure.failureCategory,
                                "failureCode" to failure.failureCode,
                                "eventSequence" to failure.eventSequence,
                                "timestampUptimeMs" to failure.timestampUptimeMs,
                                "expected" to failure.expected,
                                "actual" to failure.actual,
                                "blockedDownstream" to failure.blockedDownstream.map { it.name },
                            ),
                        )
                    }
                    recognitionEvidenceRecorder.recordGateDiagnostic(
                        "GATE_FAILURE_PROPAGATION",
                        mapOf(
                            "failureId" to failureId,
                            "attemptId" to failure.attemptId,
                            "gateId" to failure.gateId?.name,
                            "failureCategory" to failure.failureCategory,
                            "failureCode" to failure.failureCode,
                            "eventSequence" to failure.eventSequence,
                            "timestampUptimeMs" to failure.timestampUptimeMs,
                            "expected" to failure.expected,
                            "actual" to failure.actual,
                            "blockedDownstream" to failure.blockedDownstream.map { it.name },
                            "currentStage" to currentStage.name,
                            "nextRequiredStage" to nextStage?.name,
                            "requiredGates" to currentRequired.map { it.name },
                            "nextRequiredGates" to nextRequired.map { it.name },
                            "diagnosticRecorded" to true,
                            "propagationPending" to (!affectsStage && !isObservational && !isOptional),
                            "controllerFailureDelivered" to false,
                            "deliveryTimestamp" to null,
                            "deliveryResult" to when {
                                isObservational -> "OBSERVATIONAL_ONLY"
                                isOptional -> "OPTIONAL_BRANCH_NOT_SELECTED"
                                else -> "PENDING"
                            },
                        ),
                    )
                }
                if (affectsStage && propagationAttempted.add(failureId)) {
                    val delivered = recognitionFullFlowOrchestrator?.dispatchActiveSceneEvent("GATE_FAILURE_PROPAGATED") {
                        diagnosticPlaybackController.onGateFailure(
                            failure.gateId,
                            failure.failureCode,
                            failure.timestampUptimeMs,
                        )
                    } == true
                    recognitionEvidenceRecorder.recordGateDiagnostic(
                        "GATE_FAILURE_PROPAGATION",
                        mapOf(
                            "failureId" to failureId,
                            "gateId" to failure.gateId?.name,
                            "failureCode" to failure.failureCode,
                            "currentStage" to currentStage.name,
                            "nextRequiredStage" to nextStage?.name,
                            "requiredGates" to currentRequired.map { it.name },
                            "nextRequiredGates" to nextRequired.map { it.name },
                            "diagnosticRecorded" to true,
                            "propagationPending" to false,
                            "controllerFailureDelivered" to delivered,
                            "deliveryTimestamp" to SystemClock.uptimeMillis(),
                            "deliveryResult" to if (delivered) "DELIVERED" else "CONTROLLER_ALREADY_TERMINAL",
                        ),
                    )
                }
            }
            val deadline = tracker.nextDeadlineUptimeMs()
            if (deadline == null) {
                gateDeadlineWake.receive()
            } else {
                val waitMs = (deadline - SystemClock.uptimeMillis()).coerceAtLeast(1L)
                withTimeoutOrNull(waitMs) { gateDeadlineWake.receive() }
            }
        }
    }
    DisposableEffect(
        diagnosticPlaybackController,
        recognitionEvidenceRecorder,
        gateDeadlineTracker,
        recognitionFullFlowOrchestrator,
    ) {
        recognitionFullFlowOrchestrator?.setGatePort(
            RecognitionOrchestratorGatePort(
                arm = ::armRecognitionGate,
                acceptProducerReceipt = ::acceptControllerGateProducerEvent,
                satisfy = { accepted ->
                    satisfyRecognitionGate(
                        gateId = accepted.gateId,
                        sourceEventId = accepted.sourceEventId,
                        stageId = accepted.stageId,
                        kfId = accepted.keyframeId,
                        geometryVersion = accepted.geometryVersion,
                        contentHash = accepted.contentHash,
                        snapshotId = accepted.snapshotId,
                        snapshotContentHash = accepted.snapshotContentHash,
                        resultStatus = accepted.resultStatus,
                        eventTimestampUptimeMs = accepted.eventTimestampUptimeMs,
                    )
                },
                fail = ::failRecognitionGate,
                snapshot = { id ->
                    gateDeadlineTracker?.snapshot(SystemClock.uptimeMillis())?.gates?.get(id)
                },
            ),
        )
        fun onGateStageEvent(event: RecognitionSceneStageEvent) {
            recognitionEvidenceRecorder.recordStageEvent(event)
            val tracker = gateDeadlineTracker ?: return
            val activeAttempt = activeRecognitionAttemptId ?: return
            if (event.attemptId != activeAttempt) return
            val now = SystemClock.uptimeMillis()
            val modelsRunning = event.modelGates.detector.name == "WAITING" ||
                event.modelGates.classifier.name == "WAITING" || event.modelGates.slimSam.name == "PENDING"
            tracker.setRuntimeContext(
                nowUptimeMs = now,
                autoPlayback = event.playbackMode.name == "AUTO",
                modelRunning = modelsRunning,
            )
            fun startStageGate(gate: RecognitionGateId) {
                armOrchestratedGate(gate)
            }
            when (event.action) {
                RecognitionSceneStageEventAction.ENTERED -> when (event.stage) {
                    RecognitionSceneStage.PHOTO_STABLE -> Unit
                    RecognitionSceneStage.ORB_WAKE -> startStageGate(RecognitionGateId.ORB_ANCHOR)
                    RecognitionSceneStage.ORB_RELEASE -> startStageGate(RecognitionGateId.RELEASE_RENDER)
                    RecognitionSceneStage.PERIMETER_ARRIVAL -> startStageGate(RecognitionGateId.PERIMETER_ARRIVAL_RENDER)
                    RecognitionSceneStage.CONTOUR_A -> startStageGate(RecognitionGateId.CONTOUR_RENDER)
                    RecognitionSceneStage.FISH_GOLD_PEAK -> startStageGate(RecognitionGateId.FISH_GOLD_RENDER)
                    RecognitionSceneStage.ORB_RETURN -> startStageGate(RecognitionGateId.RETURN_RENDER)
                    RecognitionSceneStage.ORB_TO_NAME -> startStageGate(RecognitionGateId.ORB_TO_GLYPH_RENDER)
                    RecognitionSceneStage.SPECIES_NAME_REVEAL -> startStageGate(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE)
                    RecognitionSceneStage.RESIDUE_SETTLE -> startStageGate(RecognitionGateId.RESIDUE_SETTLE_RENDER)
                    else -> Unit
                }
                RecognitionSceneStageEventAction.EXITED -> Unit
                RecognitionSceneStageEventAction.BLOCKED -> Unit
            }
            gateDeadlineWake.trySend(Unit)
        }
        diagnosticPlaybackController.setStageEventObserver(::onGateStageEvent)
        diagnosticPlaybackController.setGateProducerObserver(
            recognitionFullFlowOrchestrator?.let { orchestrator -> orchestrator::publishGateProducerEvent }
                ?: ::acceptControllerGateProducerEvent,
        )
        diagnosticPlaybackController.setStageAdvanceAuthorizer { stage, _ ->
            val required = requiredGatesForStage(stage) ?: return@setStageAdvanceAuthorizer false
            val tracker = gateDeadlineTracker ?: return@setStageAdvanceAuthorizer false
            tracker.authorizeAdvance(required) && required.all { gate ->
                gate !in setOf(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateId.ORB_ANCHOR) ||
                    (acceptedGateGeometryVersions[gate] == activeGateGeometryVersion &&
                        acceptedGateViewportIdentities[gate] == activeGateViewportIdentity)
            }
        }
        diagnosticPlaybackController.setStageAdvanceBlockReasonProvider { stage, nowMs ->
            val required = requiredGatesForStage(stage)
                ?: return@setStageAdvanceBlockReasonProvider "WAITING_FOR_REVEAL_BRANCH_DECISION"
            val tracker = gateDeadlineTracker ?: return@setStageAdvanceBlockReasonProvider "WAITING_FOR_GATE_TRACKER"
            val runs = tracker.snapshot(nowMs).gates
            val blockers = required.mapNotNull { gate ->
                val run = runs[gate]
                when {
                    run?.status != RecognitionGateRunStatus.SATISFIED ->
                        "${gate.name}=${run?.status?.name ?: "NOT_ARMED"}${run?.failureCode?.let { ":$it" }.orEmpty()}"
                    gate in setOf(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateId.ORB_ANCHOR) &&
                        (acceptedGateGeometryVersions[gate] != activeGateGeometryVersion ||
                            acceptedGateViewportIdentities[gate] != activeGateViewportIdentity) ->
                        "${gate.name}=STALE_GEOMETRY_IDENTITY(expectedVersion=${activeGateGeometryVersion ?: "missing"},acceptedVersion=${acceptedGateGeometryVersions[gate] ?: "missing"},expectedViewport=${activeGateViewportIdentity ?: "missing"},acceptedViewport=${acceptedGateViewportIdentities[gate] ?: "missing"})"
                    else -> null
                }
            }
            blockers.takeIf(List<String>::isNotEmpty)?.joinToString(prefix = "WAITING_FOR_GATES:")
        }
        recognitionEvidenceRecorder.setPixelCopyGateObserver { event ->
            val currentIdentity = gateIdentity()
            if (currentIdentity == null || event.identity.sessionId != currentIdentity.recognitionSessionId ||
                event.identity.attemptId != currentIdentity.attemptId ||
                event.identity.imageId != currentIdentity.photoId ||
                event.identity.photoSha256 != currentIdentity.photoIdentityHash
            ) {
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "GATE_RECEIPT_REJECTED",
                    mapOf("gateId" to RecognitionGateId.PIXELCOPY_CAPTURE.name, "reason" to "STALE_PIXELCOPY_IDENTITY"),
                )
                return@setPixelCopyGateObserver
            }
            if (event.requestSubmitted) {
                armOrchestratedGate(RecognitionGateId.PIXELCOPY_CAPTURE, blocksAutoPlayback = false)
            } else if (event.captureSucceeded == true) {
                satisfyOrchestratedGate(
                    RecognitionGateId.PIXELCOPY_CAPTURE,
                    sourceEventId = "PIXELCOPY_RESULT:${event.status}",
                    stageId = event.stageId,
                    contentHash = event.identity.photoSha256,
                    eventTimestampUptimeMs = event.monotonicTimestampMs,
                )
            } else {
                failOrchestratedGate(RecognitionGateId.PIXELCOPY_CAPTURE, "PIXELCOPY_${event.status}")
            }
        }
        onDispose {
            recognitionFullFlowOrchestrator?.setGatePort(null)
            diagnosticPlaybackController.setStageEventObserver(null)
            diagnosticPlaybackController.setGateProducerObserver(null)
            diagnosticPlaybackController.setStageAdvanceAuthorizer(null)
            diagnosticPlaybackController.setStageAdvanceBlockReasonProvider(null)
            recognitionEvidenceRecorder.setPixelCopyGateObserver(null)
        }
    }
    var captureResetToken by remember { mutableIntStateOf(0) }
    var catchSaving by remember { mutableStateOf(false) }
    var catchSaveError by remember { mutableStateOf<String?>(null) }
    var catchSaveRequiresLogin by remember { mutableStateOf(false) }
    var pendingRecognitionLoginReturn by remember { mutableStateOf(false) }
    var navigatingFromResult by remember { mutableStateOf(false) }
    var guestRegistrationPromptVisible by remember { mutableStateOf(false) }
    var guestMigrationPending by remember { mutableStateOf(false) }
    var guideSpecies by remember { mutableStateOf(emptyList<FishGuideItem>()) }
    var guideLoading by remember { mutableStateOf(true) }
    var guideOfflinePreview by remember { mutableStateOf(false) }
    var guideError by remember { mutableStateOf<String?>(null) }
    var guideRetry by remember { mutableIntStateOf(0) }
    var comingSoon by remember { mutableStateOf<ComingSoonKind?>(null) }
    var promptFrequency by remember { mutableStateOf(promptFrequencyStore.load()) }
    var correctionPromptVisible by remember { mutableStateOf(false) }
    val backStackEntry by nav.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    var pendingMediaCatchId by remember { mutableStateOf<String?>(null) }
    val memoryMediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(30),
    ) { selectedUris ->
        val catchId = pendingMediaCatchId
        pendingMediaCatchId = null
        if (catchId != null && selectedUris.isNotEmpty()) {
            scope.launch {
                val imported = withContext(Dispatchers.IO) {
                    selectedUris.mapNotNull { uri -> runCatching { localCatchOverlays.importUri(catchId, uri) }.getOrNull() }
                }
                catchesState = catchesState.copy(
                    catches = catchesState.catches.map { item ->
                        if (item.id == catchId) localCatchOverlays.apply(item) else item
                    },
                )
                if (imported.isEmpty()) {
                    Toast.makeText(activityContext, "影像没有保存成功，请重试", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun logoutToHome() {
        sessionManager.clear()
        session = null
        catchesState = CatchArchiveState()
        nav.navigate("home") {
            popUpTo("home") { inclusive = false }
            launchSingleTop = true
        }
    }

    fun clearRecognitionSession(preserveSession: Boolean = false) {
        subjectAttemptRunner.cancel()
        recognitionFullFlowOrchestrator?.dispatchActiveSceneEvent("ATTEMPT_CANCEL_CONTROLLER") {
            diagnosticPlaybackController.cancelSession()
        }
        dispatchOrchestratedStoreEvent("ATTEMPT_CLEAR") { revealSessionStore.clearAttempt(preserveSession) }
        activeRecognitionAttemptId = null
        sessionImage = null
        productionResult = null
        recognitionTechnicalFailure = false
        subjectResult = FishSubjectResult(SubjectStatus.IDLE)
        prediction = null
        inferenceAsset = null
        catchSaveError = null
        catchSaveRequiresLogin = false
        if (!preserveSession) recognitionSessionId = null
        captureResetToken++
    }

    fun startCapture(
        openGallery: Boolean = false,
        preserveSession: Boolean = false,
        returnToHome: Boolean = true,
        replaceGuideEntry: Boolean = false,
    ) {
        navigatingFromResult = false
        if (!returnToHome) CaptureNavigationTransition.resetAnchor()
        clearRecognitionSession(preserveSession)
        if (recognitionSessionId == null) recognitionSessionId = UUID.randomUUID().toString()
        nav.navigate(if (openGallery) "identify?openGallery=true" else "identify") {
            if (returnToHome) {
                popUpTo("home") { inclusive = false }
            } else if (replaceGuideEntry) {
                popUpTo("first_capture_guide?returnToHome={returnToHome}") { inclusive = true }
            }
            launchSingleTop = true
        }
    }

    fun enterCapture(
        openGallery: Boolean = false,
        preserveSession: Boolean = false,
        returnToHome: Boolean = true,
    ) {
        val destination = resolveFirstCaptureEntryDestination(
            openGallery = openGallery,
            guideCompleted = RecognitionFirstCaptureGuideStore(context).isCompleted(),
        )
        if (destination != RecognitionCaptureEntryDestination.FIRST_CAPTURE_GUIDE) {
            startCapture(
                openGallery = destination == RecognitionCaptureEntryDestination.GALLERY,
                preserveSession = preserveSession,
                returnToHome = returnToHome,
            )
            return
        }

        navigatingFromResult = false
        clearRecognitionSession(preserveSession)
        nav.navigate("first_capture_guide?returnToHome=$returnToHome") {
            if (returnToHome) popUpTo("home") { inclusive = false }
            launchSingleTop = true
        }
    }

    fun recordFishPathSessionStoreBinding(phase: String, key: RecognitionRevealKey) {
        val boundState = revealSessionStore.snapshot?.takeIf { it.matches(key) } ?: return
        val payload = linkedMapOf<String, Any?>(
            "phase" to phase,
            "sessionStoreState" to boundState.fishPathSnapshotBindingState.name,
            "pathBindingCommitReceiptId" to boundState.fishPathBindingCommitReceiptId,
            "revealDecision" to boundState.revealDecision.name,
            "pathBound" to (boundState.fishPathSnapshot != null),
            "pathPending" to (boundState.pendingFishPathSnapshot != null),
        ).apply { putAll(boundState.fishPathSnapshotBindingDiagnostic) }
        Log.i(
            "RecognitionRevealHandoff",
            "FISH_PATH_SESSION_STORE_BINDING phase=$phase attempt=${key.recognitionAttemptId} " +
                "state=${boundState.fishPathSnapshotBindingState} decision=${boundState.revealDecision} " +
                "pathBound=${boundState.fishPathSnapshot != null} pending=${boundState.pendingFishPathSnapshot != null} " +
                "reason=${boundState.fishPathSnapshotBindingDiagnostic["reason"]} " +
                "pendingInputs=${boundState.fishPathSnapshotBindingDiagnostic["pendingInputs"]}",
        )
        recognitionEvidenceRecorder.recordGateDiagnostic("FISH_PATH_SESSION_STORE_BINDING", payload)
    }

    fun handleIdentifyImageReady(selected: SelectedImage) {
        subjectAttemptRunner.cancel()
        // Each newly selected or captured photo owns a fresh Recognition session.
        val newSessionId = UUID.randomUUID().toString()
        val newAttemptId = UUID.randomUUID().toString()
        val attemptStartedAt = SystemClock.uptimeMillis()
        recognitionSessionId = newSessionId
        sessionImage = selected
        activeRecognitionAttemptId = newAttemptId
        recognitionDiagnostics.begin(newSessionId, newAttemptId, selected)
        recognitionEvidenceRecorder.beginAttempt(
            RecognitionEvidenceIdentity(
                sessionId = newSessionId,
                attemptId = newAttemptId,
                imageId = selected.imageId,
                photoSha256 = selected.photoSha256,
            ),
        )
        revealSessionStore.beginAttempt(
            newSessionId,
            newAttemptId,
            selected,
            createdTimestampUptimeMs = attemptStartedAt,
        )
        val attemptRuntime = recognitionRuntimeViewModel.runtimeFor(
            RecognitionRevealKey(newSessionId, newAttemptId),
            revealSessionStore,
        )
        RecognitionResultProductionEvidenceWriter.reset(activityContext)
        diagnosticDisplayMode = if (BuildConfig.DEBUG && !productionAutoPlayback) {
            RecognitionProgressDisplayMode.STEP_DIAGNOSTIC
        } else {
            RecognitionProgressDisplayMode.NORMAL_PROGRESS
        }
        // Both camera and gallery enter the same single-clock lifecycle; Debug defaults to Production AUTO.
        attemptRuntime.controller.beginNewSession(
            RecognitionSceneIdentity(
                sessionId = newSessionId,
                attemptId = newAttemptId,
                imageId = selected.imageId,
                photoSha256 = selected.photoSha256,
                photoContentVersion = selected.photoIdentity?.photoContentVersion ?: 0L,
                photoIdentity = selected.photoIdentity,
            ),
            debugBuild = BuildConfig.DEBUG && !productionAutoPlayback,
            nowMs = attemptStartedAt,
        )
        productionResult = null
        recognitionTechnicalFailure = false
        subjectResult = FishSubjectResult(SubjectStatus.IDLE)
        prediction = null
        inferenceAsset = null
        catchSaveError = null
        catchSaveRequiresLogin = false
        nav.navigate("recognizing") { launchSingleTop = true }
    }

    fun returnToRecognitionAfterLogin(): Boolean {
        if (!pendingRecognitionLoginReturn) return false
        pendingRecognitionLoginReturn = false
        catchSaveRequiresLogin = false
        catchReload++
        return nav.popBackStack("result", inclusive = false)
    }

    fun applyProfile(profile: com.yujian.ai.auth.AccountProfile) {
        val active = session ?: return
        val updated = active.copy(
            userId = profile.id,
            username = profile.username,
            nickname = profile.nickname,
            avatarUrl = profile.avatarUrl,
        )
        sessionManager.save(updated)
        session = updated
    }

    fun adoptGuestArchive(loggedIn: com.yujian.ai.session.UserSession) {
        if (!guestCatchRepository.hasRecords()) return
        guestMigrationPending = true
        scope.launch {
            runCatching {
                guestCatchRepository.migrateToRemote(loggedIn.accessToken, catchRepository, localCatchOverlays)
            }
                .onSuccess {
                    guestMigrationPending = false
                    catchReload++
                }
                .onFailure {
                    // Each verified record is removed individually. Failed rows and
                    // their photos stay local; the server client key makes retries safe.
                    Toast.makeText(
                        activityContext,
                        "部分游客鱼获尚未完成迁移；未验证的本机记录和照片仍保留，可稍后重试。",
                        Toast.LENGTH_LONG,
                    ).show()
                }
        }
    }

    fun applyBsideStatus(catchId: String, status: BsideStatus, resultUri: String?) {
        catchesState = catchesState.copy(
            catches = catchesState.catches.map { item ->
                if (item.id == catchId) item.copy(
                    bsideStatus = status,
                    bsideUri = if (status == BsideStatus.READY) resultUri else null,
                ) else item
            },
        )
    }

    fun requestBsideGeneration(record: RemoteCatch) {
        val active = session ?: return
        if (record.bsideStatus == BsideStatus.GENERATING) return
        applyBsideStatus(record.id, BsideStatus.GENERATING, null)
        scope.launch {
            runCatching { catchRepository.createBsideJob(active.accessToken, record.id) }
                .onSuccess { generated -> applyBsideStatus(record.id, generated.status, generated.resultUri) }
                .onFailure {
                    applyBsideStatus(record.id, BsideStatus.FAILED, null)
                }
        }
    }

    suspend fun refreshBsideStatus(catchId: String): Boolean {
        val active = session ?: return true
        return runCatching { catchRepository.bsideStatus(active.accessToken, catchId) }
            .onSuccess { generated -> applyBsideStatus(catchId, generated.status, generated.resultUri) }
            .map { it.status != BsideStatus.GENERATING }
            .getOrDefault(false)
    }

    DisposableEffect(Unit) { onDispose { recognitionPipeline.close(); subjectModelManager.close() } }
    // Inference uploads are consent-scoped. Existing queued artifacts are not
    // flushed automatically because their original-photo provenance predates
    // the current server consent check.
    LaunchedEffect(session?.accessToken) {
        val active = session ?: return@LaunchedEffect
        runCatching { authRepository.getProfile(active.accessToken) }
            .onSuccess(::applyProfile)
            .onFailure { error ->
                if ((error as? ApiException)?.statusCode == 401) logoutToHome()
            }
    }
    LaunchedEffect(guideRetry) {
        guideLoading = true
        guideError = null
        runCatching { fishKnowledgeRepository.listSpecies() }
            .onSuccess { remote ->
                guideSpecies = mergeGuideItems(remote)
                guideOfflinePreview = false
            }
            .onFailure { error ->
                android.util.Log.e("YujianHome", "guide load failed", error)
                guideOfflinePreview = guideSpecies.isNotEmpty()
                guideError = error.message ?: "Fish Knowledge API 暂不可用"
            }
        guideLoading = false
    }
    LaunchedEffect(session?.accessToken, catchReload, guestMigrationPending) {
        val active = session
        val archiveOwnerKey = active?.userId ?: "guest:$guestId"
        catchesState = catchesState.beginLoad(archiveOwnerKey)
        runCatching {
            if (active == null || guestMigrationPending) {
                val local = localCatchOverlays.apply(guestCatchRepository.listCatches())
                CatchArchiveState(
                    catches = local,
                    statistics = guestCatchRepository.statistics(local),
                    resolved = true,
                    ownerKey = archiveOwnerKey,
                )
            } else {
                val records = localCatchOverlays.apply(catchRepository.listCatches(active.accessToken))
                val statistics = runCatching { catchRepository.statistics(active.accessToken) }
                    .getOrDefault(CatchStatistics())
                CatchArchiveState(
                    catches = records,
                    statistics = statistics,
                    resolved = true,
                    ownerKey = archiveOwnerKey,
                )
            }
        }.onSuccess { catchesState = it }
            .onFailure { error ->
                android.util.Log.e("YujianHome", "catches load failed", error)
                if ((error as? ApiException)?.statusCode == 401) {
                    logoutToHome()
                } else {
                    catchesState = catchesState.failLoad(error.message ?: "鱼获数据加载失败")
                    if (!catchesState.resolved) {
                        catchesState = catchesState.copy(resolved = true)
                    }
                }
            }
    }

    fun completeRecognitionAttempt(result: ProductionRecognitionResult, attemptId: String): RecognitionRevealHandoff? {
        Log.i("RecognitionRevealHandoff", "RESULT_HANDOFF_ATTEMPT phase=COMPLETE attempt=$attemptId ready=${result.ready} route=$currentRoute")
        productionResult = result
        recognitionTechnicalFailure = false
        prediction = result.prediction
        val sessionId = recognitionSessionId ?: run {
            Log.w("RecognitionRevealHandoff", "RESULT_HANDOFF_REJECTED attempt=$attemptId reason=SESSION_MISSING")
            return null
        }
        val completed = dispatchOrchestratedStoreEvent("ATTEMPT_RESULT_COMMIT") { revealSessionStore.completeAttempt(
            key = RecognitionRevealKey(sessionId, attemptId),
            result = result,
            highConfidenceResult = result.prediction?.let {
                resolveRecognitionResultState(it) == RecognitionUiState.RESULT_HIGH
            } == true,
            inferenceAsset = inferenceAsset ?: revealSessionStore.snapshot?.inferenceAsset,
            handoffTimestampUptimeMs = SystemClock.uptimeMillis(),
        ) }
        val storeState = revealSessionStore.snapshot?.takeIf {
            it.matches(RecognitionRevealKey(sessionId, attemptId))
        }
        Log.i(
            "RecognitionRevealHandoff",
            "RESULT_HANDOFF_${if (completed == null) "REJECTED" else "ACCEPTED"} phase=COMPLETE " +
                "attempt=$attemptId decision=${completed?.revealDecision ?: storeState?.revealDecision} " +
                "reason=${if (completed == null) "COMPLETE_ATTEMPT_UNAVAILABLE" else "NONE"} " +
                "pathBinding=${storeState?.fishPathSnapshotBindingState} " +
                "pathBound=${storeState?.fishPathSnapshot != null} pathPending=${storeState?.pendingFishPathSnapshot != null} " +
                "pendingInputs=${storeState?.fishPathSnapshotBindingDiagnostic?.get("pendingInputs")} " +
                "bindingReason=${storeState?.fishPathSnapshotBindingDiagnostic?.get("reason")}",
        )
        return completed
    }

    /** Re-run the frozen Reveal Decision after any late Subject, Photo, or Path join callback. */
    fun retryReadyRecognitionHandoff(attemptId: String): Boolean {
        if (activeRecognitionAttemptId != attemptId || currentRoute != "recognizing") return false
        val handoffNowMs = SystemClock.uptimeMillis()
        val sessionId = recognitionSessionId ?: return false
        val key = RecognitionRevealKey(sessionId, attemptId)
        val saved = revealSessionStore.snapshot?.takeIf { it.matches(key) } ?: return false
        val result = saved.productionResult?.takeIf { it.ready }
        if (!RecognitionResultNavigationReadiness.canNavigate(
                classifierReady = result != null,
                identityCurrent = saved.image?.let { it.imageId.isNotBlank() && it.photoSha256.isNotBlank() } == true,
                decision = saved.revealDecision,
                fishPathBound = saved.fishPathSnapshot != null,
                orbOnlyPathReady = saved.orbOnlyReturnPathSnapshot?.isValid() == true,
            )
        ) {
            Log.i(
                "RecognitionRevealHandoff",
                "HANDOFF_RETRY_DEFERRED attempt=$attemptId " +
                    "reason=WAITING_FOR_CLASSIFIER_IDENTITY_OR_REVEAL_DECISION decision=${saved.revealDecision} " +
                    "pathBinding=${saved.fishPathSnapshotBindingState} " +
                    "pathBound=${saved.fishPathSnapshot != null} pathPending=${saved.pendingFishPathSnapshot != null} " +
                    "pendingInputs=${saved.fishPathSnapshotBindingDiagnostic["pendingInputs"]}",
            )
            return false
        }
        val readyResult = requireNotNull(result)
        val handoff = completeRecognitionAttempt(readyResult, attemptId) ?: return false
        if (!RecognitionRevealDecisionGate.isNavigable(
                handoff.revealDecision ?: RecognitionRevealDecisionState.WAITING_BOTH,
            )
        ) return false
        if (dispatchOrchestratedStoreEvent("RESULT_NAVIGATION_REQUEST") {
                revealSessionStore.requestResultNavigation(key, SystemClock.uptimeMillis())
            } != true
        ) {
            Log.w("RecognitionRevealHandoff", "RESULT_HANDOFF_REJECTED phase=RETRY_NAVIGATION attempt=$attemptId reason=${revealSessionStore.resultNavigationRejectionReason(key)}")
            return false
        }
        runCatching { nav.navigate("result") { popUpTo("recognizing") { inclusive = true } } }
            .onSuccess { Log.i("RecognitionRevealHandoff", "RESULT_NAVIGATION_SUCCESS attempt=$attemptId route=result") }
            .onFailure {
                dispatchOrchestratedStoreEvent("RESULT_NAVIGATION_FAILED") {
                    revealSessionStore.markNavigationFailed(key, SystemClock.uptimeMillis())
                }
                Log.e("RecognitionRevealHandoff", "RESULT_NAVIGATION_FAILED attempt=$attemptId", it)
                return false
            }
        return true
    }

    LaunchedEffect(gateFallbackRetryAttempt, activeRecognitionAttemptId, currentRoute) {
        val attemptId = gateFallbackRetryAttempt ?: return@LaunchedEffect
        if (attemptId == activeRecognitionAttemptId && currentRoute == "recognizing") {
            retryReadyRecognitionHandoff(attemptId)
        }
        if (gateFallbackRetryAttempt == attemptId) gateFallbackRetryAttempt = null
    }

    fun deliverRecognitionAttempt(result: ProductionRecognitionResult, attemptId: String) {
        if (activeRecognitionAttemptId != attemptId || currentRoute != "recognizing") return
        if (terminalLoggedAttempts.add(attemptId)) {
            recognitionDiagnostics.event("PIPELINE_TERMINAL", "PIPELINE", if (result.ready) "PASS" else "FAIL",
                mapOf("failure_code" to result.failureCode?.name, "status" to result.status.name,
                    "bbox" to result.assessment.primary?.box.toString(), "crop_pixels" to result.cropPixels?.toList(),
                    "top1" to result.prediction?.top1?.toString()), result.failureCause)
        }
        if (result.ready) {
            val handoff = completeRecognitionAttempt(result, attemptId)
            if (handoff == null || !RecognitionRevealDecisionGate.isNavigable(
                    handoff.revealDecision ?: RecognitionRevealDecisionState.WAITING_BOTH,
                )
            ) {
                Log.w(
                    "RecognitionRevealDecision",
                    "NAVIGATION_BLOCKED session=$recognitionSessionId attempt=$attemptId " +
                        "decision=${revealSessionStore.snapshot?.revealDecision} " +
                        "pathBinding=${revealSessionStore.snapshot?.fishPathSnapshotBindingState} " +
                        "pathBound=${revealSessionStore.snapshot?.fishPathSnapshot != null} " +
                        "pendingInputs=${revealSessionStore.snapshot?.fishPathSnapshotBindingDiagnostic?.get("pendingInputs")} " +
                        "bindingReason=${revealSessionStore.snapshot?.fishPathSnapshotBindingDiagnostic?.get("reason")}",
                )
                return
            }
            val key = handoff.key
            if (dispatchOrchestratedStoreEvent("RESULT_NAVIGATION_REQUEST") {
                    revealSessionStore.requestResultNavigation(key, SystemClock.uptimeMillis())
                } != true
            ) {
                Log.w("RecognitionRevealHandoff", "RESULT_HANDOFF_REJECTED phase=NAVIGATION attempt=$attemptId reason=${revealSessionStore.resultNavigationRejectionReason(key)}")
                return
            }
            runCatching { nav.navigate("result") { popUpTo("recognizing") { inclusive = true } } }
                .onSuccess { Log.i("RecognitionRevealHandoff", "RESULT_NAVIGATION_SUCCESS attempt=$attemptId route=result") }
                .onFailure {
                    dispatchOrchestratedStoreEvent("RESULT_NAVIGATION_FAILED") {
                        revealSessionStore.markNavigationFailed(key, SystemClock.uptimeMillis())
                    }
                    Log.e("RecognitionRevealHandoff", "RESULT_NAVIGATION_FAILED attempt=$attemptId", it)
                }
        } else {
            productionResult = result
            recognitionTechnicalFailure = result.failureCode != null
            sessionImage?.let { selected ->
                runCatching {
                    RecognitionResultProductionEvidenceWriter.writeAttemptFailure(
                        activityContext, recognitionSessionId.orEmpty(), attemptId,
                        selected.imageId, selected.photoSha256,
                        diagnosticPlaybackController.currentStage.name,
                        result.failureCode?.name ?: result.status.name,
                        result.status.name, subjectResult.status.name, false,
                        revealSessionStore.snapshot?.fishPathSnapshotBindingState?.name ?: "NOT_STARTED",
                    )
                }.onFailure { Log.e("RecognitionResultEvidence", "attempt failure evidence write failed", it) }
            }
            runCatching { nav.navigate("recognition_issue") { popUpTo("recognizing") { inclusive = true } } }
                .onFailure { Log.e("RecognitionRevealHandoff", "RECOGNITION_ISSUE_NAVIGATION_FAILED attempt=$attemptId", it) }
        }
    }

    fun requestDiagnosticReveal(result: ProductionRecognitionResult, attemptId: String): String? {
        if (activeRecognitionAttemptId != attemptId || currentRoute != "recognizing") return "Recognition attempt is no longer active"
        val selected = sessionImage ?: return "PhotoSession is unavailable"
        if (!result.ready) return "真实分类结果尚未就绪"
        val key = RecognitionRevealKey(recognitionSessionId.orEmpty(), attemptId)
        val decision = revealSessionStore.revealDecisionFor(key)
            ?: return "当前识别尝试身份已失效"
        if (!RecognitionRevealDecisionGate.isReady(decision)) {
            return when (decision) {
                RecognitionRevealDecisionState.WAITING_SLIMSAM -> "等待 SlimSAM 完成质量判断；Next 可继续检查诊断阶段"
                RecognitionRevealDecisionState.WAITING_CLASSIFIER -> "等待 Classifier 返回真实鱼种名称"
                RecognitionRevealDecisionState.WAITING_BOTH -> "等待 Classifier 与 SlimSAM 完成；Next 可继续检查诊断阶段"
                RecognitionRevealDecisionState.WAITING_PSTAR_PATH -> "等待真实 P* 路径绑定；P* Gate 终态不可用时将进入静态 Result"
                RecognitionRevealDecisionState.WAITING_ORB_ONLY_RETURN_PATH -> "等待真实 OrbOnlyReturnPath；其 Gate 超时后将进入静态 Result"
                RecognitionRevealDecisionState.STATIC_RESULT -> "当前分类置信度使用静态候选或手动确认 Result"
                RecognitionRevealDecisionState.RECOGNITION_FAILED -> "Classifier 结果未达到揭晓条件"
                RecognitionRevealDecisionState.CANCELLED -> "识别尝试已取消或被新照片替换"
                RecognitionRevealDecisionState.FISH_FOCUS_READY,
                RecognitionRevealDecisionState.ORB_ONLY_READY -> null
            }
        }
        val handoff = completeRecognitionAttempt(result, attemptId)
            ?: return "RecognitionRevealHandoff is unavailable"
        val samePhoto = handoff.imageId == selected.imageId &&
            handoff.photoSourceIdentity.endsWith("|sha256=" + selected.photoSha256)
        if (!samePhoto) return "photo identity mismatch · stage 10 blocked"
        // Next owns stage progression. The stage 10 controller state and its elapsed
        // position are preserved while Result attaches to the same PhotoSession.
        if (dispatchOrchestratedStoreEvent("RESULT_NAVIGATION_REQUEST") {
                revealSessionStore.requestResultNavigation(key, SystemClock.uptimeMillis())
            } != true
        ) return "Result navigation is already active for this Attempt"
        if (BuildConfig.DEBUG) {
            // Keep Processing underneath Result so the shared diagnostic session can step back
            // from RR09 stage 10 without recreating recognition or its visual controller.
            runCatching { nav.navigate("result") { launchSingleTop = true } }
                .onFailure {
                    dispatchOrchestratedStoreEvent("RESULT_NAVIGATION_FAILED") {
                        revealSessionStore.markNavigationFailed(key, SystemClock.uptimeMillis())
                    }
                    return "Result navigation failed: ${it.message ?: "unknown error"}"
                }
        } else {
            runCatching { nav.navigate("result") { popUpTo("recognizing") { inclusive = true } } }
                .onFailure {
                    dispatchOrchestratedStoreEvent("RESULT_NAVIGATION_FAILED") {
                        revealSessionStore.markNavigationFailed(key, SystemClock.uptimeMillis())
                    }
                    return "Result navigation failed: ${it.message ?: "unknown error"}"
                }
        }
        return null
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0),
    ) { _ ->
        Box(Modifier.fillMaxSize().background(WarmBackground)) {
            // Home is available before authentication. The same route resolves
            // Empty vs Normal from the active local/remote fish archive.
            NavHost(nav, startDestination = "home") {
                composable("login") {
                    LaunchedEffect(Unit) {
                        nav.navigate("auth/login") {
                            popUpTo("login") { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
                composable("auth/login") {
                    LoginV2Screen(
                        loading = authLoading,
                        error = authError,
                        onLogin = { username, password ->
                            if (authLoading) return@LoginV2Screen
                            authLoading = true
                            authError = null
                            scope.launch {
                                try {
                                    val loggedIn = authRepository.login(username, password)
                                    sessionManager.save(loggedIn)
                                    session = loggedIn
                                    adoptGuestArchive(loggedIn)
                                    if (!returnToRecognitionAfterLogin()) {
                                        nav.navigate("home") {
                                            popUpTo("auth/login") { inclusive = true }
                                            launchSingleTop = true
                                        }
                                    }
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    android.util.Log.e("YujianAuth", "login failed", error)
                                    authError = authErrorMessage(error, "登录遇到暂未识别的问题，请稍后重试")
                                } finally {
                                    authLoading = false
                                }
                            }
                        },
                        onRegister = { authError = null; nav.navigate("register") },
                        onForgotPassword = { comingSoon = ComingSoonKind.FORGOT_PASSWORD },
                        onBack = { nav.popBackStack() },
                        onFieldEdited = { if (authError != null) authError = null },
                    )
                }
                composable("register") {
                    RegisterV2Screen(
                        loading = authLoading,
                        error = authError,
                        onRegister = { username, password, nickname ->
                            if (authLoading) return@RegisterV2Screen
                            authLoading = true
                            authError = null
                            scope.launch {
                                var accountCreated = false
                                try {
                                    authRepository.register(username, password, nickname)
                                    accountCreated = true
                                    val registered = authRepository.login(username, password)
                                    sessionManager.save(registered)
                                    session = registered
                                    adoptGuestArchive(registered)
                                    if (!returnToRecognitionAfterLogin()) {
                                        nav.navigate("home") {
                                            popUpTo("auth/login") { inclusive = true }
                                            launchSingleTop = true
                                        }
                                    }
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    if (accountCreated) {
                                        authError = "账号已创建，但自动登录未完成：${authErrorMessage(error, "请使用该账号登录")}"
                                        nav.popBackStack()
                                    } else {
                                        authError = authErrorMessage(error, "注册遇到暂未识别的问题，请稍后重试")
                                    }
                                } finally {
                                    authLoading = false
                                }
                            }
                        },
                        onBackToLogin = { authError = null; nav.popBackStack() },
                        onFieldEdited = { if (authError != null) authError = null },
                    )
                }
                composable("home", exitTransition = {
                    fadeOut(tween(240))
                }) {
                    val active = session
                    // The Home state is derived only from fish records. Login,
                    // loading, and server statistics never select Empty/Normal.
                    val resolvedHomeState = resolveHomeState(catchesState.catches, catchesState.resolved)
                    val showEmpty = resolvedHomeState == HomeState.EMPTY ||
                        (resolvedHomeState == null && validHomeRecords(catchesState.catches).isEmpty())
                    HomeScreen(
                        nickname = active?.nickname.orEmpty(),
                        statistics = catchesState.statistics,
                        recentCatches = catchesState.catches,
                        resolveImageUrl = { path ->
                            if (path != null && File(path).exists()) "file://$path" else catchRepository.resolveUrl(path)
                        },
                        accessToken = active?.accessToken.orEmpty(),
                        isLoggedIn = active != null,
                        avatarUrl = active?.avatarUrl,
                        showEmptyState = showEmpty,
                        isResolving = resolvedHomeState == null && catchesState.catches.isNotEmpty(),
                        onIdentify = { enterCapture() },
                        onAlbumClick = { enterCapture(openGallery = true) },
                        onLoginClick = { nav.navigate("auth/login") { launchSingleTop = true } },
                        onSpeciesClick = { nav.navigate("guide") },
                        onCatchesClick = { nav.navigate("my_catches") },
                        onRecordDaysClick = { nav.navigate("record_calendar") },
                        onProfileClick = { if (active == null) nav.navigate("auth/login") else nav.navigate("my") },
                        onCatchClick = { catchId -> nav.navigate("catch/" + Uri.encode(catchId)) },
                    )
                }
                composable(
                    route = "memory_capture/{catchId}/{captureMode}",
                    arguments = listOf(
                        navArgument("catchId") { type = NavType.StringType },
                        navArgument("captureMode") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val catchId = entry.arguments?.getString("catchId").orEmpty()
                    val captureMode = FishMemoryCaptureMode.fromRoute(entry.arguments?.getString("captureMode"))
                    FishMemoryCaptureScreen(
                        recordId = catchId,
                        initialMode = captureMode,
                        store = localCatchOverlays,
                        onBack = { nav.popBackStack() },
                        onCaptured = { file, mimeType ->
                            scope.launch {
                                runCatching {
                                    withContext(Dispatchers.IO) {
                                        localCatchOverlays.attachCapture(catchId, file, mimeType)
                                    }
                                }.onSuccess {
                                    catchesState = catchesState.copy(
                                        catches = catchesState.catches.map { item ->
                                            if (item.id == catchId) localCatchOverlays.apply(item) else item
                                        },
                                    )
                                    nav.popBackStack()
                                }.onFailure {
                                    Toast.makeText(activityContext, "影像关联失败，请重试", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    )
                }
                composable(
                    route = FishRecordDetailRoute,
                    arguments = listOf(
                        navArgument("catchId") { type = NavType.StringType },
                        navArgument("section") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { entry ->
                    val catchId = entry.arguments?.getString("catchId").orEmpty()
                    val initialSection = entry.arguments?.getString("section").orEmpty()
                    var editingRecord by remember(catchId) { mutableStateOf<RemoteCatch?>(null) }
                    val detailState = FishRecordDetailPresentation.resolve(
                        catchId = catchId,
                        records = catchesState.catches,
                        loading = catchesState.loading,
                        error = catchesState.error,
                    )
                    FishRecordDetailScreen(
                        uiState = detailState,
                        initialSection = initialSection,
                        imageUrlFor = { record ->
                            if (File(record.imageUrl).exists()) "file://${record.imageUrl}"
                            else catchRepository.resolveUrl(record.imageUrl)
                        },
                        bsideUrlFor = { record -> catchRepository.resolveUrl(record.bsideUri) },
                        accessToken = session?.accessToken.orEmpty(),
                        onBack = { nav.popBackStack() },
                        onRetry = { catchReload++ },
                        onOpenFishGuide = { record ->
                            if (record.speciesId.isNotBlank()) {
                                nav.navigate("species/${Uri.encode(record.speciesId)}")
                            } else {
                                Toast.makeText(activityContext, "这条鱼获暂缺鱼鉴条目关联", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onShare = { record ->
                            val shareText = buildList {
                                add("鱼获记录：${presentationSpeciesName(record.speciesName)}")
                                FishRecordDetailPresentation.measurement(record)?.let { add("尺寸：$it") }
                                FishRecordDetailPresentation.location(record)?.let { add("地点：$it") }
                            }.joinToString(separator = "\n")
                            runCatching {
                                activityContext.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "分享鱼获")
                                            putExtra(Intent.EXTRA_TEXT, shareText)
                                        },
                                        "分享鱼获",
                                    ),
                                )
                            }.onFailure {
                                Toast.makeText(activityContext, "暂时无法分享这条鱼获", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onEditRecord = { record ->
                            editingRecord = record
                        },
                        onAddMedia = { record ->
                            pendingMediaCatchId = record.id
                            memoryMediaPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                            )
                        },
                        onContinuePhoto = { record ->
                            nav.navigate("memory_capture/${Uri.encode(record.id)}/${FishMemoryCaptureMode.PHOTO.routeValue}")
                        },
                        onRecordVideo = { record ->
                            nav.navigate("memory_capture/${Uri.encode(record.id)}/${FishMemoryCaptureMode.VIDEO.routeValue}")
                        },
                        onGenerateMemory = if (session != null) {
                            { record -> requestBsideGeneration(record) }
                        } else null,
                        onRefreshBsideStatus = { id -> refreshBsideStatus(id) },
                    )
                    editingRecord?.let { record ->
                        FishRecordEditSheet(
                            record = record,
                            speciesCatalog = guideSpecies,
                            resolveCoverUrl = fishKnowledgeRepository::resolveAssetUrl,
                            onDismiss = { editingRecord = null },
                            onSave = { draft ->
                                runCatching { localCatchOverlays.saveEdit(record.id, draft) }
                                    .getOrDefault(false)
                                    .also { saved ->
                                        if (saved) {
                                            catchesState = catchesState.copy(
                                                catches = catchesState.catches.map { item ->
                                                    if (item.id == record.id) localCatchOverlays.apply(item) else item
                                                },
                                            )
                                        }
                                    }
                            },
                        )
                    }
                }
                composable(
                    route = "first_capture_guide?returnToHome={returnToHome}",
                    arguments = listOf(navArgument("returnToHome") {
                        type = NavType.BoolType
                        defaultValue = true
                    }),
                    enterTransition = { fadeIn(tween(240)) },
                    exitTransition = { fadeOut(tween(240)) },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None },
                ) { entry ->
                    val returnToHome = entry.arguments?.getBoolean("returnToHome") ?: true
                    Box(Modifier.fillMaxSize()) {
                        RecognitionFirstCaptureGuideOverlay(
                            onComplete = {
                                RecognitionFirstCaptureGuideStore(context).markCompleted()
                                startCapture(
                                    returnToHome = returnToHome,
                                    replaceGuideEntry = true,
                                )
                            },
                            onDismiss = {
                                clearRecognitionSession()
                                nav.popBackStack()
                            },
                        )
                    }
                }
                composable(
                    route = "identify?openGallery={openGallery}",
                    arguments = listOf(navArgument("openGallery") {
                        type = NavType.BoolType
                        defaultValue = false
                    }),
                    enterTransition = { fadeIn(tween(240)) },
                    exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None },
                ) { entry ->
                    IdentifyScreen(
                        image = sessionImage,
                        autoOpenGallery = entry.arguments?.getBoolean("openGallery") == true,
                        captureResetToken = captureResetToken,
                        onBack = {
                            clearRecognitionSession()
                            nav.popBackStack()
                        },
                        onImageReady = { selected -> handleIdentifyImageReady(selected) },
                    )
                }
                composable(
                    "recognizing",
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None },
                ) {
                    val attemptId = activeRecognitionAttemptId
                    RecognizingScreen(
                        image = sessionImage,
                        onBack = {
                            if (attemptId != null && activeRecognitionAttemptId == attemptId) {
                                startCapture(preserveSession = true)
                            }
                        },
                        recognize = { onProgress ->
                            if (attemptId == null || activeRecognitionAttemptId != attemptId) {
                                throw CancellationException("recognition attempt was superseded")
                            }
                            val selected = requireNotNull(sessionImage)
                            val modelBranchBoundary = recognitionFullFlowOrchestrator?.let { orchestrator ->
                                object : com.yujian.ai.ai.RecognitionPipelineModelBranchBoundary {
                                    override suspend fun <T> execute(
                                        branchName: String,
                                        operation: suspend () -> T,
                                    ): T {
                                        val branch = when (branchName) {
                                            "DETECTOR" -> com.yujian.ai.ui.recognition.reveal.RecognitionModelBranch.DETECTOR
                                            "CLASSIFIER" -> com.yujian.ai.ui.recognition.reveal.RecognitionModelBranch.CLASSIFIER
                                            else -> error("UNKNOWN_RECOGNITION_MODEL_BRANCH:$branchName")
                                        }
                                        val identity = requireNotNull(orchestrator.currentSceneIdentity()) {
                                            "RECOGNITION_MODEL_BRANCH_WITHOUT_CURRENT_ATTEMPT:$branchName"
                                        }
                                        return orchestrator.executeModelBoundary(identity, branch, operation)
                                    }
                                }
                            }
                            val result = recognitionPipeline.recognize(
                                selected.bitmap,
                                onProgress = { progress ->
                                    if (activeRecognitionAttemptId != attemptId ||
                                        sessionImage?.imageId != selected.imageId ||
                                        sessionImage?.photoSha256 != selected.photoSha256
                                    ) {
                                        throw CancellationException("recognition progress belongs to a stale PhotoSession")
                                    }
                                    onProgress(progress)
                                    recognitionDiagnostics.event("PHASE_${progress.phase.name}", progress.phase.name, "STARTED",
                                        mapOf("quality" to progress.assessment?.qualityLevel?.name,
                                            "reason" to progress.assessment?.qualityReason))
                                },
                                modelIdentity = com.yujian.ai.ai.RecognitionModelIdentity(
                                    sessionId = requireNotNull(recognitionSessionId),
                                    attemptId = attemptId,
                                    imageId = selected.imageId,
                                    photoSha256 = selected.photoSha256,
                                    photoIdentity = selected.photoIdentity,
                                    attemptDeadline = recognitionAttemptDeadline,
                                ),
                                onDiagnostic = { name, stage, status, details, error ->
                                    recognitionDiagnostics.event(name, stage, status, details, error)
                                },
                                modelBranchBoundary = modelBranchBoundary,
                            )
                            if (activeRecognitionAttemptId != attemptId) {
                                throw CancellationException("recognition attempt was superseded")
                            }
                            val highConfidence = result.prediction?.let {
                                resolveRecognitionResultState(it) == RecognitionUiState.RESULT_HIGH
                            } == true
                            val savedDecision = dispatchOrchestratedStoreEvent("CLASSIFIER_RESULT") { revealSessionStore.recordClassifierResult(
                                key = RecognitionRevealKey(requireNotNull(recognitionSessionId), attemptId),
                                result = result,
                                inferenceAsset = null,
                                highConfidenceResult = highConfidence,
                            ) }
                            recordFishPathSessionStoreBinding(
                                "CLASSIFIER_RESULT",
                                RecognitionRevealKey(requireNotNull(recognitionSessionId), attemptId),
                            )
                            if (savedDecision != null) {
                                productionResult = result
                                prediction = result.prediction
                                Log.i(
                                    "RecognitionRevealDecision",
                                    "CLASSIFIER_SAVED session=$recognitionSessionId attempt=$attemptId " +
                                        "image=${selected.imageId} sha256=${selected.photoSha256} ready=${result.ready} " +
                                        "decision=$savedDecision",
                                )
                            }
                            // Persistence is outside the model critical path: the real
                            // Classifier completion is saved and delivered immediately.
                            scope.launch {
                                runCatching { inferenceRecorder.record(selected, result) }
                                    .onSuccess { recordedAsset ->
                                        if (activeRecognitionAttemptId == attemptId &&
                                            sessionImage?.imageId == selected.imageId &&
                                            sessionImage?.photoSha256 == selected.photoSha256
                                        ) {
                                            inferenceAsset = recordedAsset
                                            dispatchOrchestratedStoreEvent("CLASSIFIER_ASSET_RESULT") { revealSessionStore.recordClassifierResult(
                                                key = RecognitionRevealKey(requireNotNull(recognitionSessionId), attemptId),
                                                result = result,
                                                inferenceAsset = recordedAsset,
                                                highConfidenceResult = highConfidence,
                                            ) }
                                        }
                                    }
                                    .onFailure { error ->
                                        Log.w("RecognitionRevealDecision", "INFERENCE_ASSET_WRITE_FAILED image=" + selected.imageId, error)
                                    }
                            }
                            result
                        },
                        generateSubjectWithConfidence = { selected, box, confidence ->
                            val sessionId = recognitionSessionId.orEmpty()
                            val activeAttempt = attemptId.orEmpty()
                            subjectResult = FishSubjectResult(SubjectStatus.PROCESSING)
                            Log.i(
                                "RecognitionSubjectRunner",
                                "SLIMSAM_QUEUED session=$sessionId attempt=$activeAttempt image=${selected.imageId} " +
                                    "sha256=${selected.photoSha256} detector_confidence=$confidence bbox=$box",
                            )
                            val orchestrator = requireNotNull(recognitionFullFlowOrchestrator) {
                                "RECOGNITION_FULL_FLOW_ORCHESTRATOR_REQUIRED_BEFORE_MASK_DECODER"
                            }
                            val decoderExecutionBoundary = object : SlimSamDecoderExecutionBoundary {
                                    override suspend fun <T> execute(
                                        evidence: SlimSamDecoderRuntimeEvidence,
                                        operation: suspend () -> T,
                                    ): T {
                                        val currentIdentity = requireNotNull(orchestrator.currentSceneIdentity()) {
                                            "SLIMSAM_DECODER_WITHOUT_CURRENT_ATTEMPT"
                                        }
                                        val runtimeIdentity = evidence.identity
                                        check(
                                            runtimeIdentity.sessionId == currentIdentity.sessionId &&
                                                runtimeIdentity.attemptId == currentIdentity.attemptId &&
                                                runtimeIdentity.imageId == currentIdentity.imageId &&
                                                runtimeIdentity.photoSha256 == currentIdentity.photoSha256 &&
                                                runtimeIdentity.photoIdentity == currentIdentity.photoIdentity
                                        ) { "SLIMSAM_DECODER_RUNTIME_IDENTITY_MISMATCH" }
                                        val remainingMs = requireNotNull(recognitionAttemptDeadline)
                                            .remainingMs(SystemClock.uptimeMillis())
                                        check(remainingMs > 0L) { "ATTEMPT_DEADLINE_EXPIRED_BEFORE_DECODER_BRANCH_WAIT" }
                                        orchestrator.awaitModelBranchesReady(
                                            identity = currentIdentity,
                                            branches = setOf(
                                                RecognitionModelBranch.CLASSIFIER,
                                                RecognitionModelBranch.VISION_ENCODER,
                                            ),
                                            timeoutMs = remainingMs,
                                        )
                                        val classifierEvidence = requireNotNull(
                                            orchestrator.modelOutputEvidence(
                                                RecognitionModelBranch.CLASSIFIER,
                                                currentIdentity,
                                            ),
                                        ) { "CLASSIFIER_OUTPUT_RECEIPT_MISSING_BEFORE_DECODER" }
                                        val admissionEvidence = RecognitionDecoderAdmissionEvidence(
                                            classifier = classifierEvidence,
                                            embedding = RecognitionModelOutputEvidence(
                                                identity = currentIdentity,
                                                modelId = evidence.encoderModelId,
                                                modelSha256 = evidence.encoderModelSha256,
                                                outputContentSha256 = evidence.embeddingOutputContentSha256,
                                                ready = true,
                                            ),
                                            prompt = RecognitionDecoderPromptEvidence(
                                                identity = currentIdentity,
                                                promptContentSha256 = evidence.promptContentSha256,
                                                pointCount = evidence.promptPointCount,
                                            ),
                                            decoderSession = RecognitionDecoderSessionEvidence(
                                                modelId = evidence.decoderModelId,
                                                modelSha256 = evidence.decoderModelSha256,
                                                ready = evidence.decoderSessionReady,
                                            ),
                                        )
                                        return orchestrator.executeDecoderBoundary(
                                            identity = currentIdentity,
                                            evidence = admissionEvidence,
                                            operation = operation,
                                        )
                                    }
                            }
                            subjectAttemptRunner.request(
                                selected, box, confidence, sessionId, activeAttempt,
                                requireNotNull(recognitionAttemptDeadline),
                                acceptanceInScreen = true,
                                decoderExecutionBoundary = decoderExecutionBoundary,
                            ) { resolved, geometry ->
                                if (resolved.status != SubjectStatus.READY &&
                                    activeRecognitionAttemptId == activeAttempt && sessionImage?.imageId == selected.imageId &&
                                    sessionImage?.photoSha256 == selected.photoSha256) {
                                    subjectResult = resolved
                                    if (resolved.status != SubjectStatus.PROCESSING) {
                                        runCatching {
                                            RecognitionResultProductionEvidenceWriter.writeAttemptFailure(
                                                activityContext, sessionId, activeAttempt,
                                                selected.imageId, selected.photoSha256,
                                                diagnosticPlaybackController.currentStage.name,
                                                resolved.errorCode ?: resolved.status.name,
                                                if (productionResult?.ready == true) "READY" else "NOT_READY",
                                                resolved.status.name, false,
                                                revealSessionStore.snapshot?.fishPathSnapshotBindingState?.name ?: "NOT_STARTED",
                                            )
                                        }.onFailure { Log.e("RecognitionResultEvidence", "subject failure evidence write failed", it) }
                                    }
                                    dispatchOrchestratedStoreEvent("SUBJECT_GEOMETRY") {
                                        revealSessionStore.updateSubject(RecognitionRevealKey(sessionId, activeAttempt), resolved, geometry)
                                    }
                                    scope.launch { retryReadyRecognitionHandoff(activeAttempt) }
                                }
                            }.await()
                        },
                        prepareSubject = { selected ->
                            subjectPreviewEngine.prepare(
                                selected,
                                RecognitionModelIdentity(
                                    sessionId = recognitionSessionId.orEmpty(),
                                    attemptId = attemptId.orEmpty(),
                                    imageId = selected.imageId,
                                    photoSha256 = selected.photoSha256,
                                    photoIdentity = selected.photoIdentity,
                                    attemptDeadline = recognitionAttemptDeadline,
                                ),
                            )
                        },
                        onSlimSamTiming = { identity, stage, event, startNs, endNs, result ->
                            slimSamRuntime.recordPhotoStage(
                                identity,
                                stage = stage,
                                event = event,
                                startUptimeNs = startNs,
                                endUptimeNs = endNs,
                                result = result,
                            )
                        },
                        onPhotoFrameRequested = { armOrchestratedGate(RecognitionGateId.PHOTO_FIRST_FRAME) },
                        onPhotoFrameCommitted = { committedAtMs ->
                            armOrchestratedGate(RecognitionGateId.PROCESSING_GEOMETRY)
                        },
                        onSubjectGeometry = { resolvedSubject, geometry ->
                            val sessionId = recognitionSessionId
                            if (sessionId != null && attemptId != null &&
                                activeRecognitionAttemptId == attemptId && sessionImage != null &&
                                (geometry == null || sessionImage?.imageId == geometry.imageId)
                            ) {
                                if (resolvedSubject.status != SubjectStatus.PROCESSING) {
                                    armOrchestratedGate(RecognitionGateId.MASK_CONTOUR_PSTAR)
                                    if (resolvedSubject.status != SubjectStatus.READY) {
                                        satisfyOrchestratedGate(
                                            RecognitionGateId.MASK_CONTOUR_PSTAR,
                                            sourceEventId = "MASK_TERMINAL:${resolvedSubject.status.name}",
                                            stageId = diagnosticPlaybackController.currentStage.name,
                                            kfId = "KF10",
                                            contentHash = resolvedSubject.maskSha256.takeIf(String::isNotBlank),
                                            resultStatus = "DEGRADED_ACCEPTED",
                                        )
                                    }
                                }
                                subjectResult = resolvedSubject
                                dispatchOrchestratedStoreEvent("SUBJECT_GEOMETRY") { revealSessionStore.updateSubject(
                                    RecognitionRevealKey(sessionId, attemptId),
                                    resolvedSubject,
                                    geometry,
                                ) }
                                recordFishPathSessionStoreBinding(
                                    "SUBJECT_GEOMETRY",
                                    RecognitionRevealKey(sessionId, attemptId),
                                )
                                scope.launch { retryReadyRecognitionHandoff(attemptId) }
                            }
                        },
                        onProcessingPhotoSnapshot = { photo ->
                            val sessionId = recognitionSessionId
                            if (sessionId != null && attemptId != null && activeRecognitionAttemptId == attemptId) {
                                val measuredGeometryVersion = photo.geometryVersion.takeIf { it > 0L }
                                val bounds = photo.viewportBoundsInWindow
                                val measuredViewportIdentity = if (bounds.isValid()) {
                                    listOf(bounds.left, bounds.top, bounds.right, bounds.bottom)
                                        .joinToString(":") { it.toRawBits().toUInt().toString(16) }
                                } else null
                                val priorGeometryVersion = activeGateGeometryVersion
                                val priorViewportIdentity = activeGateViewportIdentity
                                if (priorGeometryVersion != null &&
                                    (priorGeometryVersion != measuredGeometryVersion ||
                                        priorViewportIdentity != measuredViewportIdentity)
                                ) {
                                    val now = SystemClock.uptimeMillis()
                                    val geometryInvalidated = gateDeadlineTracker?.invalidateSatisfiedGate(
                                        RecognitionGateId.PROCESSING_GEOMETRY,
                                        "PROCESSING_GEOMETRY_IDENTITY_CHANGED_AFTER_RECEIPT",
                                        now,
                                        expected = "version=$priorGeometryVersion viewport=$priorViewportIdentity",
                                        actual = "version=$measuredGeometryVersion viewport=$measuredViewportIdentity",
                                    ) == true
                                    val anchorInvalidated = gateDeadlineTracker?.invalidateSatisfiedGate(
                                        RecognitionGateId.ORB_ANCHOR,
                                        "ORB_ANCHOR_IDENTITY_CHANGED_AFTER_RECEIPT",
                                        now,
                                        expected = "version=$priorGeometryVersion viewport=$priorViewportIdentity",
                                        actual = "version=$measuredGeometryVersion viewport=$measuredViewportIdentity",
                                    ) == true
                                    if (geometryInvalidated || anchorInvalidated) gateDeadlineWake.trySend(Unit)
                                    acceptedGateGeometryVersions.clear()
                                    acceptedGateViewportIdentities.clear()
                                }
                                activeGateGeometryVersion = measuredGeometryVersion
                                activeGateViewportIdentity = measuredViewportIdentity
                                // This callback may precede the first committed photo frame. The
                                // controller caches the measured geometry; the accepted PFF
                                // callback is the only production path that arms this child Gate.
                                dispatchOrchestratedStoreEvent("PROCESSING_PHOTO_SNAPSHOT") {
                                    revealSessionStore.updateProcessingPhoto(RecognitionRevealKey(sessionId, attemptId), photo)
                                }
                                recordFishPathSessionStoreBinding(
                                    "PROCESSING_PHOTO",
                                    RecognitionRevealKey(sessionId, attemptId),
                                )
                                scope.launch { retryReadyRecognitionHandoff(attemptId) }
                            }
                        },
                        onFishPathSnapshot = { pathSnapshot, prepareController, commitController ->
                            val sessionId = recognitionSessionId
                            if (sessionId != null && attemptId != null && activeRecognitionAttemptId == attemptId &&
                                sessionImage?.imageId == pathSnapshot.imageId &&
                                sessionImage?.photoSha256 == pathSnapshot.photoSha256
                            ) {
                                val key = RecognitionRevealKey(sessionId, attemptId)
                                val currentDecision = diagnosticPlaybackController.currentRevealDecision()
                                if (currentDecision in setOf(
                                        RecognitionRevealDecisionState.FISH_FOCUS_READY,
                                        RecognitionRevealDecisionState.ORB_ONLY_READY,
                                    ) && gateDeadlineTracker?.isSatisfied(RecognitionGateId.REVEAL_DECISION) != true
                                ) {
                                    armOrchestratedGate(RecognitionGateId.REVEAL_DECISION)
                                    satisfyOrchestratedGate(
                                        RecognitionGateId.REVEAL_DECISION,
                                        sourceEventId = "REVEAL_BRANCH_DECIDED:${currentDecision.name}",
                                        stageId = RecognitionSceneStage.PATH_TO_FISH.name,
                                        kfId = "KF09",
                                        contentHash = sessionImage?.photoSha256,
                                    )
                                }
                                if (gateDeadlineTracker?.isSatisfied(RecognitionGateId.MASK_CONTOUR_PSTAR) != true) {
                                    armOrchestratedGate(RecognitionGateId.MASK_CONTOUR_PSTAR)
                                    satisfyOrchestratedGate(
                                        RecognitionGateId.MASK_CONTOUR_PSTAR,
                                        sourceEventId = "MASK_CONTOUR_PSTAR_READY:${pathSnapshot.fishPathId}",
                                        stageId = RecognitionSceneStage.PATH_TO_FISH.name,
                                        kfId = "KF10",
                                        geometryVersion = pathSnapshot.geometryVersion,
                                        contentHash = pathSnapshot.calculateContentSha256(),
                                    )
                                }
                                armOrchestratedGate(RecognitionGateId.PATH_BOUND)
                                val controllerPrepared = prepareController()
                                val activeImage = sessionImage
                                val sceneIdentity = RecognitionSceneIdentity(
                                    sessionId = sessionId,
                                    attemptId = attemptId,
                                    imageId = pathSnapshot.imageId,
                                    photoSha256 = pathSnapshot.photoSha256,
                                    photoContentVersion = activeImage?.photoIdentity?.photoContentVersion ?: 0L,
                                    photoIdentity = activeImage?.photoIdentity,
                                )
                                val storePrepared = controllerPrepared &&
                                    recognitionFullFlowOrchestrator?.dispatchSceneEvent(
                                        sceneIdentity,
                                        "FISHPATH_STORE_PREPARE",
                                    ) { revealSessionStore.prepareFishPathSnapshot(key, pathSnapshot) } == true
                                val contentHash = pathSnapshot.calculateContentSha256()
                                val commitIdentity = RecognitionPathBindingIdentity(
                                    recognitionSessionId = sessionId,
                                    attemptId = attemptId,
                                    photoId = pathSnapshot.imageId,
                                    photoIdentityHash = pathSnapshot.photoSha256,
                                    pathSnapshotContentHash = contentHash,
                                    fishPathId = pathSnapshot.fishPathId,
                                    maskSha256 = pathSnapshot.maskSha256,
                                    maskVersion = pathSnapshot.maskVersion,
                                    geometryVersion = pathSnapshot.geometryVersion,
                                )
                                val committedReceipt = recognitionFullFlowOrchestrator?.commitFishPathBinding(
                                    identity = sceneIdentity,
                                    pathIdentity = commitIdentity,
                                    controllerPrepared = controllerPrepared,
                                    storePrepared = storePrepared,
                                    commitController = commitController,
                                    commitStore = { receipt -> recognitionFullFlowOrchestrator
                                        ?.dispatchSceneEvent(sceneIdentity, "FISHPATH_STORE_COMMIT") {
                                            revealSessionStore.commitPreparedFishPathSnapshot(key, receipt)
                                        } == true
                                    },
                                    compensateController = { receipt -> recognitionFullFlowOrchestrator
                                        ?.dispatchSceneEvent(sceneIdentity, "FISHPATH_CONTROLLER_COMPENSATE") {
                                            diagnosticPlaybackController.abortFishPathBinding(receipt)
                                        }
                                    },
                                    abortStore = { receipt -> recognitionFullFlowOrchestrator
                                        ?.dispatchSceneEvent(sceneIdentity, "FISHPATH_STORE_ABORT") {
                                            revealSessionStore.abortPreparedFishPathSnapshot(key, receipt?.receiptId)
                                        }
                                    },
                                )
                                val accepted = committedReceipt != null
                                if (accepted) {
                                    satisfyOrchestratedGate(
                                        RecognitionGateId.PATH_BOUND,
                                        sourceEventId = requireNotNull(committedReceipt).receiptId,
                                        stageId = RecognitionSceneStage.PATH_TO_FISH.name,
                                        kfId = "KF10",
                                        geometryVersion = pathSnapshot.geometryVersion,
                                        contentHash = contentHash,
                                        snapshotId = pathSnapshot.fishPathId,
                                        snapshotContentHash = contentHash,
                                        eventTimestampUptimeMs = requireNotNull(committedReceipt).committedAtUptimeMs,
                                    )
                                } else {
                                    failOrchestratedGate(RecognitionGateId.PATH_BOUND, "PATH_BIND_PREPARE_OR_COMMIT_REJECTED")
                                }
                                recordFishPathSessionStoreBinding("PATH_BIND_COMMIT", key)
                                android.util.Log.i(
                                    "RecognitionRevealHandoff",
                                    "FISH_PATH_SNAPSHOT session=$sessionId attempt=$attemptId " +
                                        "image=${pathSnapshot.imageId} path=${pathSnapshot.fishPathId} " +
                                        "mask=${pathSnapshot.maskSha256.take(16)} mask_version=${pathSnapshot.maskVersion} " +
                                        "geometry_version=${pathSnapshot.geometryVersion} received=$accepted " +
                                        "binding=${revealSessionStore.snapshot?.fishPathSnapshotBindingState} " +
                                        "reason=${revealSessionStore.snapshot?.fishPathSnapshotBindingDiagnostic?.get("reason")}",
                                )
                                scope.launch { retryReadyRecognitionHandoff(attemptId) }
                                accepted
                            } else {
                                false
                            }
                        },
                        onOrbOnlyReturnPathSnapshot = { routeSnapshot ->
                            val sessionId = recognitionSessionId
                            val activeAttempt = attemptId
                            val activeImage = sessionImage
                            if (sessionId != null && activeAttempt != null &&
                                activeRecognitionAttemptId == activeAttempt && activeImage != null &&
                                activeImage.imageId == routeSnapshot.imageId &&
                                activeImage.photoSha256 == routeSnapshot.photoSha256
                            ) {
                                val identity = com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity(
                                    sessionId = sessionId,
                                    attemptId = activeAttempt,
                                    imageId = activeImage.imageId,
                                    photoSha256 = activeImage.photoSha256,
                                    photoContentVersion = activeImage.photoIdentity?.photoContentVersion ?: 0L,
                                    photoIdentity = activeImage.photoIdentity,
                                )
                                val controllerAccepted = recognitionFullFlowOrchestrator?.dispatchSceneEvent(
                                    identity,
                                    "ORB_ONLY_RETURN_PATH_CONTROLLER",
                                ) {
                                    diagnosticPlaybackController.onOrbOnlyReturnPathAvailable(routeSnapshot, identity)
                                } == true
                                val storeAccepted = recognitionFullFlowOrchestrator?.dispatchSceneEvent(
                                    identity,
                                    "ORB_ONLY_RETURN_PATH_SESSION_STORE",
                                ) {
                                    revealSessionStore.updateOrbOnlyReturnPathSnapshot(
                                        RecognitionRevealKey(sessionId, activeAttempt),
                                        routeSnapshot,
                                    )
                                } == true
                                android.util.Log.i(
                                    "RecognitionRevealHandoff",
                                    "ORB_ONLY_RETURN_PATH session=$sessionId attempt=$activeAttempt " +
                                        "path=${routeSnapshot.pathId} geometry=${routeSnapshot.geometryVersion} " +
                                        "accepted=${storeAccepted && controllerAccepted}",
                                )
                                scope.launch { retryReadyRecognitionHandoff(activeAttempt) }
                            }
                        },
                        recognitionSessionId = recognitionSessionId,
                        recognitionAttemptId = attemptId,
                        recognitionEvidenceRecorder = recognitionEvidenceRecorder,
                        recognitionAttemptDeadline = recognitionAttemptDeadline,
                        diagnosticPlaybackController = diagnosticPlaybackController,
                        recognitionFullFlowOrchestrator = recognitionFullFlowOrchestrator,
                        diagnosticDisplayMode = diagnosticDisplayMode,
                        diagnosticReturnRevision = diagnosticReturnRevision,
                        onDiagnosticDisplayModeChange = { diagnosticDisplayMode = it },
                        onDiagnosticRevealRequested = { result ->
                            val activeAttempt = attemptId
                            if (activeAttempt == null) "Recognition attempt is unavailable"
                            else requestDiagnosticReveal(result, activeAttempt)
                        },
                        onFinished = { result ->
                            val activeAttempt = attemptId
                            if (activeAttempt != null) deliverRecognitionAttempt(result, activeAttempt)
                        },
                        onFinishedAccepted = { result ->
                            val activeAttempt = attemptId
                            val accepted = if (!result.ready) currentRoute != "recognizing"
                            else activeAttempt?.let {
                                revealSessionStore.navigationAccepted(
                                    RecognitionRevealKey(recognitionSessionId.orEmpty(), it),
                                )
                            } == true
                            Log.i("RecognitionRevealHandoff", "RESULT_HANDOFF_${if (accepted) "ACCEPTED" else "REJECTED"} phase=CALLBACK attempt=$activeAttempt route=$currentRoute reason=${if (accepted) "NONE" else "NAVIGATION_NOT_ACCEPTED"}")
                            accepted
                        },
                        initialRecognitionResult = revealSessionStore.snapshot?.productionResult ?: productionResult,
                        initialSubjectResult = revealSessionStore.snapshot?.subjectResult ?: subjectResult,
                        onFailure = { error ->
                            if (attemptId != null && activeRecognitionAttemptId == attemptId && currentRoute == "recognizing") {
                                if (terminalLoggedAttempts.add(attemptId)) {
                                    recognitionDiagnostics.event("PIPELINE_TERMINAL", "PIPELINE", "FAIL",
                                        mapOf("failure_code" to (error as? com.yujian.ai.ai.RecognitionStageFailureException)?.failureCode?.name,
                                            "failure_stage" to if (error.message?.contains("CLASSIFIER") == true) "CLASSIFIER_MODEL_LOAD" else "MODEL_PIPELINE"), error)
                                }
                                productionResult = null
                                recognitionTechnicalFailure = true
                                nav.navigate("recognition_issue") { popUpTo("recognizing") { inclusive = true } }
                            }
                        },
                    )
                }
                composable(
                    "recognition_issue",
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None },
                ) {
                    val current = productionResult
                    if (current == null && !recognitionTechnicalFailure) {
                        LaunchedEffect(Unit) { startCapture() }
                    } else {
                        RecognitionIssueScreen(
                            image = sessionImage,
                            result = current,
                            technicalFailure = recognitionTechnicalFailure,
                            diagnostics = recognitionDiagnostics.read(activeRecognitionAttemptId),
                            onCopyDiagnostics = {
                                (activityContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager)
                                    .setPrimaryClip(ClipData.newPlainText("识别诊断", recognitionDiagnostics.read(activeRecognitionAttemptId)))
                            },
                            onExportDiagnostics = {
                                runCatching {
                                    val file = recognitionDiagnostics.export(activeRecognitionAttemptId, activityContext.cacheDir)
                                    val uri = FileProvider.getUriForFile(activityContext, "${activityContext.packageName}.fileprovider", file)
                                    activityContext.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                        type = "application/zip"; putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }, "导出识别诊断").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure { Log.e("RecognitionDiagnostics", "EXPORT_FAILED", it) }
                            },
                            onBack = { startCapture(preserveSession = true) },
                            onChooseAnother = { startCapture(preserveSession = true) },
                            onChooseGallery = { startCapture(openGallery = true, preserveSession = true) },
                        )
                    }
                }
                composable(
                    "result",
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None },
                ) {
                    val revealSnapshot = revealSessionStore.snapshot?.takeIf { snapshot ->
                        snapshot.recognitionSessionId == recognitionSessionId &&
                            snapshot.recognitionAttemptId == activeRecognitionAttemptId
                    }
                    val resultKey = if (recognitionSessionId != null && activeRecognitionAttemptId != null) {
                        RecognitionRevealKey(recognitionSessionId!!, activeRecognitionAttemptId!!)
                    } else null
                    val resultSnapshot = resultKey?.let(revealSessionStore::resultSnapshot)
                    val revealHandoff = resultSnapshot?.handoff
                    LaunchedEffect(resultSnapshot?.key, gateDeadlineTracker) {
                        if (resultSnapshot != null) {
                            armOrchestratedGate(RecognitionGateId.RESULT_HOST_GEOMETRY, blocksAutoPlayback = false)
                            armOrchestratedGate(RecognitionGateId.HANDOFF_ACK)
                        }
                    }
                    LaunchedEffect(resultSnapshot?.key) {
                        val attachedSnapshot = resultSnapshot ?: return@LaunchedEffect
                        val attached = dispatchOrchestratedStoreEvent("RESULT_HOST_ATTACHED") { revealSessionStore.markResultAttached(
                            attachedSnapshot.key,
                            SystemClock.uptimeMillis(),
                        ) } == true
                        Log.i(
                            "RecognitionRevealHandoff",
                            "RESULT_ROUTE_ATTACHED session=${attachedSnapshot.key.recognitionSessionId} " +
                                "attempt=${attachedSnapshot.key.recognitionAttemptId} attached=$attached " +
                                "uptime_ms=${SystemClock.uptimeMillis()}",
                        )
                    }
                    LaunchedEffect(Unit) {
                        subjectModelState = subjectModelManager.checkStatus()
                    }
                    if (resultSnapshot == null) {
                        LaunchedEffect(Unit) {
                            if (!navigatingFromResult) {
                                startCapture()
                            }
                        }
                    } else {
                        RecognitionResultScreen(
                            image = resultSnapshot.image,
                            prediction = resultSnapshot.prediction,
                            productionResult = resultSnapshot.productionResult,
                            subjectResult = resultSnapshot.subjectResult,
                            subjectModelState = subjectModelState,
                            onPrepareSubjectModel = {
                                scope.launch {
                                    subjectModelState = SubjectModelState(SubjectModelStatus.DOWNLOADING)
                                    subjectModelState = subjectModelManager.prepareSubjectModel()
                                }
                            },
                            onGenerateSubject = {
                                val selected = resultSnapshot.image
                                val primary = resultSnapshot.productionResult.assessment.primary
                                val activeAttempt = activeRecognitionAttemptId
                                val activeSession = recognitionSessionId
                                if (primary != null && activeAttempt != null && activeSession != null &&
                                    resultSnapshot.subjectResult.status != SubjectStatus.READY &&
                                    resultSnapshot.subjectResult.status != SubjectStatus.PROCESSING) {
                                    scope.launch {
                                        subjectResult = FishSubjectResult(SubjectStatus.PROCESSING)
                                        subjectAttemptRunner.request(
                                            selected, primary.box, primary.confidence, activeSession, activeAttempt,
                                            requireNotNull(recognitionAttemptDeadline),
                                        ) { resolved, geometry ->
                                            if (activeRecognitionAttemptId == activeAttempt &&
                                                revealSessionStore.snapshot?.image?.imageId == selected.imageId
                                            ) {
                                                subjectResult = resolved
                                                dispatchOrchestratedStoreEvent("RESULT_SUBJECT_GEOMETRY") {
                                                    revealSessionStore.updateSubject(RecognitionRevealKey(activeSession, activeAttempt), resolved, geometry)
                                                }
                                            }
                                        }.await()
                                    }
                                }
                            },
                            onBack = { startCapture(preserveSession = true) },
                            onRetry = { startCapture(preserveSession = true) },
                            saving = catchSaving,
                            saveError = catchSaveError,
                            saveRequiresLogin = catchSaveRequiresLogin,
                            onLoginRequired = {
                                pendingRecognitionLoginReturn = true
                                nav.navigate("auth/login") { launchSingleTop = true }
                            },
                            availableSpecies = guideSpecies.ifEmpty { localGuideItems() },
                            speciesCoverUrlFor = fishKnowledgeRepository::resolveAssetUrl,
                            revealHandoff = revealHandoff,
                            recognitionEvidenceRecorder = recognitionEvidenceRecorder,
                            resultSnapshot = resultSnapshot,
                            initialResultHandoffEventSequence = resultSnapshot.handoffState.lastEventSequence,
                            initialResultHandoffEventTimestampMs = resultSnapshot.handoffState.lastEventTimestampMs,
                            onResultHandoffEvent = { event ->
                                val orchestrator = recognitionFullFlowOrchestrator
                                val gateForSubstage = when (event.substage) {
                                    com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage.PHOTO_SETTLE -> RecognitionGateId.PHOTO_SETTLE
                                    com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage.RESULT_SCENE_HANDOFF -> RecognitionGateId.HANDOFF_ACK
                                    com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage.RESULT_INFO_ARRIVAL -> RecognitionGateId.RESULT_INFO_ARRIVAL
                                    com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage.RESULT_SCENE_STABLE -> RecognitionGateId.RESULT_SCENE_STABLE
                                    com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage.NAME_STABLE -> RecognitionGateId.GLYPH_REVEAL_NAME_STABLE
                                }
                                orchestrator?.armGate(event.identity, gateForSubstage)
                                val receipt = orchestrator?.consumeResultHandoff(event.identity, event)
                                    ?: RecognitionResultHandoffReceipt(false, "ORCHESTRATOR_UNAVAILABLE")
                                if (receipt.accepted) {
                                    if (event.substage == com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage.RESULT_SCENE_HANDOFF) {
                                        orchestrator?.armGate(
                                            event.identity,
                                            RecognitionGateId.SCENE_OWNER_TRANSFER,
                                        )
                                        val payload = resultSnapshot.committedPayload
                                        val transferReceipt = RecognitionSceneOwnerTransferReceipt(
                                            receiptId = "scene-owner:${event.identity.attemptId}:${event.eventSequence}",
                                            recognitionSessionId = event.identity.sessionId,
                                            attemptId = event.identity.attemptId,
                                            photoId = event.identity.imageId,
                                            photoIdentityHash = event.identity.photoSha256.orEmpty(),
                                            snapshotId = payload.snapshotId,
                                            snapshotContentHash = payload.contentHash,
                                            handoffAckEventSequence = event.eventSequence,
                                            transferredAtUptimeMs = SystemClock.uptimeMillis(),
                                        )
                                        val storeTransferred = orchestrator?.transferResultSceneOwner(event.identity, transferReceipt) == true
                                        if (storeTransferred) {
                                            orchestrator?.satisfyGate(
                                                identity = event.identity,
                                                satisfaction = RecognitionGateSatisfaction(
                                                    gateId = RecognitionGateId.SCENE_OWNER_TRANSFER,
                                                    sourceEventId = transferReceipt.receiptId,
                                                    stageId = event.stage.name,
                                                    keyframeId = "KF22",
                                                    contentHash = transferReceipt.snapshotContentHash,
                                                    snapshotId = transferReceipt.snapshotId,
                                                    snapshotContentHash = transferReceipt.snapshotContentHash,
                                                    eventTimestampUptimeMs = transferReceipt.transferredAtUptimeMs,
                                                ),
                                            )
                                        } else {
                                            orchestrator?.failGate(
                                                event.identity,
                                                RecognitionGateId.SCENE_OWNER_TRANSFER,
                                                "SCENE_OWNER_TRANSFER_REJECTED",
                                            )
                                        }
                                    }
                                }
                                recognitionEvidenceRecorder.recordResultHandoff(event, receipt.accepted, receipt.rejectionReason)
                                recognitionEvidenceRecorder.recordStageTimeline(diagnosticPlaybackController.stageTimelineSnapshot())
                                receipt
                            },
                            onResultHostGeometryState = { ready, failureCode ->
                                if (!ready && failureCode != null) failOrchestratedGate(RecognitionGateId.RESULT_HOST_GEOMETRY, failureCode)
                            },
                            diagnosticPlaybackController = diagnosticPlaybackController,
                            diagnosticDisplayMode = diagnosticDisplayMode,
                            onDiagnosticDisplayModeChange = { diagnosticDisplayMode = it },
                            onDiagnosticReturnToProcessing = {
                                diagnosticReturnRevision++
                                nav.popBackStack()
                            },
                            revealAlreadyPlayed = revealHandoff?.let { handoff ->
                                revealSessionStore.hasPlayed(handoff.key)
                            } ?: true,
                            onClaimReveal = { key ->
                                dispatchOrchestratedStoreEvent("RESULT_PLAYBACK_CLAIM") {
                                    revealSessionStore.claimPlayback(key) || revealSessionStore.resumePlayback(key)
                                } == true
                            },
                            onPlaybackStart = { key -> dispatchOrchestratedStoreEvent("RESULT_PLAYBACK_START") {
                                revealSessionStore.startPlayback(key)
                            } == true },
                            onPlaybackProgress = { key, stage, progress -> dispatchOrchestratedStoreEvent("RESULT_PLAYBACK_PROGRESS") {
                                revealSessionStore.updatePlaybackProgress(key, stage, progress)
                            } == true },
                            onPlaybackInterrupted = { key -> dispatchOrchestratedStoreEvent("RESULT_PLAYBACK_INTERRUPTED") {
                                revealSessionStore.interruptPlayback(key)
                            } == true },
                            onRevealFinished = { key ->
                                dispatchOrchestratedStoreEvent("RESULT_GEOMETRY_RELEASE") {
                                    revealSessionStore.releaseAnimationGeometry(key, SystemClock.uptimeMillis())
                                }
                                RecognitionResultProductionEvidenceWriter.writeStableResult(
                                    context = activityContext,
                                    key = key,
                                    store = revealSessionStore,
                                    controller = diagnosticPlaybackController,
                                )
                            },
                            onSave = { draft, feedback, destination ->
                                val active = session
                                val selected = resultSnapshot.image
                                scope.launch {
                                        catchSaving = true
                                        catchSaveError = null
                                        catchSaveRequiresLogin = false
                                        val saveResult = runCatching {
                                            if (active == null) {
                                                guestCatchRepository.saveCatch(File(selected.filePath), draft)
                                            } else {
                                                val upload = catchRepository.uploadImage(active.accessToken, File(selected.filePath))
                                                catchRepository.saveCatch(active.accessToken, upload, draft)
                                            }
                                        }
                                        if (saveResult.isSuccess) {
                                            val createdRecord = saveResult.getOrThrow()
                                            recognitionEvidenceRecorder.recordSaveOutcome(
                                                stage = diagnosticPlaybackController.currentStage,
                                                savedRecordId = createdRecord.id,
                                            )
                                            val updatedInference = resultSnapshot.inferenceAsset?.let { asset ->
                                                runCatching { inferenceRecorder.attachFeedback(asset, feedback) }.getOrNull()
                                            }
                                            val effectiveRecord = localCatchOverlays.apply(createdRecord)
                                            val updatedCatches = listOf(effectiveRecord) + catchesState.catches.filterNot { it.id == effectiveRecord.id }
                                            val updatedStats = if (active == null) {
                                                guestCatchRepository.statistics(updatedCatches)
                                            } else {
                                                catchesState.statistics.copy(
                                                    totalCatches = catchesState.statistics.totalCatches + 1,
                                                    speciesCount = updatedCatches.map { it.speciesId.ifBlank { it.speciesName } }.distinct().size,
                                                    recentSpecies = effectiveRecord.speciesName,
                                                )
                                            }
                                            catchesState = CatchArchiveState(
                                                catches = updatedCatches,
                                                statistics = updatedStats,
                                                resolved = true,
                                                ownerKey = active?.userId ?: "guest:$guestId",
                                                loading = false,
                                            )
                                            catchReload++
                                            if (active != null) {
                                                scope.launch {
                                                    val privacy = runCatching { authRepository.getPrivacySettings(active.accessToken) }.getOrNull()
                                                    updatedInference?.let { updated ->
                                                        // Inference/training uploads are denied by default. The server
                                                        // consent value is read after the record is durably saved.
                                                        if (privacy?.enabled == true && feedback.correctedSpecies?.isNotBlank() == true) {
                                                            feedbackRepository.submitConsentCrop(updated)
                                                        }
                                                    }
                                                    val corrected = feedback.correctedSpecies?.isNotBlank() == true &&
                                                        !feedback.correctedSpecies.equals(feedback.predictedSpecies, ignoreCase = true)
                                                    if (corrected && privacy != null && promptFrequency.canPrompt(
                                                            nowMillis = System.currentTimeMillis(),
                                                            consentEnabled = privacy.enabled,
                                                            speciesCorrected = true,
                                                            fishRecordSaved = true,
                                                        )
                                                    ) correctionPromptVisible = true
                                                }
                                            }
                                            if (active == null && !sessionManager.guestRegistrationPromptShown()) {
                                                sessionManager.markGuestRegistrationPromptShown()
                                            }
                                            catchSaving = false
                                            navigatingFromResult = true
                                            if (destination == RecognitionSaveDestination.MEMORY) {
                                                nav.navigate("catch/${Uri.encode(createdRecord.id)}") {
                                                    popUpTo("home") { inclusive = false }
                                                    launchSingleTop = true
                                                }
                                            } else {
                                                nav.navigate("home") {
                                                    popUpTo("home") { inclusive = false }
                                                    launchSingleTop = true
                                                }
                                            }
                                            clearRecognitionSession()
                                        } else {
                                            val error = requireNotNull(saveResult.exceptionOrNull())
                                            recognitionEvidenceRecorder.recordSaveOutcome(
                                                stage = diagnosticPlaybackController.currentStage,
                                                errorType = error.javaClass.simpleName,
                                                errorMessage = error.message,
                                            )
                                            catchSaving = false
                                            if ((error as? ApiException)?.statusCode == 401) {
                                                catchSaveRequiresLogin = true
                                                catchSaveError = "登录已过期，请重新登录后继续保存。当前鱼获草稿仍保留。"
                                            } else {
                                                catchSaveRequiresLogin = false
                                                catchSaveError = "保存鱼获失败，请重试"
                                            }
                                        }
                                }
                            },
                        )
                    }
                }
                composable("guide") {
                    FishGuideHomeScreen(
                        species = guideSpecies.withSavedCatchState(catchesState.catches),
                        loading = guideLoading,
                        offlinePreview = guideOfflinePreview,
                        error = guideError,
                        resolveAssetUrl = fishKnowledgeRepository::resolveAssetUrl,
                        onBack = { nav.popBackStack() },
                        onRetry = { guideRetry++ },
                        onSpeciesClick = { fish -> nav.navigate("species/${Uri.encode(fish.id)}") },
                    )
                }
                composable("species/{key}", arguments = listOf(navArgument("key") { type = NavType.StringType })) { entry ->
                    val key = entry.arguments?.getString("key") ?: "grass_carp"
                    val fallback = guideSpecies
                        .withSavedCatchState(catchesState.catches)
                        .firstOrNull { it.id == key }
                    var detail by remember(key) { mutableStateOf<FishKnowledgeDetail?>(null) }
                    var detailLoading by remember(key) { mutableStateOf(true) }
                    var detailOfflinePreview by remember(key) { mutableStateOf(false) }
                    var detailError by remember(key) { mutableStateOf<String?>(null) }
                    var detailRetry by remember(key) { mutableIntStateOf(0) }
                    LaunchedEffect(key, detailRetry) {
                        detailLoading = true
                        detailError = null
                        runCatching { fishKnowledgeRepository.getDetail(key) }
                            .onSuccess { detail = it; detailOfflinePreview = false }
                            .onFailure { error ->
                                detailOfflinePreview = true
                                detailError = error.message ?: "鱼种详情暂不可用"
                            }
                        detailLoading = false
                    }
                    FishSpeciesDetailScreen(
                        detail = detail,
                        fallback = fallback,
                        savedCatches = catchesState.catches,
                        loading = detailLoading,
                        offlinePreview = detailOfflinePreview,
                        error = detailError,
                        resolveAssetUrl = fishKnowledgeRepository::resolveAssetUrl,
                        resolveCatchImageUrl = { path ->
                            if (path != null && File(path).exists()) "file://$path" else catchRepository.resolveUrl(path)
                        },
                        onRetry = { detailRetry++ },
                        onBack = { nav.popBackStack() },
                        onRecordCatch = { nav.navigate("identify") },
                        onOpenCatch = { catchId -> nav.navigate("catch/${Uri.encode(catchId)}") },
                        onOpenSpeciesCatches = { speciesId -> nav.navigate("my_catches?speciesId=${Uri.encode(speciesId)}") },
                    )
                }
                composable("my") {
                    val active = session
                    if (active == null) {
                        LaunchedEffect(Unit) { nav.navigate("auth/login") { popUpTo("my") { inclusive = true } } }
                    } else {
                        AccountMyScreen(
                            profile = active,
                            statistics = catchesState.statistics,
                            recordDays = catchesState.catches.map { it.capturedAt.ifBlank { it.createdAt }.take(10) }.filter(String::isNotBlank).distinct().size,
                            onEditProfile = { nav.navigate("edit_profile") },
                            onAccountSecurity = { nav.navigate("account_login") },
                            onAbout = { nav.navigate("about") },
                            onOpenFishGuide = { nav.navigate("guide") },
                            onOpenMyCatches = { nav.navigate("my_catches") },
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable("record_calendar") {
                    val active = session
                    RecordCalendarScreen(
                        catches = catchesState.catches,
                        resolveImageUrl = { path ->
                            if (path != null && File(path).exists()) "file://$path" else catchRepository.resolveUrl(path)
                        },
                        accessToken = active?.accessToken.orEmpty(),
                        onCatch = { catchId -> nav.navigate("catch/${Uri.encode(catchId)}") },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable("my_catches/day/{dayKey}", arguments = listOf(navArgument("dayKey") { type = NavType.StringType })) { entry ->
                    val dayKey = entry.arguments?.getString("dayKey").orEmpty()
                    val ids = nav.previousBackStackEntry?.savedStateHandle?.get<Array<String>>("my_catches_day_ids").orEmpty().toSet()
                    val dayCatches = catchesState.catches.filter { it.id in ids }
                    val active = session
                    MyCatchesDayDetailScreen(
                        dayKey = dayKey,
                        catches = dayCatches,
                        resolveImageUrl = { path ->
                            if (path != null && File(path).exists()) "file://$path" else catchRepository.resolveUrl(path)
                        },
                        accessToken = active?.accessToken.orEmpty(),
                        onCatch = { catchId -> nav.navigate("catch/${Uri.encode(catchId)}") },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable(
                    route = "my_catches?speciesId={speciesId}",
                    arguments = listOf(
                        navArgument("speciesId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { entry ->
                    val active = session
                    MyScreen(
                        catches = catchesState.catches,
                        loading = catchesState.loading,
                        error = catchesState.error,
                        initialSpeciesFilterId = entry.arguments?.getString("speciesId"),
                        resolveImageUrl = { path ->
                            if (path != null && File(path).exists()) "file://$path" else catchRepository.resolveUrl(path)
                        },
                        accessToken = active?.accessToken.orEmpty(),
                        onBack = { nav.popBackStack() },
                        onCatch = { catchId -> nav.navigate("catch/${Uri.encode(catchId)}") },
                        onRetry = { catchReload++ },
                        onCapture = { enterCapture(returnToHome = false) },
                        onDayDetail = { day ->
                            val dayKey = day.key
                            nav.currentBackStackEntry?.savedStateHandle?.set("my_catches_day_ids", day.catches.map { it.id }.toTypedArray())
                            nav.navigate("my_catches/day/${Uri.encode(dayKey)}")
                        },
                    )
                }
                composable("edit_profile") {
                    val active = session
                    if (active == null) {
                        LaunchedEffect(Unit) { nav.navigate("auth/login") { popUpTo("edit_profile") { inclusive = true } } }
                    } else {
                        EditProfileScreen(
                            profile = active,
                            authRepository = authRepository,
                            onProfileUpdated = ::applyProfile,
                            onAuthenticationExpired = ::logoutToHome,
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable("account_login") {
                    val active = session
                    if (active == null) {
                        LaunchedEffect(Unit) { nav.navigate("auth/login") { popUpTo("account_login") { inclusive = true } } }
                    } else {
                        AccountLoginScreen(
                            profile = active,
                            onChangePassword = { nav.navigate("change_password") },
                            onDataPrivacy = { nav.navigate("data_privacy") },
                            onLogout = ::logoutToHome,
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable("change_password") {
                    val active = session
                    if (active == null) {
                        LaunchedEffect(Unit) { nav.navigate("auth/login") { popUpTo("change_password") { inclusive = true } } }
                    } else {
                        ChangePasswordScreen(
                            authRepository = authRepository,
                            accessToken = active.accessToken,
                            onAuthenticationExpired = ::logoutToHome,
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable("data_privacy") {
                    val active = session
                    if (active == null) {
                        LaunchedEffect(Unit) { nav.navigate("auth/login") { popUpTo("data_privacy") { inclusive = true } } }
                    } else {
                        DataPrivacyScreen(
                            authRepository = authRepository,
                            accessToken = active.accessToken,
                            onAuthenticationExpired = ::logoutToHome,
                            onPrivacyPolicy = { nav.navigate("privacy_policy") },
                            onComingSoon = { kind ->
                                if ((kind == ComingSoonKind.EXPORT_DATA && !AccountPrivacyCapabilities.dataExportEnabled) ||
                                    (kind == ComingSoonKind.DELETE_ACCOUNT && !AccountPrivacyCapabilities.accountDeletionEnabled)
                                ) comingSoon = kind
                            },
                            onManualWithdrawal = {
                                val updated = promptFrequency.suppressAfterManualWithdrawal()
                                promptFrequency = updated
                                promptFrequencyStore.save(updated)
                            },
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable("about") {
                    AboutYujianScreen(
                        onUserAgreement = { nav.navigate("user_agreement") },
                        onPrivacyPolicy = { nav.navigate("privacy_policy") },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable("privacy_policy") {
                    LegalDocumentScreen(title = "隐私政策", isPrivacyPolicy = true, onBack = { nav.popBackStack() })
                }
                composable("user_agreement") {
                    LegalDocumentScreen(title = "用户协议", isPrivacyPolicy = false, onBack = { nav.popBackStack() })
                }
            }
            CaptureEntryButtonHandoff()
            if (guestRegistrationPromptVisible) {
                GuestRegistrationDialog(
                    onRegister = {
                        guestRegistrationPromptVisible = false
                        nav.navigate("auth/login") { launchSingleTop = true }
                    },
                    onLater = { guestRegistrationPromptVisible = false },
                )
            }
            comingSoon?.let { kind -> ComingSoonSheet(kind = kind, onDismiss = { comingSoon = null }) }
            if (correctionPromptVisible) {
                CorrectionConsentPromptSheet(
                    onEnable = {
                        correctionPromptVisible = false
                        scope.launch {
                            runCatching {
                                authRepository.setAiModelImprovementConsent(
                                    requireNotNull(session).accessToken,
                                    enabled = true,
                                    source = "species_correction_prompt",
                                )
                            }
                        }
                    },
                    onDismiss = {
                        correctionPromptVisible = false
                        val updated = promptFrequency.recordDismissal(System.currentTimeMillis())
                        promptFrequency = updated
                        promptFrequencyStore.save(updated)
                    },
                )
            }
        }
    }
}

private fun localGuideItems(): List<FishGuideItem> = DemoData.species.map { fish ->
    FishGuideItem(
        id = fish.key,
        nameCn = fish.name,
        aliases = fish.aliases.split("、").map(String::trim).filter(String::isNotBlank),
        category = fish.category,
        summary = fish.description,
        discovered = false,
        catches = 0,
    )
}

private fun mergeGuideItems(remote: List<FishGuideItem>): List<FishGuideItem> =
    remote.filter { it.catalogStatus == "ACTIVE" }.map { it.copy(discovered = false, catches = 0) }

private fun List<FishGuideItem>.withSavedCatchState(catches: List<RemoteCatch>): List<FishGuideItem> {
    return map { species ->
        val savedRecords = catches.filter { record ->
            if (record.id.isBlank()) false
            else if (record.speciesId.isNotBlank()) record.speciesId.trim().equals(species.id.trim(), ignoreCase = true)
            else record.speciesName.trim().equals(species.nameCn.trim(), ignoreCase = true)
        }
        species.copy(
            discovered = savedRecords.isNotEmpty(),
            catches = savedRecords.size,
        )
    }
}

private fun authErrorMessage(error: Throwable, fallback: String): String {
    val apiError = error as? ApiException
    return when {
        apiError?.statusCode == 401 -> "账号或密码错误"
        apiError?.statusCode == 409 -> "账号已存在"
        apiError?.statusCode == 400 || apiError?.statusCode == 422 -> "账号、密码或昵称格式不符合要求"
        apiError?.statusCode == 408 -> "网络响应超时，请检查网络后重试"
        apiError?.statusCode == 429 -> "请求过于频繁，请稍后重试"
        apiError != null && apiError.statusCode >= 500 -> "服务暂时不可用，请稍后重试"
        apiError != null -> "提交的信息暂时无法处理，请检查后重试"
        error.causes().any {
            it is java.net.UnknownHostException ||
                it is java.net.SocketTimeoutException ||
                it is java.net.ConnectException ||
                it is java.net.SocketException ||
                it is javax.net.ssl.SSLException
        } ->
            "网络连接失败，请检查网络后重试"
        else -> fallback
    }
}

private fun Throwable.causes(): Sequence<Throwable> = generateSequence(this) { current ->
    current.cause?.takeUnless { it === current }
}
