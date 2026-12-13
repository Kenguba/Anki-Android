// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer.whiteboard

import android.view.View
import android.widget.FrameLayout
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.viewpager2.widget.ViewPager2
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.withCardTemplateEditor
import com.ichi2.utils.positiveButton
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.closeTo
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.not
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
class WhiteboardToolbarAnimationTest : RobolectricTest() {
    private fun setAnimationsDisabled(disabled: Boolean) {
        targetContext.sharedPrefs().edit {
            putBoolean(targetContext.getString(R.string.safe_display_key), disabled)
        }
    }

    @Test
    fun `hide and show invoke onToolbarVisibilityChanged and preserve member maxTranslation formula`() {
        setAnimationsDisabled(true)
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().also { saveControllerForCleanup(it) }.get()
        val container = FrameLayout(activity)
        activity.setContentView(container)

        val toolbar = WhiteboardToolbar(activity)
        val bottomMarginPx = 24
        toolbar.layoutParams = FrameLayout.LayoutParams(400, 120).apply {
            bottomMargin = bottomMarginPx
        }
        container.addView(toolbar)
        toolbar.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY),
        )
        toolbar.layout(0, 0, 400, 120)

        val events = mutableListOf<Boolean>()
        toolbar.onToolbarVisibilityChanged = { visible -> events += visible }

        toolbar.hide()
        ShadowLooper.idleMainLooper()
        val expectedMaxTrans = (120 + bottomMarginPx - (6.dp.toPx(activity) + 32.dp.toPx(activity))).toFloat()
        assertThat("hide() must notify onToolbarVisibilityChanged(false)", events, equalTo(listOf(false)))
        assertThat(
            "hide() must use member maxTranslation with margin and handle",
            toolbar.translationY.toDouble(),
            closeTo(expectedMaxTrans.toDouble(), 0.01),
        )

        toolbar.show()
        ShadowLooper.idleMainLooper()
        assertThat("show() must notify onToolbarVisibilityChanged(true)", events, equalTo(listOf(false, true)))
        assertThat("show() must reset translationY to 0f", toolbar.translationY.toDouble(), closeTo(0.0, 0.01))
    }

    @Test
    fun `cardTemplateEditor addNewTemplate smoothScrolls pager when animations are enabled`() {
        setAnimationsDisabled(false)
        withCardTemplateEditor(col.notetypes.basic) {
            val scrollStates = mutableListOf<Int>()
            mainBinding.cardTemplateEditorPager.registerOnPageChangeCallback(
                object : ViewPager2.OnPageChangeCallback() {
                    override fun onPageScrollStateChanged(state: Int) {
                        scrollStates += state
                    }
                },
            )
            assertThat(shadowOf(this).clickMenuItem(R.id.action_add), equalTo(true))
            advanceRobolectricLooper()
            clickAlertDialogButton { positiveButton }
            advanceRobolectricLooper()

            assertThat(mainBinding.cardTemplateEditorPager.currentItem, equalTo(1))
            assertThat(
                "addNewTemplate must pass animationEnabled() == true to ViewPager2.setCurrentItem",
                scrollStates,
                hasItem(ViewPager2.SCROLL_STATE_SETTLING),
            )
        }
    }

    @Test
    fun `cardTemplateEditor addNewTemplate skips smoothScroll when animations are disabled`() {
        setAnimationsDisabled(true)
        withCardTemplateEditor(col.notetypes.basic) {
            val scrollStates = mutableListOf<Int>()
            mainBinding.cardTemplateEditorPager.registerOnPageChangeCallback(
                object : ViewPager2.OnPageChangeCallback() {
                    override fun onPageScrollStateChanged(state: Int) {
                        scrollStates += state
                    }
                },
            )
            assertThat(shadowOf(this).clickMenuItem(R.id.action_add), equalTo(true))
            advanceRobolectricLooper()
            clickAlertDialogButton { positiveButton }
            advanceRobolectricLooper()

            assertThat(mainBinding.cardTemplateEditorPager.currentItem, equalTo(1))
            assertThat(
                "addNewTemplate must pass animationEnabled() == false to ViewPager2.setCurrentItem",
                scrollStates,
                not(hasItem(ViewPager2.SCROLL_STATE_SETTLING)),
            )
        }
    }
}
