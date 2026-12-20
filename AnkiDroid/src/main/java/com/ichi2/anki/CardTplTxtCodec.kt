// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.util.Base64
import anki.import_export.ExportLimit
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.common.utils.android.showThemedToast
import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.libanki.NotetypeJson
import java.io.File

internal const val CARD_TPL_HDR = "#anki-card-tpl:1"
private const val TPL_PFX = "#tpl:"
private val STRIP_HTML = Regex("<(?!img\\b)[^>]+>", RegexOption.IGNORE_CASE)
private val UNESC_RX = Regex("\\\\([\\\\tnr])")

internal fun isCardTplTxt(path: String): Boolean =
    runCatching { File(path).bufferedReader().use { it.readLine() == CARD_TPL_HDR } }.getOrDefault(false)

internal fun escTpl(s: String): String =
    s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")

internal fun unescTpl(s: String): String =
    UNESC_RX.replace(s) {
        when (it.groupValues[1][0]) {
            '\\' -> "\\"
            't' -> "\t"
            'n' -> "\n"
            else -> "\r"
        }
    }

internal fun Collection.exportCardsTplTxt(path: String, withHtml: Boolean, limit: ExportLimit) {
    fun qIn(col: String, ids: List<Long>) =
        if (ids.isEmpty()) emptyList() else db.queryLongList("select id from cards where $col in (${ids.joinToString(",")})")
    val cids =
        when {
            limit.hasCardIds() -> limit.cardIds.cidsList
            limit.hasNoteIds() -> qIn("nid", limit.noteIds.noteIdsList)
            limit.hasDeckId() -> qIn("did", decks.deckAndChildIds(limit.deckId))
            else -> db.queryLongList("select id from cards")
        }
    val seenNids = HashSet<Long>(cids.size)
    val tplIdx = LinkedHashMap<Long, Int>()
    val tplJson = ArrayList<String>()
    val deckCache = HashMap<Long, String>()
    val tmp = File("$path.tmp")
    try {
        tmp.bufferedWriter().use { w ->
            for (cid in cids) {
                val c = getCard(cid)
                if (!seenNids.add(c.nid)) continue
                val n = c.note(this)
                val nt = n.notetype
                val ti = tplIdx.getOrPut(nt.id) { tplJson.add(nt.jsonObject.toString()); tplJson.size - 1 }
                val dn = deckCache.getOrPut(c.did) { decks.name(c.did) }
                w.write("$ti\t${escTpl(dn)}\t${escTpl(n.stringTags(this))}")
                for (f in n.fields) {
                    w.write("\t")
                    w.write(escTpl(if (withHtml) f else STRIP_HTML.replace(f, "")))
                }
                w.write("\n")
            }
        }
        File(path).bufferedWriter().use { out ->
            out.write("$CARD_TPL_HDR\n")
            tplJson.forEachIndexed { idx, json ->
                out.write("$TPL_PFX$idx\t${Base64.encodeToString(json.toByteArray(), Base64.NO_WRAP)}\n")
            }
            tmp.bufferedReader().use { it.copyTo(out) }
        }
    } finally {
        tmp.delete()
    }
}

internal fun Collection.importCardsTplTxt(path: String): Int {
    val tpls = HashMap<Int, NotetypeJson>()
    val deckCache = HashMap<String, Long>()
    var added = 0
    File(path).bufferedReader().use { r ->
        require(r.readLine() == CARD_TPL_HDR) { "Invalid card template txt header" }
        r.forEachLine { line ->
            if (line.startsWith(TPL_PFX)) {
                val tab = line.indexOf('\t')
                if (tab > TPL_PFX.length) {
                    val idx = line.substring(TPL_PFX.length, tab).toInt()
                    val nt = NotetypeJson(String(Base64.decode(line.substring(tab + 1), Base64.DEFAULT)))
                    val ex = notetypes.byName(nt.name)
                    tpls[idx] =
                        ex?.takeIf { it.fieldsNames == nt.fieldsNames && it.templatesNames == nt.templatesNames && it.css == nt.css }
                            ?: nt.apply { id = 0L; notetypes.add(this) }
                }
            } else if (line.isNotEmpty()) {
                val cols = line.split('\t')
                val nt = if (cols.size >= 4) cols[0].toIntOrNull()?.let(tpls::get) else null
                if (nt != null) {
                    val dn = unescTpl(cols[1])
                    val did = deckCache.getOrPut(dn) { decks.id(dn) }
                    val note = newNote(nt)
                    for (i in 0 until minOf(note.fields.size, cols.size - 3)) {
                        note.fields[i] = unescTpl(cols[i + 3])
                    }
                    note.setTagsFromStr(this, unescTpl(cols[2]))
                    added += addNote(note, did).count
                }
            }
        }
    }
    return added
}

internal fun AnkiActivity.importCardTplTxt(path: String) {
    launchCatchingTask {
        val n = withProgress { withCol { importCardsTplTxt(path) } }
        showThemedToast(this@importCardTplTxt, TR.importingCardsAdded(n), true)
    }
}
