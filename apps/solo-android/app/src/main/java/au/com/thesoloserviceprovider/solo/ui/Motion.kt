package au.com.thesoloserviceprovider.solo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Shared motion: one set of timings so screens, messages and buttons move the same way. */
object Motion {
  const val PAGE_MS = 280
  const val FADE_MS = 220
  val Ease = FastOutSlowInEasing
  fun <T> page() = tween<T>(PAGE_MS, easing = Ease)
  fun <T> fade() = tween<T>(FADE_MS, easing = Ease)
  fun <T> settle() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
}

/** A card or tile that sinks slightly while pressed and springs back, with the usual ripple. */
fun Modifier.pressable(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val scale by animateFloatAsState(if (pressed) 0.97f else 1f,
    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "press")
  this.graphicsLayer { scaleX = scale; scaleY = scale }
    .clickable(interactionSource = interaction, indication = LocalIndication.current, enabled = enabled, onClick = onClick)
}

/** Fades and lifts content in once, the first time it is shown, after [delayMs]. */
fun Modifier.riseIn(delayMs: Int = 0): Modifier = composed {
  val progress = remember { Animatable(0f) }
  val lift = with(LocalDensity.current) { 14.dp.toPx() }
  LaunchedEffect(Unit) { progress.animateTo(1f, tween(360, delayMillis = delayMs, easing = Motion.Ease)) }
  this.graphicsLayer { alpha = progress.value; translationY = (1f - progress.value) * lift }
}

/** How far the end of the list is below the bottom of the screen, in pixels (0 when it is in view). */
fun LazyListState.distanceToEnd(): Int {
  val info = layoutInfo
  val last = info.visibleItemsInfo.lastOrNull() ?: return 0
  if (last.index < info.totalItemsCount - 1) return Int.MAX_VALUE
  return (last.offset + last.size - (info.viewportEndOffset - info.afterContentPadding)).coerceAtLeast(0)
}

/**
 * Keeps the newest text in view while SOLO writes. It glides by the few lines that were added
 * instead of jumping to the top of the reply, and leaves the list alone if the user has
 * scrolled up to read something (unless [force], e.g. right after they send a message).
 */
suspend fun LazyListState.followEnd(lastIndex: Int, force: Boolean, readingRoom: Int) {
  val info = layoutInfo
  // Not laid out yet (e.g. a conversation was just opened): start at the end, without animation.
  if (info.totalItemsCount == 0) { if (force && lastIndex >= 0) scrollToItem(lastIndex); return }
  val distance = distanceToEnd()
  if (distance == 0) return
  if (!force && distance > readingRoom) return
  if (distance == Int.MAX_VALUE) {
    animateScrollToItem(info.totalItemsCount - 1)
    val rest = distanceToEnd()
    if (rest in 1 until Int.MAX_VALUE) animateScrollBy(rest.toFloat(), Motion.settle())
  } else animateScrollBy(distance.toFloat(), Motion.settle())
}
