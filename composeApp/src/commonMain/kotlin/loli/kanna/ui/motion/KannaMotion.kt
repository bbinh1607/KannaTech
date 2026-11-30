package loli.kanna.ui.motion

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/** Parent may provide false for reduced motion. Compose also honors Android animator scale. */
val LocalMotionEnabled = staticCompositionLocalOf { true }

/** Springs settle and stop; no per-card infinite transitions. */
@Composable
fun animatedHabitProgress(target: Float): State<Float> = animateFloatAsState(
    targetValue = target.coerceIn(0f, 1f),
    animationSpec = if (LocalMotionEnabled.current) spring(dampingRatio = 0.9f, stiffness = 380f) else snap(),
    label = "habitProgress",
)

/** One reveal per screen content lifetime, never restarted by a progress update. */
@Composable
fun HabitReveal(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val enabled = LocalMotionEnabled.current
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val fraction by animateFloatAsState(if (revealed || !enabled) 1f else 0f,
        animationSpec = if (enabled) tween(220, easing = FastOutSlowInEasing) else snap(), label = "screenReveal")
    Box(modifier.graphicsLayer {
        alpha = fraction
        translationY = (1f - fraction) * 12f * density
    }) { content() }
}

/** Slides value changes in the direction they move. The caller still supplies the final value. */
@Composable
fun <T> HabitValueTransition(value: T, movingUp: (T, T) -> Boolean, content: @Composable (T) -> Unit) {
    if (!LocalMotionEnabled.current) {
        content(value)
        return
    }
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            val up = movingUp(initialState, targetState)
            val direction = if (up) 1 else -1
            (fadeIn(tween(180)) + slideInVertically(tween(220)) { it * direction / 3 })
                .togetherWith(fadeOut(tween(110)) + slideOutVertically(tween(160)) { -it * direction / 3 })
        },
        label = "habitValue",
        content = { content(it) },
    )
}

/** Runs only when an already-visible item transitions from incomplete to complete. */
@Composable
fun HabitCompletionBurst(completed: Boolean, color: Color, modifier: Modifier = Modifier) {
    val enabled = LocalMotionEnabled.current
    var previous by remember { mutableStateOf(completed) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(completed, enabled) {
        val celebrate = enabled && completed && !previous
        previous = completed
        progress.snapTo(if (celebrate) 0f else 1f)
        if (celebrate) progress.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
    }
    if (enabled) Canvas(modifier.size(44.dp)) {
        val step = progress.value
        if (step >= 1f) return@Canvas
        repeat(8) { index ->
            val angle = index * PI / 4
            val distance = size.minDimension * (0.22f + 0.25f * step)
            drawCircle(
                color.copy(alpha = 0.75f * (1f - step)),
                radius = 2.dp.toPx() * (1f - step / 2f),
                center = center + Offset((cos(angle) * distance).toFloat(), (sin(angle) * distance).toFloat()),
            )
        }
    }
}
