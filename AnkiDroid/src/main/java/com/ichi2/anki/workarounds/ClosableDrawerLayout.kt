// SPDX-License-Identifier: GPL-3.0-or-later

// ಠ_ಠ This is required to override a package-private method to block animations
@file:Suppress("PackageDirectoryMismatch")

package androidx.drawerlayout.widget

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import com.ichi2.anki.common.annotations.CoverageOptIn

@CoverageOptIn
class ClosableDrawerLayout : DrawerLayout {
    private var animationEnabled = true

    constructor(context: Context) : super(context)
    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)
    constructor(context: Context, attrs: AttributeSet?, defStyle: Int) : super(context, attrs, defStyle)

    fun setAnimationEnabled(useAnimation: Boolean) {
        animationEnabled = useAnimation
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val pw = MeasureSpec.getSize(widthMeasureSpec)
        val vp = paddingTop + paddingBottom
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val lp = c.layoutParams as? LayoutParams ?: continue
            if (c.visibility == GONE || lp.gravity == Gravity.NO_GRAVITY) continue
            val availW = (pw - lp.leftMargin - lp.rightMargin).coerceAtLeast(0)
            val w = if (lp.width == MATCH_PARENT) availW else lp.width.coerceAtMost(availW)
            if (w <= c.measuredWidth) continue
            val hs = getChildMeasureSpec(heightMeasureSpec, vp + lp.topMargin + lp.bottomMargin, lp.height)
            c.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), hs)
        }
    }

    // This is called internally (onTouchEvent outside the control will close it), so we need it here
    public override fun closeDrawers(peekingOnly: Boolean) {
        // TODO: This fails due to #7344 - tapping on the left side partially opens the menu and blocks the UI
        // permanently. I didn't work too hard on resolving this, but it didn't seem like a simple fix.

        // if (!mAnimationEnabled) {
        //     closeDrawer(GravityCompat.START, false);
        // }
        super.closeDrawers(peekingOnly)
    }
}
