package com.yujian.ai.ui.recognition.reveal

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ui.waterlight.core.RecognitionGateDeadlineTracker
import com.yujian.ai.ui.waterlight.core.RecognitionGateId
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingCommitCoordinator
import com.yujian.ai.ui.waterlight.core.RecognitionSceneAnimationController
import com.yujian.ai.ui.waterlight.core.SceneMotionCoordinator
import java.util.concurrent.atomic.AtomicLong

/** Process-local owners for one recognition Attempt. A ViewModel retains this across Activity recreation. */
class RecognitionAttemptRuntime internal constructor(
    val key: RecognitionRevealKey,
    store: RecognitionRevealSessionStore,
    attemptStartedUptimeMs: Long,
) {
    val controller: RecognitionSceneAnimationController = SceneMotionCoordinator()
    val gateDeadlineTracker = RecognitionGateDeadlineTracker(key.recognitionAttemptId)
    val pathBindingCommitCoordinator = RecognitionPathBindingCommitCoordinator()
    val attemptDeadline = RecognitionAttemptDeadline(attemptStartedUptimeMs)
    val gateEventSequence = AtomicLong(0L)
    val activeGateGeometryVersionState = mutableStateOf<Long?>(null)
    val activeGateViewportIdentityState = mutableStateOf<String?>(null)
    val acceptedGateGeometryVersions = mutableMapOf<RecognitionGateId, Long>()
    val acceptedGateViewportIdentities = mutableMapOf<RecognitionGateId, String>()
    val gateFallbackRetryAttemptState = mutableStateOf<String?>(null)
    val orchestrator = RecognitionFullFlowOrchestrator(
        attemptKey = key,
        controller = controller,
        sessionStore = store,
        pathBindingCommitCoordinator = pathBindingCommitCoordinator,
        attemptDeadline = attemptDeadline,
    )
}

/** Stable Activity-scoped holder. It never reconstructs owners for an already-seen Attempt key. */
class RecognitionAttemptRuntimeViewModel : ViewModel() {
    val idleController = SceneMotionCoordinator()

    private val runtimes = linkedMapOf<RecognitionRevealKey, RecognitionAttemptRuntime>()

    @Synchronized
    fun runtimeFor(
        key: RecognitionRevealKey,
        store: RecognitionRevealSessionStore,
    ): RecognitionAttemptRuntime {
        runtimes[key]?.let { return it }
        val state = checkNotNull(store.snapshot?.takeIf { it.matches(key) }) {
            "ATTEMPT_RUNTIME_REQUIRES_CURRENT_SESSION_STORE_STATE:${key.recognitionAttemptId}"
        }
        val runtime = RecognitionAttemptRuntime(
            key = key,
            store = store,
            attemptStartedUptimeMs = state.attemptStartedUptimeMs,
        )
        runtimes[key] = runtime
        while (runtimes.size > MAX_RETAINED_ATTEMPTS) {
            val oldest = runtimes.keys.first()
            if (oldest == key) break
            runtimes.remove(oldest)
        }
        return runtime
    }

    @Synchronized
    fun retainedRuntimeCount(): Int = runtimes.size

    companion object {
        private const val MAX_RETAINED_ATTEMPTS = 5
    }
}
