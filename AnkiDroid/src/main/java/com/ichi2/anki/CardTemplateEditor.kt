// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.*
import android.content.ClipboardManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.print.*
import android.text.*
import android.util.TypedValue
import android.view.*
import android.view.ViewGroup.LayoutParams.MATCH_PARENT as MP
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT as WC
import android.webkit.*
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.*
import androidx.appcompat.app.AlertDialog
import androidx.core.content.getSystemService
import androidx.core.graphics.PathParser
import androidx.core.view.*
import androidx.core.widget.doAfterTextChanged
import anki.notetypes.notetypeId
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.android.input.*
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.databinding.ActivityCardTemplateEditorBinding
import com.ichi2.anki.dialogs.*
import com.ichi2.anki.editor.CodeEditorView
import com.ichi2.anki.libanki.*
import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.libanki.utils.append
import com.ichi2.anki.libanki.exception.ConfirmModSchemaException
import com.ichi2.anki.model.SelectableDeck
import com.ichi2.anki.notetype.*
import com.ichi2.anki.observability.undoableOp
import com.ichi2.anki.previewer.TemplatePreviewerArguments
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment
import com.ichi2.anki.utils.ext.showDialogFragment
import com.ichi2.themes.Themes
import com.ichi2.utils.createUnified
import dev.androidbroadcast.vbpd.viewBinding
import org.json.*
import timber.log.Timber
import java.io.File

private typealias BackendCardTemplate = com.ichi2.anki.libanki.CardTemplate

open class CardTemplateEditor : AnkiActivity(R.layout.activity_card_template_editor) {
  enum class EditTab(val label: String) { FRONT("正面"), BACK("背面"), STYLING("样式") }

  private val b by viewBinding(ActivityCardTemplateEditorBinding::bind)
  @VisibleForTesting var tempNoteType: CardTemplateNotetype? = null
  private var noteTypeId: NoteTypeId = NOT_FOUND_NOTE_TYPE
  private var noteId: NoteId = -1L
  private var startOrd: CardOrdinal = -1
  private var fieldNames: List<String> = emptyList()

  @VisibleForTesting var selectedOrd = 0; private set
  @VisibleForTesting var currentEditTab = EditTab.FRONT; private set

  private val tabToEdit = HashMap<Int, EditTab>()
  private val tabToCur = HashMap<Int, HashMap<EditTab, Int>>()

  private var miniBar = true; private var wordWrap = false; private var dark = false; private var saving = false; private var botIn = 0
  private var matches: List<IntRange> = emptyList(); private var matchIdx = -1; private var latestLint: CodeEditorView.LintResult? = null

  private lateinit var tvName: TextView
  private lateinit var btnUndo: ImageButton; private lateinit var btnRedo: ImageButton
  private lateinit var etSearch: EditText; private lateinit var tvCount: TextView
  private val icons = mutableListOf<ImageButton>(); private val tags = mutableMapOf<EditTab, TextView>(); private val sTexts = mutableListOf<TextView>()
  private val draftHandler = Handler(Looper.getMainLooper()); private var draftJob: Runnable? = null
  private var printWv: WebView? = null

  @VisibleForTesting val displayDiscardChangesCallback = object : OnBackPressedCallback(false) {
    override fun handleOnBackPressed() { DiscardChangesDialog.showDialog(this@CardTemplateEditor) { clearDraft(); finish() } }
  }

