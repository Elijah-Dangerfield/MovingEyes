package com.dangerfield.movingeyes

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.dangerfield.movingeyes.libraries.eyes.EyeStyles
import com.dangerfield.movingeyes.libraries.eyes.Moods
import com.dangerfield.movingeyes.libraries.eyes.SceneDirector
import com.dangerfield.movingeyes.libraries.render.EyeCanvas
import com.dangerfield.movingeyes.libraries.render.EyeSceneState
import com.dangerfield.movingeyes.libraries.render.RenderedEye
import com.dangerfield.movingeyes.libraries.ui.PreviewContent
import kotlinx.coroutines.delay
import org.jetbrains.compose.ui.tooling.preview.Preview

private const val FirstLookMillis = 160L
private const val GlanceMillis = 320L
private const val FadeOutMillis = 220

@Composable
internal fun SplashOverlay(onComplete: () -> Unit) {
    val eyeWidth = with(LocalDensity.current) { 136.dp.toPx() }
    val scene = remember(eyeWidth) {
        val gaze = SceneDirector(Moods.FreeDefault)
        val eye = RenderedEye(
            style = EyeStyles.HumanBasic,
            centerX = 0.5f,
            centerY = 0.5f,
            sizePx = eyeWidth,
            sceneDirector = gaze,
        )
        EyeSceneState(eyes = listOf(eye), gaze = gaze)
    }
    val opacity = remember { Animatable(1f) }

    LaunchedEffect(scene) {
        delay(FirstLookMillis)
        scene.gaze.look(direction = -1f, intensity = 0.6f)
        delay(GlanceMillis)
        scene.gaze.look(direction = 1f, intensity = 0.8f)
        delay(GlanceMillis)
        opacity.animateTo(0f, tween(FadeOutMillis))
        onComplete()
    }

    EyeCanvas(
        state = scene,
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = opacity.value },
    )
}

@Preview
@Composable
private fun PreviewSplashOverlay() {
    PreviewContent {
        SplashOverlay(onComplete = {})
    }
}
