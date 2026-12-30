// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.edit
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.common.destinations.NoteEditorDestination
import com.ichi2.anki.noteeditor.getNoteEditorFragment
import com.ichi2.anki.noteeditor.presentation.ToolbarLayoutMode
import com.ichi2.anki.noteeditor.presentation.label
import com.ichi2.anki.noteeditor.toIntent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NoteEditorToolbarLayoutTest : RobolectricTest() {
    @Test
    fun `popup menu reads existing stack preference and applies scroll and hidden`() {
        getPreferences().edit {
            putBoolean("noteEditorShowToolbar", true)
            putBoolean("noteEditorScrollToolbar", false)
        }
        val activity = startEditor()
        val f = activity.getNoteEditorFragment()
        openChooser(activity)
        assertTrue(option(f, ToolbarLayoutMode.STACK).isSelected)
        option(f, ToolbarLayoutMode.SCROLL).performClick()
        assertFalse(f.menuPopup!!.popup.isShowing)
        assertTrue(getPreferences().getBoolean("noteEditorScrollToolbar", false))
        assertTrue(f.binding.editorToolbar.isVisible)

        openChooser(activity)
        assertTrue(option(f, ToolbarLayoutMode.SCROLL).isSelected)
        option(f, ToolbarLayoutMode.HIDDEN).performClick()
        assertFalse(f.menuPopup!!.popup.isShowing)
        assertFalse(getPreferences().getBoolean("noteEditorShowToolbar", true))
        assertFalse(f.binding.editorToolbar.isVisible)

        openChooser(activity)
        assertTrue(option(f, ToolbarLayoutMode.HIDDEN).isSelected)
        option(f, ToolbarLayoutMode.STACK).performClick()
        assertFalse(f.menuPopup!!.popup.isShowing)
        assertTrue(getPreferences().getBoolean("noteEditorShowToolbar", false))
        assertFalse(getPreferences().getBoolean("noteEditorScrollToolbar", true))
        assertTrue(f.binding.editorToolbar.isVisible)
    }

    @Test
    fun `popup survives recreation and updates the recreated toolbar`() {
        getPreferences().edit {
            putBoolean("noteEditorShowToolbar", true)
            putBoolean("noteEditorScrollToolbar", false)
        }
        val controller =
            startActivityControllerNormallyOpenCollectionWithIntent(
                NoteEditorActivity::class.java,
                NoteEditorDestination.AddNote().toIntent(targetContext),
            )
        advanceRobolectricLooper()
        openChooser(controller.get())
        assertTrue(option(controller.get().getNoteEditorFragment(), ToolbarLayoutMode.STACK).isSelected)

        controller.recreate()
        advanceRobolectricLooper()

        val f = controller.get().getNoteEditorFragment()
        assertTrue(option(f, ToolbarLayoutMode.STACK).isSelected)
        option(f, ToolbarLayoutMode.HIDDEN).performClick()
        assertFalse(f.menuPopup!!.popup.isShowing)
        assertFalse(f.binding.editorToolbar.isVisible)
    }

    private fun option(f: NoteEditorFragment, layout: ToolbarLayoutMode): View {
        val label = targetContext.getString(layout.label())
        val found = findByDesc(f.menuPopup!!.root, label)
        assertNotNull("Missing layout card $label", found)
        return found!!
    }

    private fun findByDesc(v: View, desc: String): View? {
        if (v.contentDescription == desc) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) findByDesc(v.getChildAt(i), desc)?.let { return it }
        }
        return null
    }

    private fun startEditor(): NoteEditorActivity =
        startActivityNormallyOpenCollectionWithIntent(
            NoteEditorActivity::class.java,
            NoteEditorDestination.AddNote().toIntent(targetContext),
        ).also { advanceRobolectricLooper() }

    private fun openChooser(activity: NoteEditorActivity) {
        val fragment = activity.getNoteEditorFragment()
        val menu = PopupMenu(activity, fragment.requireView()).menu
        activity.menuInflater.inflate(R.menu.note_editor, menu)
        assertTrue(fragment.onMenuItemSelected(menu.findItem(R.id.action_more)))
    }

    @Test
    fun `toolbar action_more button is not hijacked and opens NoteEditorMenuPopup`() {
        val activity = startEditor()
        val moreBtn = activity.findViewById<View>(R.id.action_more)
        assertNotNull(moreBtn)
        moreBtn.performClick()
        assertTrue(activity.getNoteEditorFragment().menuPopup?.popup?.isShowing == true)
    }
}
