// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences.io

import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.TypedValue
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isNotEmpty
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.ichi2.anki.CommonString
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.utils.CollectionPreferences as CP
import com.ichi2.utils.openInputStreamSafe
import com.ichi2.utils.show
import kotlinx.coroutines.launch
import android.R.attr as A
import android.widget.LinearLayout.LayoutParams as Lp
import androidx.activity.result.contract.ActivityResultContracts as Arc
import com.ichi2.anki.R.drawable as D
import com.ichi2.anki.R.string as T
import com.ichi2.anki.common.style.ShareStyleTokens as S

class SettingsPortUi(private val host: Fragment) {
    private val ctx get() = host.requireContext()
    private var tv: Boolean? = null
    private val st by lazy {
        val b = SharedPreferencesStoreAdapter(Prefs.sharedPrefs); val k = SettingsCodec.KEY_DECK_TIMER
        SettingsPortStrategy(object : SettingsStoreAdapter by b {
            override fun readAll() = b.readAll().let { m -> tv?.let { m + (k to it) } ?: m }
            override fun applyAtomic(updates: Map<String, Any?>, removals: Set<String>) = b.applyAtomic(updates - k, removals)
        }, SettingsPortRegistry.sharedMemento)
    }
    private val createDoc = host.registerForActivityResult(Arc.CreateDocument("application/json")) { u -> if (u != null) io { exp(st.exportLocal(saf(u)), T.sio_io_err) } }
    private val openDoc = host.registerForActivityResult(Arc.OpenDocument()) { u -> if (u != null) io { st.previewLocalImport(saf(u)).fold(::showPreview) { msg(T.sio_io_err) } } }

    fun openMenu() {
        val c = ctx
        val m = st.memento
        val d = c.resources.displayMetrics.density

        fun dp(v: Int) = (v * d).toInt()

        val pd = dp(S.PD_16)
        val p12 = dp(S.SP_12)
        val p8 = dp(S.SP_8)
        val p4 = dp(S.SP_4)
        val ic = dp(S.IC_24)
        val tf = S.semiboldTypeface()
        val tx = S.clTx(c)
        val tx2 = S.clTx2(c)
        val bg = S.clCard2(c).takeIf { it != S.clDialog(c) } ?: S.clCard(c)
        var dlg: AlertDialog? = null

        fun col() = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

        fun mw() = Lp(-1, -2)

        fun View.bg(id: Int) {
            TypedValue().also { c.theme.resolveAttribute(id, it, true) }.resourceId.takeIf { it != 0 }?.let(::setBackgroundResource)
        }

        fun tv(t: String, sp: Float, b: Boolean = true) =
            TextView(c).also {
                it.text = t
                it.textSize = sp
                it.setTextColor(if (b) tx else tx2)
                if (b) it.typeface = tf
            }

        val root = col().apply { setPadding(pd, pd, pd, pd) }
        val hdr = LinearLayout(c).apply { gravity = 16 }
        hdr.setPadding(0, 0, 0, p12)
        val hTxt = col().apply {
            addView(tv(s(T.sio_title), S.FS_17))
            addView(tv(s(T.sio_subtitle), S.FS_CAP, false), mw().apply { topMargin = dp(S.SP_2) })
        }
        hdr.addView(hTxt, mw())
        root.addView(hdr, mw())

        val body = col()
        val sw = S.widgetStrokeWidthPx(c)

        fun card(top: Int = p12): LinearLayout {
            val g = col()
            g.clipToOutline = true
            val gd = GradientDrawable()
            gd.cornerRadius = S.RD_16 * d
            gd.setColor(bg)
            if (sw > 0) gd.setStroke(sw, S.widgetStrokeColor(c))
            g.background = gd
            body.addView(g, mw().apply { if (body.isNotEmpty()) topMargin = top })
            return g
        }

        fun LinearLayout.row(icon: Int, title: String, sub: Int, on: Boolean = true, fn: () -> Unit) {
            if (isNotEmpty()) addView(View(c).apply { setBackgroundColor(S.clLn(c)) }, Lp(-1, S.bd05Px(c)).apply { setMargins(dp(S.HT_56), 0, pd, 0) })
            val r = LinearLayout(c)
            r.gravity = 16
            r.minimumHeight = dp(S.HT_56)
            r.setPadding(pd, p12, pd, p12)
            r.isEnabled = on
            r.alpha = if (on) 1f else S.OP_DIS
            if (on) {
                r.bg(A.selectableItemBackground)
                r.setOnClickListener { dlg?.dismiss().also { fn() } }
            }
            val iv = ImageView(c)
            iv.setImageResource(icon)
            iv.setColorFilter(if (on) S.clPri(c) else tx2)
            r.addView(iv, Lp(ic, ic).apply { marginEnd = pd })
            val t = col()
            t.addView(tv(title, S.FS_16))
            t.addView(tv(s(if (on) sub else T.sio_no_hist), S.FS_CAP, false))
            r.addView(t, Lp(0, -2, 1f))
            addView(r, mw())
        }

        val cc = SettingsPortRegistry.cloudCarrier
        var g = card()
        g.row(D.ic_export_file, s(T.sio_local_exp), T.sio_le_s) { createDoc.launch("ankidroid-settings.json") }
        g.row(D.ic_file_download_white, s(T.sio_local_imp), T.sio_li_s) { openDoc.launch(arrayOf("application/json", "text/plain")) }
        g = card()
        g.row(D.ic_baseline_backup_24, s(T.sio_cloud_exp), T.sio_ce_s) { io { exp(st.backupToCloud(cc), T.sio_cloud_na) } }
        g.row(D.ic_backup_restore, s(T.sio_cloud_imp), T.sio_ci_s) { io { st.previewCloudImport(cc).fold(::showPreview) { msg(T.sio_cloud_na) } } }
        val u = m.undoCount
        val re = m.redoCount
        body.addView(tv(s(T.sio_hist_hdr), S.FS_CAP, false), mw().apply { setMargins(p4, p12, p4, p8) })
        g = card(0)
        g.row(D.ic_undo_2, s(T.sio_undo, u), T.sio_un_s, u > 0) { msg(if (st.undo()) T.sio_undo_ok else T.sio_no_hist) }
        g.row(D.ic_redo_2, s(T.sio_redo, re), T.sio_re_s, re > 0) { msg(if (st.redo()) T.sio_redo_ok else T.sio_no_hist) }
        val sv = ScrollView(c).apply { isVerticalScrollBarEnabled = false }
        sv.addView(body, mw())
        root.addView(sv, mw())
        dlg = AlertDialog.Builder(c).show { setView(root) }
    }

