package io.github.amandhakar.sonique.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

/** The design system's motion values, used by every screen. Android's "remove animations" setting applies to all. */
object Motion {
    const val SHORT = 150
    const val MEDIUM = 250
    const val LONG = 350
    val Enter = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val Exit = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** Press, like, chip. */
    fun <T> fast() = spring<T>(dampingRatio = 0.6f, stiffness = 800f)

    /** Sheets, cards, panels. */
    fun <T> default() = spring<T>(dampingRatio = 0.8f, stiffness = 380f)

    /** Full screens and shared elements. */
    fun <T> slow() = spring<T>(dampingRatio = 0.8f, stiffness = 200f)

    /** Switching tabs: fade out, then fade in. No slide. */
    fun tabs(): ContentTransform = fadeIn(tween(MEDIUM, delayMillis = 100)) togetherWith fadeOut(tween(100))

    /** Opening a screen: it slides in a quarter width and fades. */
    fun open(): ContentTransform =
        (slideInHorizontally(tween(LONG, easing = Enter)) { it / 4 } + fadeIn(tween(LONG, easing = Enter))) togetherWith
            fadeOut(tween(SHORT))

    /** Back: the reverse. */
    fun back(): ContentTransform =
        fadeIn(tween(MEDIUM)) togetherWith
            (slideOutHorizontally(tween(MEDIUM, easing = Exit)) { it / 4 } + fadeOut(tween(MEDIUM, easing = Exit)))
}
