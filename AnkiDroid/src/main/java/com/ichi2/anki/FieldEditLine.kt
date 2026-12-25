// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.*
import android.text.TextUtils
import android.util.*
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.annotation.DrawableRes
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.view.isVisible
import androidx.vectordrawable.graphics.drawable.VectorDrawableCompat
import com.ichi2.anki.common.utils.android.getDensityAdjustedValue
import com.ichi2.anki.common.utils.annotation.KotlinCleanup
import com.ichi2.anki.compat.setTooltipTextCompat
import com.ichi2.anki.databinding.ViewCardMultimediaEditlineBinding
import com.ichi2.anki.libanki.SOUND_RE
import com.ichi2.anki.libanki.SoundOrVideoTag
import com.ichi2.ui.AnimationUtil.collapseView
import com.ichi2.ui.AnimationUtil.expandView
import kotlinx.parcelize.Parcelize
import java.io.File
import java.util.Locale

@KotlinCleanup("replace _name with `field`")
class FieldEditLine : FrameLayout {
    val binding = ViewCardMultimediaEditlineBinding.inflate(LayoutInflater.from(context), this, true)
    private var _name: String? = null
    private var expansionState = ExpansionState.EXPANDED
    var enableAnimation = true

    constructor(context: Context) : super(context)
    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(context, attrs, defStyleAttr)