  private val browserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
    if (r.resultCode == RESULT_OK) curTmpl()?.let { CardTemplateBrowserAppearanceEditor.Result.fromIntent(r.data)?.applyTo(it); markDirty() }
  }

  val codeEditor: CodeEditorView get() = b.codeEditor
  private val Int.dp get() = (this * resources.displayMetrics.density).toInt()
  private fun lp(w: Int, h: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, h, wt)
  private fun curTmpl() = tempNoteType?.getTemplate(selectedOrd)
  private fun c(d: Int, l: Int) = if (dark) d else l

  override fun onCreate(savedInstanceState: Bundle?) {
    if (showedActivityFailedScreen(savedInstanceState)) return
    super.onCreate(savedInstanceState)
    onBackPressedDispatcher.addCallback(this, displayDiscardChangesCallback)
    registerDeckSelectedHandler(action = ::onDeckSelected)
    if (savedInstanceState == null) {
      noteTypeId = intent.getLongExtra(EXTRA_NOTE_TYPE_ID, NOT_FOUND_NOTE_TYPE)
      noteId = intent.getLongExtra(EXTRA_NOTE_ID, -1L); startOrd = intent.getIntExtra(EXTRA_START_ORD_ID, -1)
      dark = Themes.isNightTheme
    } else {
      noteTypeId = savedInstanceState.getLong(STATE_NOTE_TYPE_ID, NOT_FOUND_NOTE_TYPE)
      noteId = savedInstanceState.getLong(STATE_NOTE_ID, -1L)
      selectedOrd = savedInstanceState.getInt(STATE_ORD, 0)
      currentEditTab = EditTab.entries.getOrElse(savedInstanceState.getInt(STATE_TAB, 0)) { EditTab.FRONT }
      savedInstanceState.getBooleanArray(STATE_FLAGS)?.takeIf { it.size == 3 }?.let { miniBar = it[0]; wordWrap = it[1]; dark = it[2] }
      tempNoteType = CardTemplateNotetype.fromBundle(savedInstanceState)
    }
    ViewCompat.setOnApplyWindowInsetsListener(b.rootLayout) { v, ins ->
      val i = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
      v.setPadding(i.left, i.top, i.right, 0); syncInset(i.bottom); ins
    }
    buildChrome(); startLoadingCollection()
  }

  override fun onCollectionLoaded(col: Collection) {
    super.onCollectionLoaded(col)
    val dbNt = col.notetypes.get(noteTypeId) ?: run { finish(); return }
    fieldNames = dbNt.fieldsNames
    if (tempNoteType == null) {
      val draft = loadDraft(dbNt)
      tempNoteType = CardTemplateNotetype(draft ?: dbNt.deepClone())
      selectedOrd = if (startOrd in 0 until tempNoteType!!.templateCount) startOrd else 0
      if (draft != null) showSnackbar("已恢复自动保存草稿")
    }
    selectedOrd = selectedOrd.coerceIn(0, (tempNoteType!!.templateCount - 1).coerceAtLeast(0))
    syncInset(); codeEditor.setWordWrap(wordWrap)
    applyTheme(); loadBuffer(); updateDiscard()
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    outState.putLong(STATE_NOTE_TYPE_ID, noteTypeId); outState.putLong(STATE_NOTE_ID, noteId)
    outState.putInt(STATE_ORD, selectedOrd); outState.putInt(STATE_TAB, currentEditTab.ordinal)
    outState.putBooleanArray(STATE_FLAGS, booleanArrayOf(miniBar, wordWrap, dark))
    tempNoteType?.toBundle()?.let { outState.putAll(it) }
  }

  override fun onDestroy() { draftJob?.let { draftHandler.removeCallbacks(it) }; printWv?.destroy(); printWv = null; codeEditor.shutdown(); super.onDestroy() }

  internal fun syncInset(i: Int = botIn, s: Boolean = miniBar) { botIn = i; miniBar = s; b.bottomToolbar.apply { isVisible = s; updatePadding(bottom = if (s) i else 0) }; b.rootLayout.updatePadding(bottom = if (s) 0 else i) }
  private fun strokeDrawable(pathData: String, sz: Int = 22) = object : android.graphics.drawable.Drawable() {
    private val path = PathParser.createPathFromPathData(pathData)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Color.BLACK }
    override fun getIntrinsicWidth() = sz.dp
    override fun getIntrinsicHeight() = sz.dp
    override fun draw(canvas: Canvas) { canvas.save(); val sc = bounds.width() / 24f; canvas.translate(bounds.left.toFloat(), bounds.top.toFloat()); canvas.scale(sc, sc); canvas.drawPath(path, paint); canvas.restore() }
    override fun setAlpha(a: Int) { paint.alpha = a }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
  }

  private fun iconBtn(pathData: String, desc: String, borderless: Boolean, sz: Int = 22, onClick: (View) -> Unit): ImageButton {
    val tv = TypedValue()
    theme.resolveAttribute(if (borderless) android.R.attr.selectableItemBackgroundBorderless else android.R.attr.selectableItemBackground, tv, true)
    return ImageButton(this).apply {
      setImageDrawable(strokeDrawable(pathData, sz)); contentDescription = desc; setBackgroundResource(tv.resourceId)
      scaleType = ImageView.ScaleType.CENTER; setOnClickListener(onClick)
    }.also { icons += it }
  }

  private fun buildChrome() {
    val sz = 44.dp
    b.topFileRow.addView(iconBtn("M4,6h16M4,12h16M4,18h16", "Menu", true) { showHamburger(it) }, lp(sz, sz))
    tvName = TextView(this).apply { textSize = 16f; setTypeface(null, Typeface.BOLD); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(6.dp, 0, 6.dp, 0) }
    b.topFileRow.addView(tvName, lp(0, WC, 1f))
    b.topFileRow.addView(iconBtn("M12,5h0.01M12,12h0.01M12,19h0.01", "More", true) { showOverflow(it) }, lp(sz, sz))

    EditTab.entries.forEach { tab ->
      TextView(this).apply { text = tab.label; setOnClickListener { selectEditTab(tab) } }
        .also { b.partTagsRow.addView(it, lp(WC, WC).apply { marginEnd = 6.dp }); tags[tab] = it }
    }

    etSearch = EditText(this).apply { background = null; hint = "Search"; maxLines = 1; textSize = 14f; inputType = InputType.TYPE_CLASS_TEXT; ShareStyleTokens.applySearchCursor(this); doAfterTextChanged { runSearch(it?.toString().orEmpty()) } }
    tvCount = TextView(this).apply { textSize = 12f; setPadding(6.dp, 0, 6.dp, 0) }
    val s36 = 36.dp
    val nav = listOf("↑" to -1, "↓" to 1).map { (t, d) -> TextView(this).apply { text = t; textSize = 16f; gravity = Gravity.CENTER; setOnClickListener { navSearch(d) } } }
    sTexts += listOf(tvCount) + nav
    b.searchBar.apply {
      addView(etSearch, lp(0, MP, 1f)); addView(tvCount)
      nav.forEach { addView(it, lp(s36, s36)) }
      addView(iconBtn("M6,6l12,12M18,6L6,18", "Close Search", true) { toggleSearch(false) }, lp(s36, s36))
    }

    listOf(
      Triple("M5,5l14,14M19,5L5,19", "Close") { if (noteTypeHasChanged()) displayDiscardChangesCallback.handleOnBackPressed() else finish() },
      Triple("M11,11m-6.5,0a6.5,6.5 0,1 1,13 0a6.5,6.5 0,1 1,-13 0M16,16l4.5,4.5", "Search") { toggleSearch() },
      Triple("M9,5l-5,5 5,5M4,10h11a4.5,4.5 0,0 1,0 9h-2", getString(CommonString.undo)) { codeEditor.undo(); Unit },
      Triple("M15,5l5,5 -5,5M20,10H9a4.5,4.5 0,0 0,0 9h2", "Redo") { codeEditor.redo(); Unit },
      Triple("M5,4h11l3,3v13H5V4zM8,4v5h7V4M8,20v-6h8v6", getString(CommonString.save)) { saveWithLint() },
      Triple("M7,5l12,7 -12,7V5z", getString(CommonString.card_editor_preview_card)) { preview() },
    ).forEachIndexed { idx, (res, desc, act) ->
      val btn = iconBtn(res, desc, false, 18) { act() }
      if (idx == 2) btnUndo = btn; if (idx == 3) btnRedo = btn
      b.bottomToolbar.addView(btn, lp(0, 38.dp, 1f))
    }

    codeEditor.fieldSuggestionsProvider = {
      when (currentEditTab) {
        EditTab.FRONT -> fieldNames + CodeEditorView.builtinFields(front = true)
        EditTab.BACK -> fieldNames + CodeEditorView.builtinFields(front = false)
        EditTab.STYLING -> emptyList()
      }
    }
    codeEditor.onTextModified = { text ->
      tempNoteType?.let { m ->
        when (currentEditTab) { EditTab.FRONT -> m.getTemplate(selectedOrd).qfmt = text; EditTab.BACK -> m.getTemplate(selectedOrd).afmt = text; EditTab.STYLING -> m.css = text }
        markDirty(); scheduleBgLint()
      }
    }
    codeEditor.onHistoryChanged = { updateHistoryUi() }
  }

  fun selectTemplate(ord: Int) {
    val m = tempNoteType ?: return; if (ord !in 0 until m.templateCount) return
    saveCur(); selectedOrd = ord; currentEditTab = tabToEdit[ord] ?: currentEditTab; rebuildTabs(); loadBuffer()
  }

  fun selectEditTab(tab: EditTab) { saveCur(); currentEditTab = tab; tabToEdit[selectedOrd] = tab; loadBuffer() }

  private fun loadBuffer() {
    val m = tempNoteType ?: return; val t = m.getTemplate(selectedOrd); tvName.text = t.name
    val isCss = currentEditTab == EditTab.STYLING
    codeEditor.setSyntaxMode(if (isCss) CodeEditorView.SyntaxMode.CSS else CodeEditorView.SyntaxMode.HTML)
    codeEditor.autocompleteEnabled = !isCss
    val text = when (currentEditTab) { EditTab.FRONT -> t.qfmt; EditTab.BACK -> t.afmt; EditTab.STYLING -> m.css }
    codeEditor.setCode(text, tabToCur[selectedOrd]?.get(currentEditTab) ?: 0, resetHistory = true)
    updateTagsUi(); updateHistoryUi(); scheduleBgLint()
  }

  private fun saveCur() { tabToCur.getOrPut(selectedOrd) { HashMap() }[currentEditTab] = codeEditor.editText.selectionStart.coerceAtLeast(0) }

  private fun rebuildTabs() {
    val m = tempNoteType ?: return; val box = b.fileTabsContainer; box.removeAllViews()
    val fgAct = c(Color.WHITE, 0xFF111827.toInt()); val fgIdl = c(0xFF9CA3AF.toInt(), 0xFF6B7280.toInt())
    val ulH = (2.5f * resources.displayMetrics.density).toInt()
    for (i in 0 until m.templateCount) {
      val act = i == selectedOrd
      box.addView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(12.dp, 0, 12.dp, 0); setOnClickListener { selectTemplate(i) }
        addView(TextView(context).apply {
          text = m.getTemplate(i).name; textSize = 13f; gravity = Gravity.CENTER
          setTextColor(if (act) fgAct else fgIdl); setTypeface(null, if (act) Typeface.BOLD else Typeface.NORMAL)
        }, lp(WC, 0, 1f))
        addView(View(context).apply { setBackgroundColor(if (act) GREEN else Color.TRANSPARENT) }, lp(MP, ulH))
      }, lp(WC, MP))
    }
    tvName.text = m.getTemplate(selectedOrd).name
  }

  private fun updateTagsUi() {
    val pH = 10.dp; val pV = 4.dp; val r = 4.dp.toFloat()
    val idleBg = c(0xFF2A2A2A.toInt(), 0xFFF3F4F6.toInt()); val idleFg = c(0xFFD1D5DB.toInt(), 0xFF374151.toInt())
    tags.forEach { (tab, tv) ->
      val sel = tab == currentEditTab
      tv.textSize = 12f; tv.setPadding(pH, pV, pH, pV); tv.setTextColor(if (sel) Color.WHITE else idleFg)
      tv.background = GradientDrawable().apply { setColor(if (sel) GREEN else idleBg); cornerRadius = r }
    }
  }

  private fun applyTheme() {
    val bg = c(0xFF181818.toInt(), Color.WHITE); val fg = c(0xFFE6EDF3.toInt(), 0xFF1F2328.toInt())
    listOf(b.rootLayout, b.topFileRow, b.fileTabsScroll, b.partTagsRow, b.searchBar, b.bottomToolbar).forEach { it.setBackgroundColor(bg) }
    (listOf(tvName, etSearch) + sTexts).forEach { it.setTextColor(fg) }; icons.forEach { it.setColorFilter(fg) }
    codeEditor.setDarkTheme(dark); rebuildTabs(); updateTagsUi()
  }

  private fun updateHistoryUi() { btnUndo.alpha = if (codeEditor.canUndo) 1f else 0.35f; btnRedo.alpha = if (codeEditor.canRedo) 1f else 0.35f }
  internal fun canReposition() = tempNoteType?.let { it.notetype.isStd && it.templateCount > 1 } == true

  private fun confirm(msg: CharSequence, title: CharSequence? = null, @StringRes okRes: Int = CommonString.dialog_ok, onOk: () -> Unit) {
    AlertDialog.Builder(this).apply { if (title != null) setTitle(title) }.setMessage(msg)
      .setPositiveButton(okRes) { _, _ -> onOk() }.setNegativeButton(CommonString.dialog_cancel, null).createUnified(this).show()
  }

  private fun popupMenu(anchor: View, build: ((CharSequence, Boolean?, () -> Unit) -> Unit) -> Unit) {
    val pop = PopupMenu(this, anchor); val acts = linkedMapOf<Int, () -> Unit>(); var id = 1
    build { title, chk, fn ->
      val mi = pop.menu.add(Menu.NONE, id, id, title)
      if (chk != null) { mi.isCheckable = true; mi.isChecked = chk }
      acts[id++] = fn
    }
    pop.setOnMenuItemClickListener { acts[it.itemId]?.invoke() != null }; ShareStyleTokens.showPopupMenuWithMask(pop, anchor)
  }

  private fun showHamburger(anchor: View) {
    val m = tempNoteType ?: return
    popupMenu(anchor) { add ->
      if (m.notetype.isStd) {
        add(getString(CommonString.add_card_type), null) { addCardTemplate() }
        if (m.templateCount > 1) add(getString(CommonString.delete_card_type), null) { deleteCardTemplate() }
        add(getString(CommonString.rename_card_type), null) { showRename() }
      }
      if (canReposition()) add(getString(CommonString.card_template_reposition_template), null) { showRepositionDialog() }
      add(TR.cardTemplatesFlip(), null) { confirmFlip() }
      if (m.notetype.isStd) {
        val t = m.getTemplate(selectedOrd); val hasDid = t.jsonObject.has("did") && !t.jsonObject.isNull("did")
        add(getString(if (hasDid) CommonString.card_template_editor_deck_override_on else CommonString.card_template_editor_deck_override_off), null) { showDeckOverride() }
      }
      add(TR.sentenceCase.browserAppearance, null) { openBrowserAppearance() }
      add(getString(CommonString.copy_as_markdown), null) { copyMarkdown() }
      add(TR.sentenceCase.restoreToDefault, null) { restoreToDefault() }
    }
  }

  internal fun overflowMenuTitles() = listOf("Search", "Share", "Goto Line", "Syntax", "Encoding", "Visual Styles", "Statistics", "Execute", "Print", "Mini Toolbar", "Word Wrap")

  private fun showOverflow(anchor: View) = popupMenu(anchor) { add ->
    add("Search", null) { toggleSearch(true) }
    add("Share", null) { buildMarkdown()?.let { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, it), "Share")) } }
    add("Goto Line", null) { showGotoLine() }
    add("Syntax", null) { pick("Syntax", arrayOf("HTML / Anki Template", "CSS"), if (currentEditTab == EditTab.STYLING) 1 else 0) { codeEditor.setSyntaxMode(if (it == 1) CodeEditorView.SyntaxMode.CSS else CodeEditorView.SyntaxMode.HTML) } }
    add("Encoding", null) { showSnackbar("Encoding: UTF-8") }
    add("Visual Styles", null) { pick("Visual Styles", arrayOf("Light", "Dark"), if (dark) 1 else 0) { dark = it == 1; applyTheme() } }
    add("Statistics", null) { showStats() }
    add("Execute", null) { preview() }
    add("Print", null) { printCode() }
    add("Mini Toolbar", miniBar) { syncInset(s = !miniBar) }
    add("Word Wrap", wordWrap) { wordWrap = !wordWrap; codeEditor.setWordWrap(wordWrap) }
  }

  private fun pick(title: String, items: Array<String>, cur: Int, fn: (Int) -> Unit) =
    AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(items, cur) { d, w -> fn(w); d.dismiss() }.createUnified(this).show()

  private fun toggleSearch(force: Boolean? = null) {
    val show = force ?: !b.searchBar.isVisible; b.searchBar.isVisible = show
    if (show) { etSearch.requestFocus(); runSearch(etSearch.text?.toString().orEmpty()) }
    else { etSearch.setText(""); matches = emptyList(); matchIdx = -1; tvCount.text = "0/0"; codeEditor.findMatches("") }
  }

  private fun runSearch(q: String) {
    codeEditor.searchAsync(q) { found ->
      matches = found; matchIdx = if (found.isEmpty()) -1 else 0
      tvCount.text = if (found.isEmpty()) "0/0" else "第1/共${found.size}"
      if (matchIdx >= 0) codeEditor.setActiveMatch(0)
    }
  }

  private fun navSearch(d: Int) {
    if (matches.isEmpty()) return
    matchIdx = (matchIdx + d + matches.size) % matches.size
    tvCount.text = "第${matchIdx + 1}/共${matches.size}"; codeEditor.setActiveMatch(matchIdx)
  }

  private fun scheduleBgLint() {
    latestLint = null
    codeEditor.scheduleLint(currentEditTab == EditTab.STYLING, fieldNames) { latestLint = it }
  }

  private fun showGotoLine() {
    val input = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; hint = "1" }
    AlertDialog.Builder(this).setTitle("Goto Line").setView(input)
      .setPositiveButton(CommonString.dialog_ok) { _, _ -> input.text?.toString()?.toIntOrNull()?.let { codeEditor.gotoLine(it) } }
      .setNegativeButton(CommonString.dialog_cancel, null).createUnified(this).show()
  }

  private fun formatLint(pre: String, l: CodeEditorView.LintResult) = listOfNotNull(
    "${pre}Unclosed <div>: ${l.unclosedDivCount}".takeIf { l.unclosedDivCount > 0 },
    "${pre}Extra </div>: ${l.extraClosingDivCount}".takeIf { l.extraClosingDivCount > 0 },
    "${pre}Unknown fields: ${l.unknownFields.joinToString(", ")}".takeIf { l.unknownFields.isNotEmpty() },
  )

  private fun showStats() {
    val t = codeEditor.getCode(); val lines = if (t.isEmpty()) 0 else t.count { it == '\n' } + 1
    val words = t.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
    val lint = formatLint("", latestLint ?: CodeEditorView.checkTemplateIssues(t, currentEditTab == EditTab.STYLING, fieldNames)).ifEmpty { listOf("OK (0 issues)") }.joinToString("\n")
    AlertDialog.Builder(this).setTitle("Statistics")
      .setMessage("Lines: $lines\nWords: $words\nChars: ${t.length}\nBytes: ${t.toByteArray().size}\n\nLint:\n$lint")
      .setPositiveButton(CommonString.dialog_ok, null).createUnified(this).show()
  }

  private fun printCode() {
    val pm = getSystemService<PrintManager>() ?: return
    val name = tvName.text?.toString().orEmpty().ifEmpty { "Template" }
    val esc = codeEditor.getCode().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    printWv?.destroy()
    printWv = WebView(this).apply {
      webViewClient = object : WebViewClient() { override fun onPageFinished(v: WebView, u: String) { pm.print(name, v.createPrintDocumentAdapter(name), PrintAttributes.Builder().build()) } }
      loadDataWithBaseURL(null, "<pre style='font-family:monospace;white-space:pre-wrap;'>$esc</pre>", "text/html", "UTF-8", null)
    }
  }

  private fun copyMarkdown() {
    buildMarkdown()?.let { getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText("Card Template", it)); showSnackbar(getString(CommonString.copy_as_markdown)) }
  }

  internal fun buildMarkdown(): String? {
    val m = tempNoteType ?: return null; val t = m.getTemplate(selectedOrd)
    return "**Front template**\n```html\n${t.qfmt}\n```\n\n**Back template**\n```html\n${t.afmt}\n```\n\n**Styling**\n```css\n${m.css}\n```"
  }

  private fun sameNt(a: NotetypeJson, b: NotetypeJson) = a.toString() == b.toString()
  @CheckResult fun noteTypeHasChanged() = tempNoteType?.let { getColUnsafe.notetypes.get(noteTypeId)?.let { db -> !sameNt(db, it.notetype) } } == true
  private fun updateDiscard() { displayDiscardChangesCallback.isEnabled = noteTypeHasChanged() }
  private fun markDirty() { updateDiscard(); scheduleDraft() }

  private fun saveWithLint() {
    val t = curTmpl() ?: return
    val w = formatLint("Front: ", CodeEditorView.checkTemplateIssues(t.qfmt, false, fieldNames)) +
      formatLint("Back: ", CodeEditorView.checkTemplateIssues(t.afmt, false, fieldNames))
    if (w.isEmpty()) saveNoteTypeNow() else confirm(w.joinToString("\n"), "Template Warning", CommonString.save) { saveNoteTypeNow() }
  }

  @VisibleForTesting fun saveNoteTypeNow() {
    if (saving) return; val m = tempNoteType ?: return
    if (!noteTypeHasChanged()) { clearDraft(); Toast.makeText(this, "未检测到变更", Toast.LENGTH_SHORT).show(); finish(); return }
    saving = true
    launchCatchingTask {
      try { withProgress(CommonString.saving_model) { m.saveToDatabase() }; clearDraft(); setResult(RESULT_OK); Toast.makeText(this@CardTemplateEditor, "已保存", Toast.LENGTH_SHORT).show(); finish() }
      catch (e: Exception) { Timber.e(e, "Save failed"); showSnackbar(getString(CommonString.card_template_editor_save_error, e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.message ?: e.javaClass.simpleName)) }
      finally { saving = false }
    }
  }

  private fun preview() {
    val nt = tempNoteType?.notetype ?: return
    launchCatchingTask {
      val note = withCol { (if (noteId > 0) kotlin.runCatching { getNote(noteId) }.getOrNull() else null) ?: Note.fromNotetypeId(this@withCol, nt.id) }
      startActivity(ReviewerFragment.getTemplatePreviewIntent(this@CardTemplateEditor, TemplatePreviewerArguments(NotetypeFile(this@CardTemplateEditor, nt), note.fields, note.tags, id = note.id, ord = selectedOrd, fillEmpty = true)))
    }
  }

  @VisibleForTesting fun addCardTemplate() {
    val m = tempNoteType ?: return; if (!m.notetype.isStd) return
    val names = m.notetype.templates.map { it.name }.toSet(); var n = m.templateCount + 1; while ("Card $n" in names) n++
    val tmpl = Notetypes.newTemplate("Card $n").apply { qfmt = "{{${m.notetype.fieldsNames.firstOrNull().orEmpty()}}}"; afmt = "{{FrontSide}}\n\n<hr id=answer>\n\n" }
    launchCatchingTask {
      val cnt = withCol { countCardsCreatedBy(m.notetype, tmpl) }
      confirm(resources.getQuantityString(CommonPlurals.card_template_editor_confirm_add, cnt, cnt)) {
        withSyncCheck { m.notetype.templates.append(tmpl); m.addNewTemplate(); selectedOrd = m.templateCount - 1; rebuildTabs(); loadBuffer(); markDirty() }
      }
    }
  }

  private fun confirmFlip() = confirm(TR.cardTemplatesFlip()) { curTmpl()?.let { val q = it.qfmt; it.qfmt = it.afmt; it.afmt = q; loadBuffer(); markDirty() } }

  @VisibleForTesting fun deleteCardTemplate() {
    val m = tempNoteType ?: return
    if (m.templateCount < 2) { showSnackbar(getString(CommonString.card_template_editor_cant_delete)); return }
    val ord = selectedOrd; val name = m.getTemplate(ord).name
    if (CardTemplateNotetype.isOrdinalPendingAdd(m, ord)) { doDelete(ord); return }
    launchCatchingTask {
      val ids = withCol { notetypes.getCardIdsForNoteType(m.noteTypeId, m.getDeleteDbOrds(ord)) }
      if (ids == null) { AlertDialog.Builder(this@CardTemplateEditor).setTitle(CommonString.orphan_note_title).setMessage(CommonString.orphan_note_message).setPositiveButton(CommonString.dialog_ok, null).createUnified(this@CardTemplateEditor).show(); return@launchCatchingTask }
      confirm(resources.getQuantityString(CommonPlurals.card_template_editor_confirm_delete, ids.size, ids.size, name)) { withSyncCheck { doDelete(ord) } }
    }
  }

  private fun doDelete(ord: Int) {
    val m = tempNoteType ?: return; val kept = CardTemplates(JSONArray())
    for (i in 0 until m.templateCount) if (i != ord) kept.append(m.getTemplate(i))
    m.removeTemplate(ord); m.notetype.templates = kept; Notetypes._updateTemplOrds(m.notetype)
    selectedOrd = selectedOrd.coerceIn(0, (m.templateCount - 1).coerceAtLeast(0)); rebuildTabs(); loadBuffer(); markDirty()
  }

  private fun showRename() {
    val m = tempNoteType ?: return; val t = m.getTemplate(selectedOrd)
    RenameCardTypeDialog.showInstance(this, t.name, CardTypeName.fromString(t.name), m.notetype.templatesNames.map { CardTypeName.fromString(it) }) { t.name = it.value; rebuildTabs(); markDirty() }
  }

  @VisibleForTesting fun showRepositionDialog() {
    val m = tempNoteType ?: return; if (!canReposition()) return
    RepositionCardTemplateDialog.showInstance(this, m.templateCount) { pos ->
      val target = pos - 1; if (target != selectedOrd) withSyncCheck { repositionTemplate(selectedOrd, target) }
    }
  }

  @VisibleForTesting fun repositionTemplate(from: CardOrdinal, to: CardOrdinal) {
    val m = tempNoteType ?: return
    if (from == to || from !in 0 until m.templateCount || to !in 0 until m.templateCount) return
    saveCur(); val mt = tabToEdit.remove(from); val mc = tabToCur.remove(from)
    m.repositionTemplate(from, to); selectedOrd = to
    if (mt != null) tabToEdit[to] = mt; if (mc != null) tabToCur[to] = mc
    rebuildTabs(); loadBuffer(); markDirty()
  }

  private fun showDeckOverride() {
    val m = tempNoteType ?: return; if (!m.notetype.isStd) return
    startDeckSelection(title = getString(CommonString.card_template_editor_deck_override), templateEditorMessage = getString(CommonString.deck_override_explanation, m.getTemplate(selectedOrd).name), allowAll = false, allowFiltered = false)
  }

  private fun onDeckSelected(deck: SelectableDeck?) { curTmpl()?.jsonObject?.put("did", (deck as? SelectableDeck.Deck)?.deckId ?: JSONObject.NULL); markDirty() }
  private fun openBrowserAppearance() { curTmpl()?.let { browserLauncher.launch(CardTemplateBrowserAppearanceEditor.getIntentFromTemplate(this, it)) } }

  private fun restoreToDefault() {
    val m = tempNoteType ?: return
    confirm(TR.cardTemplatesRestoreToDefaultConfirmation(), TR.sentenceCase.restoreToDefault) {
      launchCatchingTask {
        undoableOp { notetypes.restoreNotetypeToStock(notetypeId { ntid = m.noteTypeId }, null) }; clearDraft()
        withCol { notetypes.get(m.noteTypeId) }?.let { fresh ->
          tempNoteType = CardTemplateNotetype(fresh.deepClone()); selectedOrd = selectedOrd.coerceIn(0, (fresh.templates.length() - 1).coerceAtLeast(0))
          rebuildTabs(); loadBuffer(); updateDiscard()
        }
        showSnackbar(TR.cardTemplatesRestoredToDefault())
      }
    }
  }

  private fun withSyncCheck(action: () -> Unit) {
    if (!getColUnsafe.schemaChanged()) try { getColUnsafe.modSchema(check = true) } catch (_: ConfirmModSchemaException) {
      ConfirmationDialog().apply { setArgs(getString(CommonString.full_sync_confirmation)); setConfirm(Runnable { getColUnsafe.modSchema(check = false); action() }) }.also { showDialogFragment(it) }
      return
    }
    action()
  }

  private fun draftFile() = File(cacheDir, "card_template_draft_${noteTypeId}.json")
  private fun scheduleDraft() { draftJob?.let { draftHandler.removeCallbacks(it) }; draftJob = Runnable { tempNoteType?.let { kotlin.runCatching { draftFile().writeText(it.notetype.toString()) } } }; draftHandler.postDelayed(draftJob!!, 600L) }
  private fun loadDraft(dbNt: NotetypeJson) = draftFile().takeIf { it.exists() }?.let { f -> kotlin.runCatching { NotetypeJson(JSONObject(f.readText())).takeIf { it.id == dbNt.id && !sameNt(it, dbNt) } }.getOrNull() }
  private fun clearDraft() { draftJob?.let { draftHandler.removeCallbacks(it) }; kotlin.runCatching { draftFile().delete() } }

  override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
    if (event.isCtrlPressed) when (keyCode) {
      KeyEvent.KEYCODE_S -> { saveWithLint(); return true }
      KeyEvent.KEYCODE_P -> { preview(); return true }
      KeyEvent.KEYCODE_F -> { toggleSearch(true); return true }
      KeyEvent.KEYCODE_G -> { showGotoLine(); return true }
      KeyEvent.KEYCODE_Z -> { codeEditor.undo(); return true }
      KeyEvent.KEYCODE_Y -> { codeEditor.redo(); return true }
    }
    return super.onKeyUp(keyCode, event)
  }

  override val shortcuts get() = ShortcutGroup(listOf(shortcut("Ctrl+S", CommonString.save), shortcut("Ctrl+P", CommonString.card_editor_preview_card)), CommonString.card_template_editor_group)

  companion object {
    const val EXTRA_NOTE_TYPE_ID = "modelId"; const val EXTRA_NOTE_ID = "noteId"; const val EXTRA_START_ORD_ID = "ordId"; const val NOT_FOUND_NOTE_TYPE = -1L
    private const val STATE_NOTE_TYPE_ID = "modelId"; private const val STATE_NOTE_ID = "noteId"; private const val STATE_ORD = "ord"; private const val STATE_TAB = "tab"; private const val STATE_FLAGS = "flags"; private const val GREEN = 0xFF22C55E.toInt()
    fun getIntent(context: Context, noteTypeId: NoteTypeId, noteId: NoteId? = null, ord: CardOrdinal? = null) =
      Intent(context, CardTemplateEditor::class.java).apply { putExtra(EXTRA_NOTE_TYPE_ID, noteTypeId); noteId?.let { putExtra(EXTRA_NOTE_ID, it) }; ord?.let { putExtra(EXTRA_START_ORD_ID, it) } }
  }
}

internal fun Collection.countCardsCreatedBy(notetype: NotetypeJson, template: BackendCardTemplate): Int {
  val ntCopy = notetype.deepClone(); notetypes.addTemplate(ntCopy, template); return notetypes.tmplUseCount(ntCopy, ntCopy.templates.length() - 1)
}
