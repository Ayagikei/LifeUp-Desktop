@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)

package net.lifeupapp.app

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.PlatformRootForTest
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlin.coroutines.CoroutineContext

internal class TestScene(context: CoroutineContext, size: IntSize, density: Density = Density(1f)) {
    val roots = mutableSetOf<PlatformRootForTest>()
    private val frames = FrameRecomposer(context)
    val scene = CanvasLayersComposeScene(
        frameRecomposer = frames,
        density = density,
        size = size,
        platformContext = object : PlatformContext.Empty() {
            override val rootForTestListener = object : PlatformContext.RootForTestListener {
                override fun onRootForTestCreated(root: PlatformRootForTest) { roots.add(root) }
                override fun onRootForTestDisposed(root: PlatformRootForTest) { roots.remove(root) }
            }
        },
    )

    fun render(canvas: Canvas) {
        frames.performFrame(System.nanoTime())
        scene.measureAndLayout()
        scene.draw(canvas)
    }

    fun close() {
        scene.close()
        frames.close()
    }
}
