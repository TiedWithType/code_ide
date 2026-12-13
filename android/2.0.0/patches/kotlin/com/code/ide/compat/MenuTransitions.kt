package com.code.ide.compat

import android.provider.Settings
import android.view.View
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.animation.AnimationSet
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import android.view.animation.TranslateAnimation
import android.widget.ViewAnimator

/** Przejścia między poziomami menu (przesunięcie + przenikanie), wyłączone przy wyłączonych animacjach. */
object MenuTransitions {
    // jak przejścia ekranów i okien (apply.py M7_MS, fast_out_slow_in); wychodzący poziom krócej
    private const val IN_MS = 250L
    private const val OUT_MS = 150L
    private const val SHIFT = 0.12f

    @JvmStatic
    fun show(animator: ViewAnimator?, child: Int) {
        if (animator == null || animator.displayedChild == child) return
        if (!animated(animator)) {
            animator.inAnimation = null
            animator.outAnimation = null
        } else {
            val dir = if (child > animator.displayedChild) 1f else -1f
            animator.inAnimation = build(dir * SHIFT, 0f, 0f, 1f, IN_MS, PathInterpolator(0.4f, 0f, 0.2f, 1f))
            animator.outAnimation = build(0f, -dir * SHIFT, 1f, 0f, OUT_MS, PathInterpolator(0.4f, 0f, 0.2f, 1f))
        }
        animator.displayedChild = child
    }

    private fun build(fromX: Float, toX: Float, fromA: Float, toA: Float, ms: Long, i: Interpolator): Animation =
        AnimationSet(true).apply {
            addAnimation(TranslateAnimation(Animation.RELATIVE_TO_SELF, fromX, Animation.RELATIVE_TO_SELF, toX,
                Animation.RELATIVE_TO_SELF, 0f, Animation.RELATIVE_TO_SELF, 0f))
            addAnimation(AlphaAnimation(fromA, toA))
            interpolator = i
            duration = ms
        }

    private fun animated(view: View): Boolean {
        if (!view.isShown || !view.isLaidOut) return false
        return try {
            val r = view.context.contentResolver
            Settings.Global.getFloat(r, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f &&
                Settings.Global.getFloat(r, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) > 0f
        } catch (t: Throwable) {
            true
        }
    }
}
