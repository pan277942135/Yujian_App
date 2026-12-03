package com.yujian.ai.ui.waterlight.renderer

import android.app.Activity
import android.os.Bundle
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.ext.junit.rules.ActivityScenarioRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class TransparentGlTextureViewReleaseAndroidTest {
    @get:Rule
    val activityRule = ActivityScenarioRule(TransparentGlTextureViewTestActivity::class.java)

    @Test
    fun n20RendererDoesNotUseItsBufferAfterTheGlHostIsReleased() {
        val renderer = BufferLifetimeProbe()
        lateinit var view: TransparentGlTextureView<TestRenderFrame>

        activityRule.scenario.onActivity { activity ->
            view = TransparentGlTextureView(
                context = activity,
                threadName = "n20-release-test-gl",
                tag = "N20ReleaseTest",
                renderer = renderer,
            )
            activity.setContentView(view, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ))
            view.submit(TestRenderFrame(1))
        }

        assertTrue("TextureView did not enter a real GL draw", renderer.firstDraw.await(10, TimeUnit.SECONDS))
        view.release()
        assertTrue("GL host did not release renderer resources", renderer.releaseCompleted.await(5, TimeUnit.SECONDS))

        val drawCountAtRelease = renderer.drawCount.get()
        view.submit(TestRenderFrame(2))

        assertEquals("no queued frame may touch released renderer memory", drawCountAtRelease, renderer.drawCount.get())
        assertEquals("renderer must not draw after buffer release", 0, renderer.useAfterReleaseCount.get())
    }

    private data class TestRenderFrame(val sequence: Int)

    private class BufferLifetimeProbe : GlSceneRenderer<TestRenderFrame> {
        private val bufferReleased = AtomicBoolean(false)
        private val vertices = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val drawCount = AtomicInteger()
        val useAfterReleaseCount = AtomicInteger()
        val firstDraw = CountDownLatch(1)
        val releaseCompleted = CountDownLatch(1)

        override fun onSurfaceCreated() = Unit

        override fun onSurfaceChanged(width: Int, height: Int) = Unit

        override fun onDrawFrame(frame: TestRenderFrame): Boolean {
            if (bufferReleased.get()) {
                useAfterReleaseCount.incrementAndGet()
                return false
            }
            vertices.position(0)
            vertices.put(frame.sequence.toFloat())
            drawCount.incrementAndGet()
            firstDraw.countDown()
            return true
        }

        override fun releaseGl(contextCurrent: Boolean) {
            bufferReleased.set(true)
            releaseCompleted.countDown()
        }
    }
}

class TransparentGlTextureViewTestActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(FrameLayout(this))
    }
}
