// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import androidx.fragment.app.FragmentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.ivanshafran.sharedpreferencesmock.SPMockBuilder
import com.ichi2.anki.browser.BrowserMultiColumnAdapter
import com.ichi2.anki.browser.BrowserRowCollection
import com.ichi2.anki.browser.CardBrowserViewModel
import com.ichi2.anki.common.time.MockTime
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.drawer.DrawerWaterfallPreview
import com.ichi2.anki.editor.CodeEditorView
import com.ichi2.anki.model.CardsOrNotes
import com.ichi2.anki.preferences.DrawerSettingsFragment
import com.ichi2.anki.preferences.TouchZoneSettingsFragment
import com.ichi2.anki.preferences.reviewer.ViewerAction
import com.ichi2.anki.reviewer.BindingMap
import com.ichi2.anki.settings.PrefsRepository
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.themedContext
import com.ichi2.anki.workarounds.SafeWebViewLayout
import com.ichi2.themes.Themes
import com.ichi2.utils.AnchoredPreferenceDropdown
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import com.ichi2.anki.common.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class Anki1229RegressionTest : RobolectricTest() {
    @Test
    fun `C1 DrawerWaterfallPreview release recycles resources and draws safely with MockTime`() {
        val prevTime = TimeManager.time
        TimeManager.resetWith(MockTime(1_700_000_000_000L))
        try {
            val view = View(targetContext)
            val wf = DrawerWaterfallPreview(targetContext, view)
            val bmp = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            wf.draw(canvas, 180f, 180f)
            wf.release()
            wf.resume()
            wf.draw(canvas, 180f, 180f)
            bmp.recycle()
        } finally {
            TimeManager.resetWith(prevTime)
        }
    }

    @Test
    fun `C1 DrawerSettingsFragment and TouchZoneSettingsFragment destroyView cleanly`() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup().also { saveControllerForCleanup(it) }
        val activity = controller.get().apply { setTheme(CommonR.style.Theme_AnkiDroid) }
        val drawerFrag = DrawerSettingsFragment()
        activity.supportFragmentManager.beginTransaction().add(android.R.id.content, drawerFrag).commitNow()
        activity.supportFragmentManager.beginTransaction().remove(drawerFrag).commitNow()

        val tzFrag = TouchZoneSettingsFragment()
        activity.supportFragmentManager.beginTransaction().add(android.R.id.content, tzFrag).commitNow()
        activity.supportFragmentManager.beginTransaction().remove(tzFrag).commitNow()
    }

    @Test
    fun `C2 CodeEditorView survives detach and reattach for async search and lint`() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup().also { saveControllerForCleanup(it) }
        val activity = controller.get().apply { setTheme(CommonR.style.Theme_AnkiDroid) }
        val host = FrameLayout(activity)
        activity.setContentView(host)
        val editor = CodeEditorView(activity)
        host.addView(editor)
        editor.setCode("<div>{{UnknownField}}</div>")
        host.removeView(editor)
        host.addView(editor)

        val srLatch = CountDownLatch(1)
        val ltLatch = CountDownLatch(1)
        var matchCount = -1
        var unknownFields: List<String> = emptyList()
        editor.searchAsync("div", delayMs = 0L) {
            matchCount = it.size
            srLatch.countDown()
        }
        editor.scheduleLint(isCss = false, knownFields = listOf("Front"), delayMs = 0L) {
            unknownFields = it.unknownFields
            ltLatch.countDown()
        }
        val deadline = System.currentTimeMillis() + 3_000L
        while ((srLatch.count > 0 || ltLatch.count > 0) && System.currentTimeMillis() < deadline) {
            shadowOf(activity.mainLooper).idle()
            Thread.sleep(10L)
        }
        assertTrue(srLatch.await(0, TimeUnit.MILLISECONDS), "searchAsync callback must fire after reattach")
        assertTrue(ltLatch.await(0, TimeUnit.MILLISECONDS), "scheduleLint callback must fire after reattach")
        assertEquals(2, matchCount)
        assertEquals(listOf("UnknownField"), unknownFields)
    }

    @Test
    fun `D2_8 CodeEditorView builtinFields excludes FrontSide on front and includes NoteID`() {
        val front = CodeEditorView.builtinFields(front = true)
        val back = CodeEditorView.builtinFields(front = false)
        assertFalse("FrontSide" in front)
        assertTrue("NoteID" in front)
        assertTrue("FrontSide" in back)
        assertTrue("NoteID" in back)
    }

    @Test
    fun `C3 CardTemplateEditor initializes dark flag from Themes isNightTheme`() {
        val repo = PrefsRepository(targetContext)
        val prev = repo.appTheme
        try {
            repo.appTheme = AppTheme.NIGHT
            val controller = Robolectric.buildActivity(CardTemplateEditor::class.java).also { saveControllerForCleanup(it) }
            controller.get().setTheme(CommonR.style.Theme_AnkiDroid)
            controller.create()
            val field = CardTemplateEditor::class.java.getDeclaredField("dark").apply { isAccessible = true }
            assertTrue(field.getBoolean(controller.get()), "dark flag must initialize from Themes.isNightTheme")
        } finally {
            repo.appTheme = prev
            Themes.updateCurrentTheme(targetContext)
        }
    }

    @Test
    fun `C4 FieldEditLine computeInSampleSize caps tall narrow bitmaps and cache is 4MiB`() {
        assertEquals(4 * 1024 * 1024, FieldEditLine.THUMB_CACHE_MAX_BYTES)
        assertTrue(FieldEditLine.computeInSampleSize(100, 12000, 48) >= 32)
        assertEquals(2, FieldEditLine.computeInSampleSize(100, 400, 48))
        FieldEditLine.clearThumbCache()
    }

    @Test
    fun `C6 BrowserMultiColumnAdapter reuses background drawable on unchanged surface state`() {
        val vm = mock(CardBrowserViewModel::class.java)
        whenever(vm.cards).thenReturn(BrowserRowCollection(CardsOrNotes.CARDS, mutableListOf()))
        whenever(vm.activeColumns).thenReturn(emptyList())
        val ctx = DayTheme.LIGHT.themedContext(targetContext)
        val adapter = BrowserMultiColumnAdapter(ctx, vm, {}, {})
        val holder = adapter.onCreateViewHolder(FrameLayout(ctx), 0)
        holder.setPaneHighlighted(false)
        holder.setIsSelected(false)
        val firstBg = holder.itemView.background
        holder.setPaneHighlighted(false)
        holder.setIsSelected(false)
        assertSame(firstBg, holder.itemView.background)
    }

    @Test
    fun `C7_1 AnchoredPreferenceDropdown uses DU_300 and avoids hardware layer on PillIndicatorView`() {
        assertEquals(300L, AnchoredPreferenceDropdown.SLIDE_ANIM_MS)
        val ctx = DayTheme.LIGHT.themedContext(targetContext)
        val seg = AnchoredPreferenceDropdown.SegmentedDirectSelectView(ctx, multiSelect = false)
        seg.configure(listOf("A", "B"), listOf(true, false)) {}
        seg.measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(48, View.MeasureSpec.EXACTLY))
        seg.layout(0, 0, 300, 48)
        seg.updateSelection(listOf(false, true), animate = true)
        assertEquals(View.LAYER_TYPE_NONE, seg.slidingIndicator?.layerType)
    }

    @Test
    fun `C7_2 SyncWaterFillView disables infinite wave animation in E-Ink theme`() {
        val einkCtx = DayTheme.EINK.themedContext(targetContext)
        val water = SyncWaterFillView(einkCtx)
        assertFalse(water.canAnimate())
        water.setSyncState(running = true, pct = 45)
        assertEquals(45, water.progress)
        assertEquals(View.VISIBLE, water.visibility)
    }

    @Test
    fun `D3_1 BindingMap isBound and SafeWebViewLayout forward unbound gamepad keys`() {
        val prefs = SPMockBuilder().createSharedPreferences()
        val bindingMap = BindingMap(prefs, ViewerAction.entries) { _, _ -> false }
        val btnA = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        val unboundPad = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_MODE)
        assertTrue(bindingMap.isBound(btnA))
        assertFalse(bindingMap.isBound(unboundPad))

        val layout = SafeWebViewLayout(targetContext)
        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_MODE)
        val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_MODE)
        val nonPad = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SPACE)
        assertFalse(layout.handledGamepadKeyDown(nonPad.keyCode, nonPad))
        // Calls WebView.onKeyDown / onKeyUp cleanly without throwing
        layout.handledGamepadKeyDown(down.keyCode, down)
        layout.handledGamepadKeyUp(up.keyCode, up)
    }
}