    private fun showPreview(p: ImportPreview) {
        if (!p.isValid) return msg(T.sio_invalid, p.errors.firstOrNull().orEmpty())
        AlertDialog.Builder(ctx).show {
            setTitle(T.sio_preview_title)
            setMessage(s(T.sio_preview_msg, p.addedOrChangedCount, p.skippedUnknownKeys.size, p.strippedForbiddenKeys.size))
            setPositiveButton(CommonString.dialog_ok) { _, _ ->
                io {
                    val r = st.commitImport(p)
                    if (r.applied) { (p.validKeys[SettingsCodec.KEY_DECK_TIMER] as? Boolean)?.let { runCatching { CP.timer(it) } }; msg(T.sio_import_ok, r.appliedCount) }
                    else msg(T.sio_invalid, r.errors.firstOrNull().orEmpty())
                }
            }
            setNegativeButton(CommonString.dialog_cancel, null)
        }
    }

    private fun exp(r: Result<ExportResult>, err: Int) = r.fold({ msg(T.sio_export_ok, it.exportedCount, it.strippedCount) }, { msg(err) })

    private fun io(fn: suspend () -> Unit) = host.viewLifecycleOwner.lifecycleScope.launch { tv = runCatching { CP.timer() }.getOrNull(); fn() }

    private fun s(id: Int, vararg a: Any) = host.getString(id, *a)

    private fun msg(id: Int, vararg a: Any) {
        host.showSnackbar(if (a.isEmpty()) host.getString(id) else s(id, *a))
    }

    private fun saf(u: Uri) =
        object : LocalSettingsCarrier {
            override fun write(json: String) = runCatching { ctx.contentResolver.openOutputStream(u)!!.bufferedWriter().use { it.write(json) } }

            override fun read() = runCatching { ctx.contentResolver.openInputStreamSafe(u)!!.bufferedReader().use { it.readText() } }
        }
}
