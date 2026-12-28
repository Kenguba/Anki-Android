// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.*
import android.os.*
import android.text.*
import android.text.style.ReplacementSpan
import android.util.*
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.annotation.DrawableRes
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.view.isVisible
import androidx.vectordrawable.graphics.drawable.VectorDrawableCompat
import com.ichi2.anki.common.style.ShareStyleTokens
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
import java.util.concurrent.Executors

@KotlinCleanup("replace _name with `field`")
class FieldEditLine : FrameLayout {
    val binding = ViewCardMultimediaEditlineBinding.inflate(LayoutInflater.from(context), this, true)
    private var _name: String? = null
    private var expansionState = ExpansionState.EXPANDED
    private var mediaKey: String? = null
    private var lastRaw: String? = null
    private var hasBodyText = true
    private val hideSpans = ArrayList<HideTagSpan>(4)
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
                connect(binding.label.id, ConstraintSet.TOP, binding.expandButton.id, ConstraintSet.TOP); connect(binding.label.id, ConstraintSet.BOTTOM, binding.expandButton.id, ConstraintSet.BOTTOM)
                applyTo(binding.constraintLayout)
            }
        }
        setExpanderBackgroundImage()
        binding.expandButton.setOnClickListener { toggleExpansionState() }
        binding.label.setOnClickListener { expandAndFocus() }
        binding.editText.init()
        binding.editText.setOnFocusChangeListener { _, hasFocus -> syncMediaTagSpans(hasFocus) }
        binding.label.setPaddingRelative(0, 0, 0, 0)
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

    internal fun syncMediaTagSpans(focused: Boolean = binding.editText.hasFocus()) {
        val ed = binding.editText.text ?: return
        hideSpans.forEach(ed::removeSpan); hideSpans.clear()
        if (focused) return
        val raw = ed.toString()
        for (re in arrayOf(SOUND_RE, IMG_RE)) for (m in re.findAll(raw)) HideTagSpan().also { ed.setSpan(it, m.range.first, m.range.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE); hideSpans += it }
    }

    fun bindMediaPreview(mediaDir: File?, onPlayAudio: (SoundOrVideoTag) -> Unit) {
        val raw = binding.editText.text?.toString().orEmpty(); val box = binding.mediaPreview
        val sounds = SOUND_RE.findAll(raw).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
        val images = IMG_RE.findAll(raw).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
        if (sounds.isEmpty() && images.isEmpty()) { if (mediaKey != null) { box.removeAllViews(); mediaKey = null; lastRaw = null }; box.isVisible = false; syncMediaTagSpans(); if (expansionState == ExpansionState.EXPANDED) binding.editText.isVisible = true; return }
        val key = "${mediaDir?.path}|$sounds|$images"
        if (key != mediaKey) {
            mediaKey = key; box.removeAllViews()
            val p = getDensityAdjustedValue(context, 8f).toInt(); val th = p * 6; val bgC = ShareStyleTokens.clCard2(context); val txC = ShareStyleTokens.clTx(context)
            val sw = ShareStyleTokens.bd05Px(context); val sc = ShareStyleTokens.clLn(context); val lp = { LinearLayout.LayoutParams(-1, -2).apply { topMargin = p / 2 } }
            sounds.forEach { f -> box.addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(p, p, p, p); layoutParams = lp(); background = GradientDrawable().apply { cornerRadius = p * 1.25f; setColor(bgC); setStroke(sw, sc) }
                addView(ImageView(context).apply { setImageResource(R.drawable.round_play_arrow_24); imageTintList = ColorStateList.valueOf(txC) }, LinearLayout.LayoutParams(p * 3, p * 3).apply { marginEnd = p })
                addView(TextView(context).apply { text = f; textSize = 14f; maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE; setTextColor(txC) }, LinearLayout.LayoutParams(0, -2, 1f))
                setOnClickListener { onPlayAudio(SoundOrVideoTag(f)) }
            }) }
            if (images.isNotEmpty()) box.addView(LinearLayout(context).apply {
                layoutParams = lp()
                images.forEachIndexed { i, f ->
                    val iv = ImageView(context).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = f; setImageResource(R.drawable.ic_image_not_supported); setBackgroundColor(bgC); clipToOutline = true
                        outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, p.toFloat()) }
                    }
                    addView(iv, LinearLayout.LayoutParams(th, th).apply { if (i > 0) marginStart = p }); mediaDir?.let { loadThumb(iv, File(it, f), th) }
                }
            })
        }
        box.isVisible = true; syncMediaTagSpans()
        if (raw != lastRaw) { lastRaw = raw; hasBodyText = IMG_RE.replace(SOUND_RE.replace(raw, ""), "").replace(STRIP_WS_RE, "").isNotBlank() }
        if (expansionState == ExpansionState.EXPANDED) binding.editText.isVisible = hasBodyText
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

    private class HideTagSpan : ReplacementSpan() {
        override fun getSize(p: Paint, t: CharSequence?, s: Int, e: Int, fm: Paint.FontMetricsInt?) = 0
        override fun draw(c: Canvas, t: CharSequence?, s: Int, e: Int, x: Float, top: Int, y: Int, b: Int, p: Paint) {}
    }

    companion object {
        private val IMG_RE = Regex("(?i)<img[^>]+src\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>")
        private val STRIP_WS_RE = Regex("(?i)<br\\s*/?>|&nbsp;")
        internal const val THUMB_CACHE_MAX_BYTES = 4 * 1024 * 1024
        private val cache = object : LruCache<String, Bitmap>(THUMB_CACHE_MAX_BYTES) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
        }
        fun clearThumbCache() = cache.evictAll()
        internal fun computeInSampleSize(outW: Int, outH: Int, req: Int): Int {
            var s = 1
            if (req <= 0) return s
            while ((outW / (s * 2) >= req && outH / (s * 2) >= req) || maxOf(outW, outH) / (s * 2) >= req * 4) s *= 2
            return s
        }
        private val io = Executors.newSingleThreadExecutor()
        private fun loadThumb(iv: ImageView, f: File, req: Int) {
            val k = "${f.absolutePath}#$req"; cache.get(k)?.let { iv.setImageBitmap(it); return }; iv.tag = k
            io.execute { decodeThumb(f, req)?.let { b -> cache.put(k, b); iv.post { if (iv.tag == k) iv.setImageBitmap(b) } } }
        }
        private fun decodeThumb(f: File, req: Int): Bitmap? = if (!f.isFile) null else kotlin.runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.absolutePath, o)
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = computeInSampleSize(o.outWidth, o.outHeight, req) })
        }.getOrNull()
    }
}
