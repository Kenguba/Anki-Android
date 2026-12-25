// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.editor

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.*
import android.text.style.*
import android.util.AttributeSet
import android.util.TypedValue
import android.view.*
import android.view.ViewGroup.LayoutParams.MATCH_PARENT as MP
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT as WC
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import kotlin.math.*

class CodeEditorView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
  enum class SyntaxMode { HTML, CSS }

  data class LintResult(val unclosedDivCount: Int, val extraClosingDivCount: Int, val unknownFields: List<String>) {
    val hasIssues get() = unclosedDivCount > 0 || extraClosingDivCount > 0 || unknownFields.isNotEmpty()
  }

  private data class Snap(val text: String, val sel: Int)

  private val vScroll = ScrollView(context).apply { isFillViewport = true }
  private val gutter = TextView(context)
  private val hScroll = HorizontalScrollView(context).apply { isFillViewport = true }
  val editText = EditText(context)

  private var mode = SyntaxMode.HTML
  private var dark = false
  private var readOnly = false
  var autocompleteEnabled = true
  var fieldSuggestionsProvider: () -> List<String> = { emptyList() }
  var onTextModified: ((String) -> Unit)? = null
  var onHistoryChanged: (() -> Unit)? = null

  private val undoStack = ArrayDeque<Snap>()
  private val redoStack = ArrayDeque<Snap>()
  private var lastSnap = Snap("", 0)
  private var suppress = false
  private var hlPending = false
  private var popup: PopupWindow? = null
  private var popupList: ListView? = null
  private var popupItems: List<String> = emptyList()
  private var triggerStart = -1

  private val Int.dp get() = (this * resources.displayMetrics.density).toInt()
  private fun c(d: Int, l: Int) = if (dark) d else l

  init {
    val p = 8.dp
    listOf(gutter, editText).forEach {
      it.typeface = Typeface.MONOSPACE; it.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); it.setLineSpacing(0f, 1.25f)
    }
    gutter.apply { gravity = Gravity.END or Gravity.TOP; setPadding(p, p, p, p); minWidth = 40.dp; text = "1" }
    editText.apply {
      background = null; gravity = Gravity.TOP or Gravity.START; setPadding(p, p, 12.dp, p); setHorizontallyScrolling(true); minLines = 12
      inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }
    hScroll.addView(editText, LayoutParams(WC, MP))
    val row = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      addView(gutter, LinearLayout.LayoutParams(WC, MP))
      addView(hScroll, LinearLayout.LayoutParams(0, MP, 1f))
    }
    vScroll.addView(row, LayoutParams(MP, WC)); addView(vScroll, LayoutParams(MP, MP))

    editText.doAfterTextChanged { s ->
      if (suppress || s == null) return@doAfterTextChanged
      val cur = s.toString()
      if (cur != lastSnap.text) {
        if (undoStack.size >= 100) undoStack.removeFirst()
        undoStack.addLast(lastSnap); redoStack.clear()
        lastSnap = Snap(cur, editText.selectionStart.coerceIn(0, cur.length)); onHistoryChanged?.invoke()
      }
      updateGutter(cur); if (!hlPending) { hlPending = true; postDelayed({ hlPending = false; applySyntaxHighlight() }, 40L) }
      onTextModified?.invoke(cur); updateAutocompletePopup(cur)
    }
    applyTheme()
  }

  fun setCode(text: String, cursor: Int = 0, resetHistory: Boolean = true) {
    dismissPopup(); suppress = true; editText.setText(text)
    val pos = cursor.coerceIn(0, text.length); editText.setSelection(pos); suppress = false
    if (resetHistory) { undoStack.clear(); redoStack.clear() }
    lastSnap = Snap(text, pos); updateGutter(text); applySyntaxHighlight(); onHistoryChanged?.invoke()
  }

  fun getCode() = editText.text?.toString().orEmpty()
  fun setSyntaxMode(m: SyntaxMode) { if (mode != m) { mode = m; if (m == SyntaxMode.CSS) dismissPopup(); applySyntaxHighlight() } }
  fun setDarkTheme(isDark: Boolean) { dark = isDark; applyTheme(); applySyntaxHighlight() }
  fun setWordWrap(wrap: Boolean) {
    editText.setHorizontallyScrolling(!wrap); editText.layoutParams = LayoutParams(if (wrap) MP else WC, MP); editText.requestLayout()
  }
  fun setReadOnly(ro: Boolean) {
    readOnly = ro; editText.isFocusable = !ro; editText.isFocusableInTouchMode = !ro; editText.isCursorVisible = !ro; if (ro) dismissPopup()
  }

  val canUndo get() = undoStack.isNotEmpty()
  val canRedo get() = redoStack.isNotEmpty()
  fun undo() = undoStack.removeLastOrNull()?.also { redoStack.addLast(lastSnap); applySnap(it) } != null
  fun redo() = redoStack.removeLastOrNull()?.also { undoStack.addLast(lastSnap); applySnap(it) } != null

  private fun applySnap(s: Snap) {
    dismissPopup(); suppress = true; editText.setText(s.text); editText.setSelection(s.sel.coerceIn(0, s.text.length))
    suppress = false; lastSnap = s; updateGutter(s.text); applySyntaxHighlight(); onTextModified?.invoke(s.text); onHistoryChanged?.invoke()
  }

  fun findMatches(q: String): List<IntRange> {
    val ed = editText.text ?: return emptyList()
    ed.getSpans(0, ed.length, BackgroundColorSpan::class.java).forEach { ed.removeSpan(it) }
    if (q.isEmpty()) return emptyList()
    val text = ed.toString(); val out = mutableListOf<IntRange>(); val bg = c(0x66553300, 0x80FFE58F.toInt())
    var i = text.indexOf(q, ignoreCase = true)
    while (i >= 0) {
      val e = i + q.length; out += i until e; ed.setSpan(BackgroundColorSpan(bg), i, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
      i = text.indexOf(q, e, ignoreCase = true)
    }
    return out
  }

  fun jumpToRange(r: IntRange) {
    val len = editText.length(); val st = r.first.coerceIn(0, len); val en = (r.last + 1).coerceIn(st, len)
    editText.requestFocus(); editText.setSelection(st, en); scrollToOffset(st)
  }

  fun gotoLine(lineOneBased: Int) {
    val t = getCode(); val target = max(1, lineOneBased); var ln = 1; var off = 0
    for (i in t.indices) { if (ln >= target) break; if (t[i] == '\n') { ln++; off = i + 1 } }
    editText.requestFocus(); editText.setSelection(off.coerceIn(0, t.length)); scrollToOffset(off)
  }

  private fun scrollToOffset(off: Int) {
    val ly = editText.layout ?: return
    val y = max(0, ly.getLineTop(ly.getLineForOffset(off.coerceIn(0, editText.length()))) - 24.dp)
    vScroll.post { vScroll.smoothScrollTo(0, y) }
  }

  private fun applyTheme() {
    setBackgroundColor(c(0xFF121212.toInt(), 0xFFFFFFFF.toInt()))
    gutter.setBackgroundColor(c(0xFF1A1A1A.toInt(), 0xFFF5F6F8.toInt()))
    gutter.setTextColor(c(0xFF6E7681.toInt(), 0xFF8C959F.toInt()))
    editText.setTextColor(c(0xFFE6EDF3.toInt(), 0xFF1F2328.toInt()))
  }

  private fun updateGutter(text: String) { gutter.text = (1..max(1, text.count { it == '\n' } + 1)).joinToString("\n") }

  private fun applySyntaxHighlight() {
    val ed = editText.text ?: return
    ed.getSpans(0, ed.length, ForegroundColorSpan::class.java).forEach { ed.removeSpan(it) }
    val text = ed.toString(); if (text.isEmpty()) return
    val cTag = c(0xFF569CD6.toInt(), 0xFF116329.toInt()); val cAtr = c(0xFF9CDCFE.toInt(), 0xFF0550AE.toInt())
    val cStr = c(0xFFCE9178.toInt(), 0xFF0A3069.toInt()); val cFld = c(0xFF4EC9B0.toInt(), 0xFF15803D.toInt())
    val cCom = c(0xFF6A9955.toInt(), 0xFF6E7781.toInt())
    val rules = if (mode == SyntaxMode.HTML) listOf(HTML_TAG to cTag, HTML_ATTR to cAtr, STR to cStr, FIELD to cFld, HTML_COM to cCom)
    else listOf(CSS_PROP to cAtr, CSS_COL to cStr, CSS_SEL to cTag, CSS_COM to cCom)
    for ((re, col) in rules) re.findAll(text).forEach {
      ed.setSpan(ForegroundColorSpan(col), it.range.first, it.range.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
  }

  internal fun updateAutocompletePopup(text: String) {
    if (!autocompleteEnabled || readOnly || mode == SyntaxMode.CSS) { dismissPopup(); return }
    val cur = editText.selectionStart.coerceIn(0, text.length)
    val open = text.lastIndexOf("{{", max(0, cur - 1))
    if (open < 0 || open + 2 > cur) { dismissPopup(); return }
    val between = text.substring(open + 2, cur)
    if ("}}" in between || '\n' in between) { dismissPopup(); return }
    val q = between.trim()
    val matches = fieldSuggestionsProvider().distinct().filter { q.isEmpty() || it.contains(q, true) }
    if (matches.isEmpty()) { dismissPopup(); return }
    triggerStart = open; popupItems = matches; showOrUpdatePopup(matches)
  }

  private fun showOrUpdatePopup(items: List<String>) {
    val lv = popupList ?: ListView(context).apply {
      dividerHeight = 1; setOnItemClickListener { _, _, pos, _ -> popupItems.getOrNull(pos)?.let { insertFieldCompletion(it) } }; popupList = this
    }
    val fg = c(0xFFE6EDF3.toInt(), 0xFF1F2328.toInt())
    lv.adapter = object : ArrayAdapter<String>(context, android.R.layout.simple_list_item_1, items) {
      override fun getView(pos: Int, cv: View?, parent: ViewGroup) = ((cv as? TextView) ?: TextView(context).apply {
        typeface = Typeface.MONOSPACE; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setPadding(12.dp, 8.dp, 12.dp, 8.dp)
      }).apply { text = "{{${items[pos]}}}"; setTextColor(fg) }
    }
    lv.background = GradientDrawable().apply {
      setColor(c(0xFF1E1E1E.toInt(), 0xFFFFFFFF.toInt())); cornerRadius = 6.dp.toFloat(); setStroke(1.dp, c(0xFF333333.toInt(), 0xFFD0D7DE.toInt()))
    }
    val pwW = 220.dp; val pwH = min(200.dp, items.size * 38.dp + 8.dp)
    val pw = popup ?: PopupWindow(lv, pwW, pwH, false).apply {
      elevation = 6.dp.toFloat(); isOutsideTouchable = true; inputMethodMode = PopupWindow.INPUT_METHOD_NEEDED; popup = this
    }
    val (x, y) = computeSmartPopupPosition(pwW, pwH)
    if (!pw.isShowing) { if (editText.windowToken != null) { pw.width = pwW; pw.height = pwH; pw.showAtLocation(editText, Gravity.NO_GRAVITY, x, y) } }
    else pw.update(x, y, pwW, pwH)
  }

  internal fun computeSmartPopupPosition(pwW: Int, pwH: Int): Pair<Int, Int> {
    val loc = IntArray(2); editText.getLocationOnScreen(loc)
    val ly = editText.layout; val cur = editText.selectionStart.coerceIn(0, editText.length()); val ln = ly?.getLineForOffset(cur) ?: 0
    val cx = loc[0] + editText.paddingLeft + (ly?.getPrimaryHorizontal(cur)?.toInt() ?: 0) - hScroll.scrollX
    val lTop = loc[1] + editText.paddingTop + (ly?.getLineTop(ln) ?: 0) - vScroll.scrollY
    val lBot = loc[1] + editText.paddingTop + (ly?.getLineBottom(ln) ?: 24.dp) - vScroll.scrollY
    val dm = resources.displayMetrics; val m = 6.dp
    val x = min(cx, dm.widthPixels - pwW - m).coerceAtLeast(m); val below = lBot + 4.dp
    return x to if (below + pwH <= dm.heightPixels - 64.dp) below else (lTop - pwH - 4.dp).coerceAtLeast(m)
  }

  internal fun insertFieldCompletion(field: String) {
    val ed = editText.text ?: return; val cur = editText.selectionStart.coerceIn(0, ed.length)
    val st = triggerStart.coerceIn(0, cur); val rep = "{{$field}}"
    ed.replace(st, cur, rep); editText.setSelection((st + rep.length).coerceIn(0, ed.length)); dismissPopup()
  }

  fun isAutocompleteShowing() = popup?.isShowing == true
  fun dismissPopup() { popup?.dismiss(); triggerStart = -1 }
  override fun onDetachedFromWindow() { dismissPopup(); super.onDetachedFromWindow() }

  companion object {
    private val HTML_TAG = Regex("</?[a-zA-Z][a-zA-Z0-9-]*|/?>")
    private val HTML_ATTR = Regex("\\b[a-zA-Z_:][-a-zA-Z0-9_:.]*(?=\\s*=)")
    private val STR = Regex("\"[^\"]*\"|'[^']*'")
    private val FIELD = Regex("\\{\\{[^\\}]+\\}\\}")
    private val HTML_COM = Regex("<!--[\\s\\S]*?-->")
    private val CSS_SEL = Regex("(?m)^\\s*[.#a-zA-Z_][^{};\\n]*(?=\\s*\\{)")
    private val CSS_PROP = Regex("(?m)\\b[a-zA-Z-]+(?=\\s*:)")
    private val CSS_COL = Regex("#[0-9a-fA-F]{3,8}\\b")
    private val CSS_COM = Regex("/\\*[\\s\\S]*?\\*/")
    private val DIV_O = Regex("<div\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val DIV_C = Regex("</div\\s*>", RegexOption.IGNORE_CASE)
    private val BUILTIN = setOf("FrontSide", "Tags", "Type", "Deck", "Subdeck", "Card", "CardFlag", "CardID", "NoteID")

    fun checkTemplateIssues(text: String, isCss: Boolean, knownFields: Collection<String>): LintResult {
      if (isCss || text.isBlank()) return LintResult(0, 0, emptyList())
      var depth = 0; var extra = 0
      (DIV_O.findAll(text).map { it.range.first to 1 } + DIV_C.findAll(text).map { it.range.first to -1 })
        .sortedBy { it.first }.forEach { (_, d) -> if (d > 0) depth++ else if (depth > 0) depth-- else extra++ }
      val known = knownFields.toSet(); val unknown = linkedSetOf<String>()
      for (m in FIELD.findAll(text)) {
        val raw = m.value.removePrefix("{{").removeSuffix("}}").trim()
        if (raw.isEmpty() || raw.startsWith("!")) continue
        val name = raw.trimStart('#', '/', '^').trim().substringAfterLast(':').trim()
        if (name.isNotEmpty() && !name.startsWith("tts ", true) && name !in known && name !in BUILTIN) unknown += name
      }
      return LintResult(depth, extra, unknown.toList())
    }
  }
}
