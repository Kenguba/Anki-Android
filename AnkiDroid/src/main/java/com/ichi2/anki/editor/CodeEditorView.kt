// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.editor

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.*
import android.text.style.*
import android.util.AttributeSet
import android.util.TypedValue
import android.view.*
import android.view.MotionEvent.*
import android.view.ViewGroup.LayoutParams.MATCH_PARENT as MP
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT as WC
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import com.ichi2.anki.common.style.ShareStyleTokens as ST
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.*

class CodeEditorView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
  enum class SyntaxMode { HTML, CSS }

  data class LintResult(val unclosedDivCount: Int, val extraClosingDivCount: Int, val unknownFields: List<String>) {
    val hasIssues get() = unclosedDivCount > 0 || extraClosingDivCount > 0 || unknownFields.isNotEmpty()
  }

  private data class Snap(val text: String, val sel: Int)

  private inner class GutterView(ctx: Context) : View(ctx) {
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, resources.displayMetrics); textAlign = Paint.Align.RIGHT }
    private val bp = Paint(); private val divP = Paint().apply { strokeWidth = 1f }; private var digits = 4
    fun colors(bg: Int, fg: Int, dv: Int) { bp.color = bg; tp.color = fg; divP.color = dv; invalidate() }
    fun sync() { val d = max(4, lineStarts.size.toString().length); if (d != digits) { digits = d; requestLayout() }; invalidate() }
    override fun onMeasure(wSpec: Int, hSpec: Int) = setMeasuredDimension(resolveSize(max(40.dp, ceil(tp.measureText("8".repeat(digits))).toInt() + 16.dp), wSpec), MeasureSpec.getSize(hSpec))
    override fun onDraw(cv: Canvas) {
      cv.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bp); cv.drawLine(width - 1f, 0f, width - 1f, height.toFloat(), divP)
      val ly = editText.layout ?: return; val txt = editText.text ?: return
      val pt = 8.dp; val sy = editText.scrollY; val x = (width - pt).toFloat()
      for (dl in visLines(ly, 2)) { val off = ly.getLineStart(dl); if (dl == 0 || (off in 1..txt.length && txt[off - 1] == '\n')) cv.drawText((lineOfOffset(off) + 1).toString(), x, (ly.getLineBaseline(dl) + pt - sy).toFloat(), tp) }
    }
  }

  private inner class CE(c: Context) : EditText(c) {
    val sc = OverScroller(c); val vc = ViewConfiguration.get(c); var vt: VelocityTracker? = null; var ax = 0; var lx = 0f; var ly = 0f; var peakRight = 0
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w, h, oldw, oldh); if (w != oldw) peakRight = 0; fs.sync() }
    fun maxY() = layout?.let { max(0, it.height + 16.dp - height) } ?: 0
    fun maxX() = if (wordWrap) 0 else layout?.let { l -> val cur = visLines(l, 2).maxOf { l.getLineRight(it) }.toInt(); if (cur > peakRight) peakRight = cur; max(scrollX, peakRight + 20.dp - width + 1) } ?: 0
    fun stop(a: Boolean = true) { if (a) sc.abortAnimation(); vt?.recycle(); vt = null; ax = 0 }
    override fun computeScroll() { if (sc.computeScrollOffset()) { scrollTo(sc.currX, sc.currY); if (sc.isFinished) schedHl(80L) else postInvalidateOnAnimation() } }
    override fun onTouchEvent(e: MotionEvent): Boolean {
      if (e.pointerCount > 1) { stop(false); return super.onTouchEvent(e) }
      val m = e.actionMasked; val x = e.x; val y = e.y
      if (m == ACTION_DOWN) { stop(false); ax = if (sc.isFinished) 0 else -1; sc.forceFinished(true); lx = x; ly = y; vt = VelocityTracker.obtain() }
      vt?.addMovement(e)
      if (m == ACTION_MOVE) {
        val dx = x - lx; val dy = y - ly
        if (ax <= 0 && max(abs(dx), abs(dy)) > vc.scaledTouchSlop) { if (ax == 0) obtain(e).apply { action = ACTION_CANCEL; super.onTouchEvent(this); recycle() }; ax = if (wordWrap || abs(dy) > abs(dx) * 1.2f) 1 else 2; cancelLongPress(); parent?.requestDisallowInterceptTouchEvent(true) }
        else if (ax > 0) { if (ax == 1) scrollTo(scrollX, (scrollY - dy.toInt()).coerceIn(0, maxY())) else scrollTo((scrollX - dx.toInt()).coerceIn(0, maxX()), scrollY); awakenScrollBars() }
        if (ax > 0) { lx = x; ly = y }
      } else if (m == ACTION_UP || m == ACTION_CANCEL) {
        val a = ax; if (a > 0) { if (m == ACTION_UP) vt?.run { computeCurrentVelocity(1000, vc.scaledMaximumFlingVelocity.toFloat()); val v = (if (a == 1) yVelocity else xVelocity).toInt(); if (abs(v) >= vc.scaledMinimumFlingVelocity) { sc.fling(scrollX, scrollY, if (a == 2) -v else 0, if (a == 1) -v else 0, 0, maxX(), 0, maxY()); postInvalidateOnAnimation() } }; if (sc.isFinished) schedHl(80L) }
        stop(false); if (a != 0) return true
      }
      return if (ax != 0) true else super.onTouchEvent(e)
    }
  }

  private inner class FS(c: Context) : View(c) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG); val e = ST.SP_8.dp; var grab = 0f; var tTop = 0; var tH = 0; var drag = false
    init { alpha = ST.OP_56; visibility = INVISIBLE }
    fun stop() { animate().cancel(); drag = false; alpha = ST.OP_56 }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = sync()
    fun sync() {
      val my = ce.maxY(); val h = if (height > 0) height else ce.height
      if (my <= 0 || h <= e * 2) { if (!drag) visibility = INVISIBLE; tTop = e; tH = 0; return }
      visibility = VISIBLE; val tr = max(1, h - e * 2)
      tH = (tr.toFloat() * ce.height / max(1, ce.height + my)).roundToInt().coerceIn(min(ST.TP_48.dp, tr), tr)
      tTop = e + ((ce.scrollY.toFloat() / my).coerceIn(0f, 1f) * max(0, tr - tH)).roundToInt(); invalidate()
    }
    fun dr(on: Boolean) { drag = on; animate().alpha(if (on) 1f else ST.OP_56).setDuration(ST.DU_150).setInterpolator(ST.ezMain()).start() }
    fun mv(y: Float, my: Int, sp: Int) { ce.scrollTo(ce.scrollX, (((y - grab - e) / sp).coerceIn(0f, 1f) * my).roundToInt()); sync() }
    override fun onDraw(cv: Canvas) {
      if (tH <= 0) return
      val x2 = (width - e).toFloat(); val rad = ST.RD_FULL.dp.toFloat()
      cv.drawRoundRect(x2 - ST.SP_6.dp, tTop.toFloat(), x2, (tTop + tH).toFloat(), rad, rad, p)
    }
    override fun onTouchEvent(ev: MotionEvent): Boolean {
      val my = ce.maxY(); if (my <= 0 || visibility != VISIBLE) return false
      val sp = max(1, height - e * 2 - tH)
      when (ev.actionMasked) {
        ACTION_DOWN -> {
          ce.stop(true); parent?.requestDisallowInterceptTouchEvent(true); dr(true)
          grab = if (ev.y in tTop.toFloat()..(tTop + tH).toFloat()) ev.y - tTop else tH / 2f
          mv(ev.y, my, sp); return true
        }
        ACTION_MOVE -> if (drag) { mv(ev.y, my, sp); return true }
        ACTION_UP, ACTION_CANCEL -> if (drag) { dr(false); schedHl(80L); return true }
      }
      return false
    }
  }
  private val gutter = GutterView(context); private val ce = CE(context); val editText: EditText = ce; private val fs = FS(context)
  private var mode = SyntaxMode.HTML; private var dark = false; private var wordWrap = false
  var autocompleteEnabled = true; var fieldSuggestionsProvider: () -> List<String> = { emptyList() }
  var onTextModified: ((String) -> Unit)? = null; var onHistoryChanged: (() -> Unit)? = null

  private val undoStack = ArrayDeque<Snap>(); private val redoStack = ArrayDeque<Snap>()
  private var lastSnap = Snap("", 0); private var suppress = false; private var lineStarts = intArrayOf(0)
  private var pendingUndoDirty = false; private var undoJob: Runnable? = null
  private var hlSt = -1; private var hlEn = -1; private var hlVer = 0; private var hlDoneVer = -1
  private val hlSpans = ArrayList<ForegroundColorSpan>(256); private val srSpans = ArrayList<BackgroundColorSpan>(64)
  private var srVisSt = -1; private var srVisEn = -1; private var srVisAct = -1; private var srDirty = false
  private val main = Handler(Looper.getMainLooper()); private var hlJob: Runnable? = null; private var srJob: Runnable? = null; private var ltJob: Runnable? = null
  private val hlSeq = AtomicInteger(); private val srSeq = AtomicInteger(); private val ltSeq = AtomicInteger()
  private var srMatches: List<IntRange> = emptyList(); private var srActive = -1
  private var popup: PopupWindow? = null; private var popupList: ListView? = null; private val popupData = ArrayList<String>(); private var popupAdapter: ArrayAdapter<String>? = null; private var popupBgDark: Boolean? = null; private var triggerStart = -1

  private val Int.dp get() = (this * resources.displayMetrics.density).toInt()
  private fun c(d: Int, l: Int) = if (dark) d else l

  init {
    val p = ST.SP_8.dp
    editText.apply {
      typeface = Typeface.MONOSPACE; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setLineSpacing(0f, 1.25f)
      background = null; gravity = Gravity.TOP or Gravity.START; setPadding(p, p, (ST.SP_8 * 2 + ST.SP_6).dp, p); minLines = 12
      setHorizontallyScrolling(true); isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = true; scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
      inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
      setOnScrollChangeListener { _, _, _, _, _ -> gutter.invalidate(); fs.sync(); schedHl(80L); applyVisSearch() }
    }
    addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; addView(gutter, LinearLayout.LayoutParams(WC, MP)); addView(editText, LinearLayout.LayoutParams(0, MP, 1f)) }, LayoutParams(MP, MP))
    addView(fs, LayoutParams(ST.TP_48.dp, MP, Gravity.END))
    editText.doAfterTextChanged { s ->
      if (suppress || s == null) return@doAfterTextChanged
      val wasDirty = pendingUndoDirty; pendingUndoDirty = true; redoStack.clear()
      undoJob?.let { main.removeCallbacks(it) }; undoJob = Runnable { flushPendingUndo() }; main.postDelayed(undoJob!!, 400L)
      if (!wasDirty) onHistoryChanged?.invoke()
      ce.peakRight = 0; indexLines(s); hlVer++; gutter.sync(); fs.sync(); schedHl(60L)
      val cur = s.toString(); onTextModified?.invoke(cur); updateAutocompletePopup(cur)
    }
    applyTheme()
  }

  private fun cancelUndo() { undoJob?.let { main.removeCallbacks(it) }; undoJob = null; pendingUndoDirty = false }

  private fun flushPendingUndo() {
    val dirty = pendingUndoDirty; cancelUndo(); if (!dirty) return
    val cur = getCode()
    if (cur != lastSnap.text) {
      if (undoStack.size >= 100) undoStack.removeFirst()
      undoStack.addLast(lastSnap); redoStack.clear(); lastSnap = Snap(cur, editText.selectionStart.coerceIn(0, cur.length)); onHistoryChanged?.invoke()
    }
  }

  private fun indexLines(cs: CharSequence) {
    var a = IntArray(max(16, cs.length / 32 + 1)); var k = 1
    for (i in 0 until cs.length) if (cs[i] == '\n') { if (k == a.size) a = a.copyOf(a.size * 2); a[k++] = i + 1 }
    lineStarts = if (k == a.size) a else a.copyOf(k)
  }

  internal fun lineOfOffset(off: Int): Int {
    var lo = 0; var hi = lineStarts.lastIndex
    while (lo < hi) { val mid = (lo + hi + 1) ushr 1; if (lineStarts[mid] <= off) lo = mid else hi = mid - 1 }
    return lo
  }

  internal fun lineCount() = lineStarts.size
  internal fun trackedHighlightSpanCount() = hlSpans.size
  internal fun trackedSearchSpanCount() = srSpans.size; internal fun isScrollActive() = ce.ax > 0 || !ce.sc.isFinished || fs.drag

  fun setCode(text: String, cursor: Int = 0, resetHistory: Boolean = true) {
    dismissPopup(); cancelUndo()
    suppress = true; editText.setText(text)
    val pos = cursor.coerceIn(0, text.length); editText.setSelection(pos); suppress = false
    if (resetHistory) { undoStack.clear(); redoStack.clear() }
    lastSnap = Snap(text, pos); ce.peakRight = 0; indexLines(text); hlVer++; hlSt = -1; hlEn = -1; hlSpans.clear(); srSpans.clear(); srDirty = true; gutter.sync()
    fs.sync(); post { applyVisibleHighlight(true); fs.sync() }; onHistoryChanged?.invoke()
  }

  fun getCode() = editText.text?.toString().orEmpty()
  fun setSyntaxMode(m: SyntaxMode) { if (mode != m) { mode = m; hlVer++; if (m == SyntaxMode.CSS) dismissPopup(); post { applyVisibleHighlight(true) } } }
  fun setDarkTheme(isDark: Boolean) { dark = isDark; hlVer++; srDirty = true; applyTheme(); post { applyVisibleHighlight(true); applyVisSearch() } }
  fun setWordWrap(wrap: Boolean) { wordWrap = wrap; ce.peakRight = 0; editText.setHorizontallyScrolling(!wrap); editText.requestLayout(); gutter.invalidate(); fs.sync() }

  val canUndo get() = undoStack.isNotEmpty() || pendingUndoDirty; val canRedo get() = redoStack.isNotEmpty()
  fun undo(): Boolean { flushPendingUndo(); return undoStack.removeLastOrNull()?.also { redoStack.addLast(lastSnap); applySnap(it) } != null }
  fun redo(): Boolean { flushPendingUndo(); return redoStack.removeLastOrNull()?.also { undoStack.addLast(lastSnap); applySnap(it) } != null }

  private fun applySnap(s: Snap) {
    dismissPopup(); cancelUndo()
    suppress = true; editText.setText(s.text); editText.setSelection(s.sel.coerceIn(0, s.text.length))
    suppress = false; lastSnap = s; ce.peakRight = 0; indexLines(s.text); hlVer++; hlSpans.clear(); srSpans.clear(); srDirty = true; gutter.sync(); post { applyVisibleHighlight(true) }; onTextModified?.invoke(s.text); onHistoryChanged?.invoke()
  }

  fun findMatches(q: String): List<IntRange> {
    srSeq.incrementAndGet(); srJob?.let { main.removeCallbacks(it) }
    val out = computeMatches(getCode(), q); srMatches = out; srActive = if (out.isEmpty()) -1 else 0; srDirty = true; applyVisSearch(); return out
  }

  fun searchAsync(q: String, delayMs: Long = 120L, onResult: (List<IntRange>) -> Unit) {
    srJob?.let { main.removeCallbacks(it) }; val seq = srSeq.incrementAndGet()
    if (q.isEmpty()) { srMatches = emptyList(); srActive = -1; srDirty = true; applyVisSearch(); onResult(emptyList()); return }
    srJob = Runnable {
      val snap = getCode()
      bg.execute {
        val out = computeMatches(snap, q)
        main.post { if (seq == srSeq.get()) { srMatches = out; srActive = if (out.isEmpty()) -1 else 0; srDirty = true; applyVisSearch(); onResult(out) } }
      }
    }; main.postDelayed(srJob!!, delayMs)
  }

  fun setActiveMatch(idx: Int) { if (srMatches.isEmpty()) return; srActive = idx.coerceIn(0, srMatches.lastIndex); srDirty = true; jumpToRange(srMatches[srActive]); applyVisSearch() }

  fun scheduleLint(isCss: Boolean, knownFields: List<String>, delayMs: Long = 450L, onResult: (LintResult) -> Unit) {
    ltJob?.let { main.removeCallbacks(it) }; val seq = ltSeq.incrementAndGet(); val copy = knownFields.toList()
    ltJob = Runnable {
      val snap = getCode()
      bg.execute { val r = checkTemplateIssues(snap, isCss, copy); main.post { if (seq == ltSeq.get()) onResult(r) } }
    }; main.postDelayed(ltJob!!, delayMs)
  }

  fun jumpToRange(r: IntRange) {
    val len = editText.length(); val st = r.first.coerceIn(0, len); val en = (r.last + 1).coerceIn(st, len)
    scrollToOffset(st); editText.requestFocus(); editText.setSelection(st, en)
  }

  fun gotoLine(lineOneBased: Int) {
    val off = lineStarts[(lineOneBased - 1).coerceIn(0, lineStarts.lastIndex)].coerceIn(0, editText.length())
    scrollToOffset(off); editText.requestFocus(); editText.setSelection(off)
  }

  private fun scrollToOffset(off: Int) { ce.sc.abortAnimation(); val ly = editText.layout ?: return; editText.scrollTo(editText.scrollX, max(0, ly.getLineTop(ly.getLineForOffset(off.coerceIn(0, editText.length()))) - 24.dp).coerceAtMost(ce.maxY())); gutter.invalidate() }

  private fun visLines(l: Layout, b: Int, h: Int = editText.height) = (editText.scrollY - 8.dp).let { t -> max(0, l.getLineForVertical(max(0, t)) - b)..min(l.lineCount - 1, l.getLineForVertical(max(0, t + h)) + b) }
  private fun visRange(buf: Int): IntRange { val len = editText.length(); if (len == 0) return 0 until 0; val ly = editText.layout ?: return 0 until min(len, 4096); return visLines(ly, buf, max(editText.height, 400.dp)).let { ly.getLineStart(it.first).coerceIn(0, len) until ly.getLineEnd(it.last).coerceIn(0, len) } }

  private fun firstMatchAtOrAfter(offset: Int): Int {
    var lo = 0; var hi = srMatches.size
    while (lo < hi) { val mid = (lo + hi) ushr 1; if (srMatches[mid].last < offset) lo = mid + 1 else hi = mid }
    return lo
  }

  private fun applyVisSearch() {
    if (srMatches.isEmpty() && srSpans.isEmpty()) return
    val ed = editText.text ?: return
    val vis = visRange(4)
    if (!srDirty && srVisSt == vis.first && srVisEn == vis.last && srVisAct == srActive) return
    for (sp in srSpans) ed.removeSpan(sp); srSpans.clear()
    srVisSt = vis.first; srVisEn = vis.last; srVisAct = srActive; srDirty = false
    if (srMatches.isEmpty()) return
    val bgN = c(0x55553300, 0x80FFE58F.toInt()); val bgA = c(0xAA22C55E.toInt(), 0xCC86EFAC.toInt())
    val len = ed.length
    var i = firstMatchAtOrAfter(vis.first)
    while (i < srMatches.size) {
      val r = srMatches[i]; if (r.first > vis.last) break
      val st = r.first.coerceIn(0, len); val en = (r.last + 1).coerceIn(st, len)
      if (en > st) { val sp = BackgroundColorSpan(if (i == srActive) bgA else bgN); ed.setSpan(sp, st, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE); srSpans.add(sp) }
      i++
    }
  }

  private fun applyTheme() {
    setBackgroundColor(c(0xFF121212.toInt(), 0xFFFFFFFF.toInt()))
    gutter.colors(c(0xFF1A1A1A.toInt(), 0xFFF5F6F8.toInt()), c(0xFF6E7681.toInt(), 0xFF8C959F.toInt()), c(0xFF2D2D2D.toInt(), 0xFFE5E7EB.toInt()))
    editText.setTextColor(c(0xFFE6EDF3.toInt(), 0xFF1F2328.toInt())); fs.p.color = ST.clPri(context); fs.invalidate()
  }

  private fun schedHl(ms: Long) { hlJob?.let { main.removeCallbacks(it) }; hlJob = Runnable { applyVisibleHighlight(false) }; main.postDelayed(hlJob!!, ms) }

  private fun clearHlSpans(ed: Editable) { for (sp in hlSpans) ed.removeSpan(sp); hlSpans.clear() }

  private fun commitHighlightSpans(ed: Editable, spans: IntArray, st: Int, en: Int, ver: Int) { editText.beginBatchEdit(); try { clearHlSpans(ed); val len = ed.length; var i = 0; while (i + 2 < spans.size) { val s = spans[i + 1]; val e = spans[i + 2]; if (s in 0 until len && e in (s + 1)..len) ForegroundColorSpan(spans[i]).also { ed.setSpan(it, s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE); hlSpans += it }; i += 3 }; hlSt = st; hlEn = en; hlDoneVer = ver } finally { editText.endBatchEdit() } }

  internal fun applyVisibleHighlight(force: Boolean = false) {
    if (!force && isScrollActive()) { schedHl(80L); return }
    val ed = editText.text ?: return; val len = ed.length; if (len == 0) { hlSeq.incrementAndGet(); clearHlSpans(ed); hlSt = 0; hlEn = 0; hlDoneVer = hlVer; return }
    val v = visRange(80); val st = v.first; val en = (v.last + 1).coerceIn(st, len); if (!force && hlDoneVer == hlVer && hlSt >= 0 && st >= hlSt && en <= hlEn) return
    val seq = hlSeq.incrementAndGet(); val ver = hlVer; val m = mode; val d = dark; val sl = ed.subSequence(st, en).toString()
    if (force) commitHighlightSpans(ed, computeHighlightSpans(sl, st, m, d), st, en, ver)
    else bg.execute { val sp = computeHighlightSpans(sl, st, m, d); main.post { if (seq == hlSeq.get() && ver == hlVer) if (isScrollActive()) schedHl(80L) else editText.text?.let { commitHighlightSpans(it, sp, st, en, ver) } } }
  }

  internal fun updateAutocompletePopup(text: String) {
    if (!autocompleteEnabled || mode == SyntaxMode.CSS) { dismissPopup(); return }
    val cur = editText.selectionStart.coerceIn(0, text.length)
    val lineSt = lineStarts[lineOfOffset(cur)].coerceIn(0, cur)
    val open = text.lastIndexOf("{{", max(lineSt, cur - 1))
    if (open < lineSt || open + 2 > cur) { dismissPopup(); return }
    val between = text.substring(open + 2, cur)
    if ("}}" in between || '\n' in between) { dismissPopup(); return }
    val q = between.trim()
    val matches = fieldSuggestionsProvider().distinct().filter { q.isEmpty() || it.contains(q, true) }
    if (matches.isEmpty()) { dismissPopup(); return }
    triggerStart = open; showOrUpdatePopup(matches)
  }

  private fun showOrUpdatePopup(items: List<String>) {
    val lv = popupList ?: ListView(context).apply { dividerHeight = 1; setOnItemClickListener { _, _, pos, _ -> popupData.getOrNull(pos)?.let { insertFieldCompletion(it) } }; popupList = this }
    popupData.clear(); popupData.addAll(items)
    val ad = popupAdapter ?: object : ArrayAdapter<String>(context, android.R.layout.simple_list_item_1, popupData) {
      override fun getView(pos: Int, cv: View?, parent: ViewGroup) = ((cv as? TextView) ?: TextView(context).apply {
        typeface = Typeface.MONOSPACE; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setPadding(12.dp, 8.dp, 12.dp, 8.dp)
      }).apply { text = "{{${popupData[pos]}}}"; setTextColor(c(0xFFE6EDF3.toInt(), 0xFF1F2328.toInt())) }
    }.also { popupAdapter = it; lv.adapter = it }
    ad.notifyDataSetChanged()
    if (popupBgDark != dark) {
      popupBgDark = dark
      lv.background = GradientDrawable().apply { setColor(c(0xFF1E1E1E.toInt(), 0xFFFFFFFF.toInt())); cornerRadius = 6.dp.toFloat(); setStroke(1.dp, c(0xFF333333.toInt(), 0xFFD0D7DE.toInt())) }
    }
    val pwW = 220.dp; val pwH = min(200.dp, items.size * 38.dp + 8.dp)
    val pw = popup ?: PopupWindow(lv, pwW, pwH, false).apply { elevation = 6.dp.toFloat(); isOutsideTouchable = true; inputMethodMode = PopupWindow.INPUT_METHOD_NEEDED; popup = this }
    val (x, y) = computeSmartPopupPosition(pwW, pwH)
    if (!pw.isShowing) { if (editText.windowToken != null) { pw.width = pwW; pw.height = pwH; pw.showAtLocation(editText, Gravity.NO_GRAVITY, x, y) } } else pw.update(x, y, pwW, pwH)
  }

  internal fun computeSmartPopupPosition(pwW: Int, pwH: Int): Pair<Int, Int> {
    val loc = IntArray(2); editText.getLocationOnScreen(loc)
    val ly = editText.layout; val cur = editText.selectionStart.coerceIn(0, editText.length()); val ln = ly?.getLineForOffset(cur) ?: 0
    val cx = loc[0] + editText.paddingLeft + (ly?.getPrimaryHorizontal(cur)?.toInt() ?: 0) - editText.scrollX
    val lTop = loc[1] + editText.paddingTop + (ly?.getLineTop(ln) ?: 0) - editText.scrollY
    val lBot = loc[1] + editText.paddingTop + (ly?.getLineBottom(ln) ?: 24.dp) - editText.scrollY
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
  fun shutdown() { ce.stop(); fs.stop(); dismissPopup(); hlJob?.let { main.removeCallbacks(it) }; srJob?.let { main.removeCallbacks(it) }; ltJob?.let { main.removeCallbacks(it) }; cancelUndo(); hlSeq.incrementAndGet(); srSeq.incrementAndGet(); ltSeq.incrementAndGet() }
  override fun onDetachedFromWindow() { dismissPopup(); shutdown(); super.onDetachedFromWindow() }

  companion object {
    private val bg = Executors.newSingleThreadExecutor { r -> Thread(r, "code-editor-bg").apply { isDaemon = true } }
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
    private val BUILTIN = linkedSetOf("FrontSide", "Deck", "Subdeck", "Tags", "CardFlag", "Type", "Card", "CardID", "NoteID")
    fun builtinFields(front: Boolean): List<String> = if (front) BUILTIN.filter { it != "FrontSide" } else BUILTIN.toList()

    internal fun computeHighlightSpans(slice: String, base: Int, m: SyntaxMode, dark: Boolean): IntArray {
      fun col(d: Int, l: Int) = if (dark) d else l
      val cTag = col(0xFF569CD6.toInt(), 0xFF116329.toInt()); val cAtr = col(0xFF9CDCFE.toInt(), 0xFF0550AE.toInt())
      val cStr = col(0xFFCE9178.toInt(), 0xFF0A3069.toInt()); val cFld = col(0xFF4EC9B0.toInt(), 0xFF15803D.toInt()); val cCom = col(0xFF6A9955.toInt(), 0xFF6E7781.toInt())
      val rules = if (m == SyntaxMode.HTML) listOf(HTML_TAG to cTag, HTML_ATTR to cAtr, STR to cStr, FIELD to cFld, HTML_COM to cCom) else listOf(CSS_PROP to cAtr, CSS_COL to cStr, CSS_SEL to cTag, CSS_COM to cCom)
      var out = IntArray(192); var n = 0
      for ((re, color) in rules) re.findAll(slice).forEach {
        if (n + 3 > out.size) out = out.copyOf(out.size * 2)
        out[n++] = color; out[n++] = base + it.range.first; out[n++] = base + it.range.last + 1
      }
      return if (n == out.size) out else out.copyOf(n)
    }

    fun computeMatches(text: String, q: String): List<IntRange> {
      if (q.isEmpty() || text.isEmpty()) return emptyList()
      val out = mutableListOf<IntRange>(); var i = text.indexOf(q, ignoreCase = true)
      while (i >= 0) { val e = i + q.length; out += i until e; i = text.indexOf(q, e, ignoreCase = true) }
      return out
    }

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