    init {
        binding.toggleSticky.setTooltipTextCompat(CollectionManager.TR.editingToggleSticky())
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            binding.editText.id = generateViewId()
            binding.toggleSticky.id = generateViewId()
            binding.mediaButton.id = generateViewId()
            binding.expandButton.id = generateViewId()
            binding.editText.nextFocusForwardId = binding.toggleSticky.id
            binding.toggleSticky.nextFocusForwardId = binding.mediaButton.id
            binding.mediaButton.nextFocusForwardId = binding.expandButton.id
            ConstraintSet().apply {
                clone(binding.constraintLayout)
                connect(binding.toggleSticky.id, ConstraintSet.END, binding.mediaButton.id, ConstraintSet.START)
                connect(binding.mediaButton.id, ConstraintSet.END, binding.expandButton.id, ConstraintSet.START)
                applyTo(binding.constraintLayout)
            }
        }
        setExpanderBackgroundImage()
        binding.expandButton.setOnClickListener { toggleExpansionState() }
        binding.label.setOnClickListener { expandAndFocus() }
        binding.editText.init()
        binding.label.setPaddingRelative(getDensityAdjustedValue(context, 3.4f).toInt(), 0, 0, 0)
    }

    private fun expandAndFocus() {
        if (expansionState == ExpansionState.COLLAPSED) toggleExpansionState() else binding.editText.isVisible = true
        binding.editText.requestFocus()
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.showSoftInput(binding.editText, 0)
    }

    private fun toggleExpansionState() {
        expansionState = if (expansionState == ExpansionState.EXPANDED) { collapseView(binding.editText, enableAnimation); ExpansionState.COLLAPSED } else { expandView(binding.editText, enableAnimation); ExpansionState.EXPANDED }
        setExpanderBackgroundImage()
    }

    private fun setExpanderBackgroundImage() {
        val id = if (expansionState == ExpansionState.COLLAPSED) R.drawable.ic_expand_more_black_24dp_xml else R.drawable.ic_expand_less_black_24dp
        binding.expandButton.background = getBackgroundImage(id)
    }

    private fun getBackgroundImage(@DrawableRes idRes: Int): Drawable? = VectorDrawableCompat.create(resources, idRes, context.theme)

    fun setActionModeCallbacks(callback: ActionMode.Callback?) {
        binding.editText.customSelectionActionModeCallback = callback
        binding.editText.customInsertionActionModeCallback = callback
    }

    fun setHintLocale(hintLocale: Locale?) { if (hintLocale != null) binding.editText.setHintLocale(hintLocale) }

    fun setContent(content: String?, replaceNewline: Boolean) {
        binding.editText.setContent(content, replaceNewline)
        val empty = content.isNullOrBlank()
        expansionState = if (empty) ExpansionState.COLLAPSED else ExpansionState.EXPANDED
        binding.editText.isVisible = !empty
        setExpanderBackgroundImage()
    }

    fun bindMediaPreview(mediaDir: File?, onPlayAudio: (SoundOrVideoTag) -> Unit) {
        val raw = binding.editText.text?.toString().orEmpty(); val box = binding.mediaPreview; box.removeAllViews()
        val sounds = SOUND_RE.findAll(raw).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
        val images = IMG_RE.findAll(raw).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
        if (sounds.isEmpty() && images.isEmpty()) { box.isVisible = false; if (expansionState == ExpansionState.EXPANDED) binding.editText.isVisible = true; return }
        val p = getDensityAdjustedValue(context, 8f).toInt(); val th = p * 6
        fun chip(lbl: String, @DrawableRes ic: Int, bmp: Bitmap?, fn: (() -> Unit)?) = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; setBackgroundResource(R.drawable.bg_editor_card); setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = p / 2 }
            val sz = if (bmp != null) th else p * 3
            addView(ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; if (bmp != null) setImageBitmap(bmp) else setImageResource(ic) }, LinearLayout.LayoutParams(sz, sz).apply { marginEnd = p })
            addView(TextView(context).apply { text = lbl; textSize = 14f; maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE }, LinearLayout.LayoutParams(0, -2, 1f))
            if (fn != null) setOnClickListener { fn() }
        }
        sounds.forEach { f -> box.addView(chip(f, R.drawable.round_play_arrow_24, null) { onPlayAudio(SoundOrVideoTag(f)) }) }
        images.forEach { f -> box.addView(chip(f, R.drawable.ic_image_not_supported, mediaDir?.let { decodeThumb(File(it, f), th) }, null)) }
        box.isVisible = true
        if (expansionState == ExpansionState.EXPANDED) binding.editText.isVisible = IMG_RE.replace(SOUND_RE.replace(raw, ""), "").replace(STRIP_WS_RE, "").isNotBlank()
    }

    fun setOrd(i: Int) { binding.editText.ord = i }

    var name: String?
        get() = _name
        set(name) { _name = name; binding.editText.contentDescription = name; binding.label.text = name }

    val lastViewInTabOrder: View get() = binding.expandButton

    override fun dispatchSaveInstanceState(container: SparseArray<Parcelable>) { dispatchFreezeSelfOnly(container) }
    override fun dispatchRestoreInstanceState(container: SparseArray<Parcelable>) { dispatchThawSelfOnly(container) }

    @Suppress("RedundantNullableReturnType")
    public override fun onSaveInstanceState(): Parcelable? =
        SavedState(super.onSaveInstanceState(), _name, binding.editText.text?.toString(), binding.editText.ord, expansionState, binding.editText.selectionStart, binding.editText.selectionEnd)

    public override fun onRestoreInstanceState(state: Parcelable) {
        if (state !is SavedState) { super.onRestoreInstanceState(state); return }
        super.onRestoreInstanceState(state.superState)
        name = state.name
        setContent(state.content, replaceNewline = false)
        val len = binding.editText.text?.length ?: 0
        if (state.selectionStart in 0..len && state.selectionEnd in 0..len) binding.editText.setSelection(state.selectionStart, state.selectionEnd)
        binding.editText.ord = state.ord
        if (expansionState != state.expansionState) toggleExpansionState()
        expansionState = state.expansionState
    }

    @Parcelize
    internal class SavedState(val state: Parcelable?, val name: String?, val content: String?, val ord: Int, val expansionState: ExpansionState, val selectionStart: Int, val selectionEnd: Int) : BaseSavedState(state)

    enum class ExpansionState { EXPANDED, COLLAPSED }

    companion object {
        private val IMG_RE = Regex("(?i)<img[^>]+src\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>")
        private val STRIP_WS_RE = Regex("(?i)<br\\s*/?>|&nbsp;")
        private fun decodeThumb(f: File, req: Int): Bitmap? = if (!f.isFile) null else kotlin.runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.absolutePath, o)
            var s = 1; while (o.outWidth / (s * 2) >= req && o.outHeight / (s * 2) >= req) s *= 2
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = s })
        }.getOrNull()
    }
}
