package com.valdevra.vas.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import com.valdevra.vas.concurrency.VasdkMutableState
import com.valdevra.vas.core.VasdkDisposable
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Specification contracts for VASDK UI animations: Tween, Spring physics, Decay, and Keyframes.
 */
sealed class VasdkAnimationSpec {
  data class TweenSpec(
    val durationMs: Long = 260L,
    val interpolator: Interpolator = DecelerateInterpolator(1.6f),
  ) : VasdkAnimationSpec()

  data class SpringSpec(
    val stiffness: Float = 260f,
    val dampingRatio: Float = 0.85f,
    val durationMs: Long = 450L,
  ) : VasdkAnimationSpec() {
    fun evaluate(fraction: Float): Float {
      val t = fraction.coerceIn(0f, 1f)
      if (t <= 0f) return 0f
      if (t >= 1f) return 1f
      val omega = sqrt(stiffness.coerceAtLeast(1f))
      val zeta = dampingRatio.coerceAtLeast(0.05f)
      val scaledT = t * (durationMs / 1000f) * 2.4f
      return if (zeta < 1f) {
        val omegaD = omega * sqrt(1f - zeta * zeta)
        val decay = exp(-zeta * omega * scaledT)
        (1f - decay * (cos(omegaD * scaledT) + (zeta / sqrt(1f - zeta * zeta)) * sin(omegaD * scaledT)))
      } else {
        val decay = exp(-omega * scaledT)
        (1f - decay * (1f + omega * scaledT))
      }
    }
  }

  data class DecaySpec(
    val initialVelocity: Float = 1f,
    val friction: Float = 4.5f,
    val durationMs: Long = 380L,
  ) : VasdkAnimationSpec() {
    fun evaluate(fraction: Float): Float {
      val t = fraction.coerceIn(0f, 1f)
      if (t <= 0f) return 0f
      if (t >= 1f) return 1f
      val f = friction.coerceAtLeast(0.1f)
      val norm = (1f - exp(-f * t)) / (1f - exp(-f))
      return norm.coerceIn(0f, 1f)
    }
  }

  data class KeyframeSpec(
    val durationMs: Long = 320L,
    val stops: List<Pair<Float, Float>>, // (fraction 0..1) -> normalized progress
  ) : VasdkAnimationSpec() {
    fun evaluate(fraction: Float): Float {
      val sorted = stops.sortedBy { it.first }
      if (sorted.isEmpty()) return fraction.coerceIn(0f, 1f)
      val t = fraction.coerceIn(0f, 1f)
      if (t <= sorted.first().first) return sorted.first().second
      if (t >= sorted.last().first) return sorted.last().second
      for (i in 0 until sorted.lastIndex) {
        val (t0, v0) = sorted[i]
        val (t1, v1) = sorted[i + 1]
        if (t in t0..t1) {
          val local = if (t1 > t0) (t - t0) / (t1 - t0) else 1f
          return v0 + (v1 - v0) * local
        }
      }
      return t
    }
  }
}

/**
 * Extended animation helpers supporting spring/decay/keyframe specs, color interpolation, and reduced-motion.
 */
object VasdkAnimationEngine {

  fun isReducedMotionPreferred(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
      return true
    }
    val scale = runCatching {
      Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    return scale <= 0f
  }

  fun animateFloat(
    from: Float,
    to: Float,
    spec: VasdkAnimationSpec,
    target: VasdkMutableState<Float>,
    reducedMotion: Boolean = false,
  ): VasdkDisposable {
    if (reducedMotion) {
      target.set(to)
      return VasdkDisposable {}
    }
    val durationMs = when (spec) {
      is VasdkAnimationSpec.TweenSpec -> spec.durationMs
      is VasdkAnimationSpec.SpringSpec -> spec.durationMs
      is VasdkAnimationSpec.DecaySpec -> spec.durationMs
      is VasdkAnimationSpec.KeyframeSpec -> spec.durationMs
    }
    val animator = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = durationMs.coerceAtLeast(1L)
      interpolator = if (spec is VasdkAnimationSpec.TweenSpec) spec.interpolator else null
      addUpdateListener { anim ->
        val f = anim.animatedValue as Float
        val progress = when (spec) {
          is VasdkAnimationSpec.TweenSpec -> f
          is VasdkAnimationSpec.SpringSpec -> spec.evaluate(f)
          is VasdkAnimationSpec.DecaySpec -> spec.evaluate(f)
          is VasdkAnimationSpec.KeyframeSpec -> spec.evaluate(f)
        }
        target.set(from + (to - from) * progress)
      }
      start()
    }
    return VasdkDisposable { animator.cancel() }
  }

  fun animateColor(
    fromColor: Int,
    toColor: Int,
    durationMs: Long = 240L,
    target: VasdkMutableState<Int>,
    reducedMotion: Boolean = false,
  ): VasdkDisposable {
    if (reducedMotion) {
      target.set(toColor)
      return VasdkDisposable {}
    }
    val evaluator = ArgbEvaluator()
    val animator = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = durationMs.coerceAtLeast(1L)
      addUpdateListener { anim ->
        val f = anim.animatedValue as Float
        target.set(evaluator.evaluate(f, fromColor, toColor) as Int)
      }
      start()
    }
    return VasdkDisposable { animator.cancel() }
  }
}
