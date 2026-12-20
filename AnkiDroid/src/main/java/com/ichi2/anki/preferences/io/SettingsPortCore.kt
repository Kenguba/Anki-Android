// SPDX-License-Identifier: GPL-3.0-or-later
package com.ichi2.anki.preferences.io

import android.annotation.SuppressLint
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import kotlin.reflect.KClass

object ForbiddenKeyFilter {
    private val TOKENS = setOf(
        "hkey", "username", "password", "token", "jwt", "secret", "cookie", "auth",
        "credential", "apikey", "customsyncuri", "customsynccertificate",
        "deckpath", "devicecornerradius", "analyticsoptin",
    )
    private val PREFIXES = listOf("cache.", "tmp.", "internal.", "sync_")
    val DEPRECATED_KEYS = setOf("showETA", "showTopbar", "newReviewerOptions", "useFixedPort", "reviewerPort") +
        listOf("classic", "modern").flatMap { p -> listOf("progress", "audio_play_buttons", "estimates").map { "${p}_study_show_$it" } }

    data class FilterResult(val allowed: Map<String, Any?>, val strippedKeys: List<String>)

    fun isForbidden(key: String): Boolean {
        val low = key.lowercase()
        return PREFIXES.any(low::startsWith) || low.replace("_", "").let { n -> TOKENS.any(n::contains) }
    }

    fun filterAllowed(entries: Map<String, Any?>): FilterResult {
        val ok = LinkedHashMap<String, Any?>()
        val cut = mutableListOf<String>()
        entries.forEach { (k, v) -> if (isForbidden(k)) cut += k else ok[k] = v }
        return FilterResult(ok, cut)
    }
}

data class SettingsSchemaRule(val expectedType: KClass<*>, val min: Double? = null, val max: Double? = null)

interface SettingsStoreAdapter {
    fun readAll(): Map<String, Any?>
    fun applyAtomic(updates: Map<String, Any?>, removals: Set<String> = emptySet()): Boolean
    fun knownKeys(): Set<String> = emptySet()
    fun schemaRules(): Map<String, SettingsSchemaRule> = emptyMap()
}

class SharedPreferencesStoreAdapter(
    private val prefs: SharedPreferences,
    private val knownKeySet: Set<String> = emptySet(),
    private val rules: Map<String, SettingsSchemaRule> = emptyMap(),
) : SettingsStoreAdapter {
    override fun readAll() = prefs.all.toMap()
    override fun knownKeys() = knownKeySet
    override fun schemaRules() = rules

    @SuppressLint("UseKtx")
    override fun applyAtomic(updates: Map<String, Any?>, removals: Set<String>): Boolean {
        val ed = prefs.edit()
        removals.forEach(ed::remove)
        for ((k, v) in updates) when (v) {
            null -> ed.remove(k)
            is Boolean -> ed.putBoolean(k, v)
            is Int -> ed.putInt(k, v)
            is Long -> ed.putLong(k, v)
            is Float -> ed.putFloat(k, v)
            is Double -> ed.putFloat(k, v.toFloat())
            is String -> ed.putString(k, v)
            is Set<*> -> ed.putStringSet(k, v.filterIsInstance<String>().toSet())
            else -> return false
        }
        return ed.commit()
    }
}

data class ExportResult(val json: String, val exportedCount: Int, val strippedCount: Int, val strippedKeys: List<String>)
data class ImportPreview(
    val validKeys: Map<String, Any>,
    val addedOrChangedCount: Int,
    val skippedUnknownKeys: List<String>,
    val strippedForbiddenKeys: List<String>,
    val errors: List<String>,
) {
    val isValid get() = errors.isEmpty()
}
data class CommitResult(val applied: Boolean, val appliedCount: Int, val strippedCount: Int, val rolledBack: Boolean = false, val errors: List<String> = emptyList())

class SettingsCodec(private val appId: String = APP_ID, private val clock: () -> String = { Instant.now().toString() }) {
    fun encode(entries: Map<String, Any?>): ExportResult {
        val f = ForbiddenKeyFilter.filterAllowed(entries)
        val obj = JSONObject()
        for ((k, v) in f.allowed) if (k !in ForbiddenKeyFilter.DEPRECATED_KEYS) when (v) {
            is Boolean, is Int, is Long, is String -> obj.put(k, v)
            is Float -> if (v.isFinite()) obj.put(k, v.toDouble())
            is Double -> if (v.isFinite()) obj.put(k, v)
            is Set<*> -> obj.put(k, JSONArray(v.filterIsInstance<String>().sorted()))
        }
        val env = JSONObject().put("schemaVersion", CURRENT_SCHEMA_VERSION).put("appId", appId).put("exportedAt", clock()).put("settings", obj)
        return ExportResult(env.toString(2), obj.length(), f.strippedKeys.size, f.strippedKeys)
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val APP_ID = "asia.jpedu.anki"
        const val LEGACY_APP_ID = "com.ichi2.anki"
        const val KEY_DECK_TIMER = "deck_timer"
    }
}

class SettingsValidator(private val expectedAppId: String = SettingsCodec.APP_ID) {
    fun preview(
        rawJson: String,
        current: Map<String, Any?>,
        knownKeys: Set<String> = emptySet(),
        rules: Map<String, SettingsSchemaRule> = emptyMap(),
    ): ImportPreview {
        val root = try { JSONObject(rawJson) } catch (e: JSONException) { return bad("Malformed JSON") }
        val errs = listOf("schemaVersion", "appId", "exportedAt", "settings").filterNot(root::has).map { "Missing $it" }.toMutableList()
        if (errs.isEmpty()) {
            if (root.opt("schemaVersion") != SettingsCodec.CURRENT_SCHEMA_VERSION) errs += "Bad schemaVersion"
            val a = root.opt("appId"); if (a != expectedAppId && (expectedAppId != SettingsCodec.APP_ID || a != SettingsCodec.LEGACY_APP_ID)) errs += "Bad appId"
            if ((root.opt("exportedAt") as? String).isNullOrBlank()) errs += "Bad exportedAt"
        }
        val setObj = root.opt("settings") as? JSONObject
        if (setObj == null) errs += "Bad settings"
        if (errs.isNotEmpty() || setObj == null) return bad(errs)

        val valid = LinkedHashMap<String, Any>()
        val unknown = mutableListOf<String>()
        val stripped = mutableListOf<String>()
        var changed = 0
        setObj.keys().forEach { k ->
            if (ForbiddenKeyFilter.isForbidden(k)) { stripped += k; return@forEach }
            if (k in ForbiddenKeyFilter.DEPRECATED_KEYS || (knownKeys.isNotEmpty() && k !in knownKeys)) { unknown += k; return@forEach }
            val v = decode(setObj.opt(k), current[k], rules[k]) ?: run { errs += "Bad value: $k"; return@forEach }
            val r = rules[k]
            if (r != null && v is Number && ((r.min != null && v.toDouble() < r.min) || (r.max != null && v.toDouble() > r.max))) {
                errs += "Out of range: $k"; return@forEach
            }
            valid[k] = v
            if (current[k] != v) changed++
        }
        return if (errs.isNotEmpty()) ImportPreview(emptyMap(), 0, unknown, stripped, errs)
        else ImportPreview(valid, changed, unknown, stripped, emptyList())
    }

    private fun decode(raw: Any?, existing: Any?, rule: SettingsSchemaRule?): Any? {
        val base: Any = when (raw) {
            null, JSONObject.NULL, is JSONObject -> return null
            is Boolean, is String, is Int, is Long -> raw
            is Number -> raw.toDouble().let { if (it.isFinite()) it.toFloat() else return null }
            is JSONArray -> (0 until raw.length()).mapTo(LinkedHashSet()) { raw.opt(it) as? String ?: return null }
            else -> return null
        }
        return when (val t = rule?.expectedType ?: existing?.let { it::class }) {
            null -> base
            Boolean::class -> base as? Boolean
            String::class -> base as? String
            Int::class -> (base as? Int) ?: (base as? Long)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
            Long::class -> (base as? Int)?.toLong() ?: base as? Long
            Float::class -> (base as? Number)?.toFloat()
            Set::class -> base as? Set<*>
            else -> base.takeIf(t::isInstance)
        }
    }

    private fun bad(msg: String) = bad(listOf(msg))
    private fun bad(errs: List<String>) = ImportPreview(emptyMap(), 0, emptyList(), emptyList(), errs)
}

/** 20-step adaptive incremental memento: DeltaEntry (<30%) vs FullSnapshot (>=30% / bulk). */
class AdaptiveSettingsMemento(private val maxSteps: Int = MAX_STEPS, private val deltaThreshold: Double = DELTA_THRESHOLD) {
    data class FieldDiff(val oldVal: Any?, val newVal: Any?)
    sealed interface MementoEntry {
        data class DeltaEntry(val changes: Map<String, FieldDiff>) : MementoEntry
        data class FullSnapshot(val before: Map<String, Any?>, val after: Map<String, Any?>) : MementoEntry
    }

    private val undoStack = ArrayDeque<MementoEntry>()
    private val redoStack = ArrayDeque<MementoEntry>()
    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()
    val undoCount get() = undoStack.size
    val redoCount get() = redoStack.size
    fun peekUndo(): MementoEntry? = undoStack.lastOrNull()
    fun clear() { undoStack.clear(); redoStack.clear() }

    fun record(before: Map<String, Any?>, after: Map<String, Any?>, forceFull: Boolean = false) {
        val cb = ForbiddenKeyFilter.filterAllowed(before).allowed
        val ca = ForbiddenKeyFilter.filterAllowed(after).allowed
        val keys = cb.keys + ca.keys
        if (keys.isEmpty()) return
        val diffs = keys.mapNotNull { k -> if (cb[k] != ca[k]) k to FieldDiff(cb[k], ca[k]) else null }.toMap()
        if (diffs.isEmpty()) return
        val entry = if (forceFull || diffs.size.toDouble() / keys.size >= deltaThreshold) MementoEntry.FullSnapshot(cb, ca) else MementoEntry.DeltaEntry(diffs)
        if (undoStack.size >= maxSteps) undoStack.removeFirst()
        undoStack.addLast(entry)
        redoStack.clear()
    }

    fun undo(store: SettingsStoreAdapter) = step(store, undoStack, redoStack, true)
    fun redo(store: SettingsStoreAdapter) = step(store, redoStack, undoStack, false)

    private fun step(store: SettingsStoreAdapter, from: ArrayDeque<MementoEntry>, to: ArrayDeque<MementoEntry>, isUndo: Boolean): Boolean {
        val entry = from.removeLastOrNull() ?: return false
        val upd = LinkedHashMap<String, Any?>()
        val rem = LinkedHashSet<String>()
        when (entry) {
            is MementoEntry.DeltaEntry -> entry.changes.forEach { (k, d) ->
                if (!ForbiddenKeyFilter.isForbidden(k)) { val v = if (isUndo) d.oldVal else d.newVal; if (v == null) rem += k else upd[k] = v }
            }
            is MementoEntry.FullSnapshot -> {
                val target = if (isUndo) entry.before else entry.after
                ForbiddenKeyFilter.filterAllowed(store.readAll()).allowed.keys.filter { it !in target }.forEach(rem::add)
                target.forEach { (k, v) -> if (!ForbiddenKeyFilter.isForbidden(k)) { if (v == null) rem += k else upd[k] = v } }
            }
        }
        return if (store.applyAtomic(upd, rem)) {
            if (to.size >= maxSteps) to.removeFirst(); to.addLast(entry); true
        } else { from.addLast(entry); false }
    }

    companion object {
        const val MAX_STEPS = 20
        const val DELTA_THRESHOLD = 0.30
    }
}

interface LocalSettingsCarrier {
    fun write(json: String): Result<Unit>
    fun read(): Result<String>
}

interface CloudSettingsCarrier {
    suspend fun upload(json: String): Result<Unit>
    suspend fun pull(): Result<String>
}

object NoOpCloudSettingsCarrier : CloudSettingsCarrier {
    override suspend fun upload(json: String) = Result.failure<Unit>(UnsupportedOperationException("Cloud carrier unconfigured"))
    override suspend fun pull() = Result.failure<String>(UnsupportedOperationException("Cloud carrier unconfigured"))
}

/** 4-entry single strategy pipeline: Local Export/Import + Cloud Backup/Import. */
class SettingsPortStrategy(
    private val store: SettingsStoreAdapter,
    val memento: AdaptiveSettingsMemento = AdaptiveSettingsMemento(),
    private val codec: SettingsCodec = SettingsCodec(),
    private val validator: SettingsValidator = SettingsValidator(),
    private val onApplied: () -> Unit = {},
) {
    fun exportToJson() = codec.encode(store.readAll())
    fun previewImport(rawJson: String) = validator.preview(rawJson, store.readAll(), store.knownKeys(), store.schemaRules())

    fun commitImport(preview: ImportPreview): CommitResult {
        if (!preview.isValid) return CommitResult(false, 0, preview.strippedForbiddenKeys.size, errors = preview.errors)
        val before = store.readAll()
        val safe = ForbiddenKeyFilter.filterAllowed(preview.validKeys)
        val stripped = preview.strippedForbiddenKeys.size + safe.strippedKeys.size
        val ok = try { store.applyAtomic(safe.allowed) } catch (_: Throwable) { false }
        if (!ok) {
            runCatching { store.applyAtomic(ForbiddenKeyFilter.filterAllowed(before).allowed) }
            return CommitResult(false, 0, stripped, rolledBack = true, errors = listOf("Atomic commit failed"))
        }
        memento.record(before, store.readAll(), forceFull = true)
        onApplied()
        return CommitResult(true, safe.allowed.size, stripped)
    }

    fun exportLocal(c: LocalSettingsCarrier) = exportToJson().let { r -> c.write(r.json).map { r } }
    fun previewLocalImport(c: LocalSettingsCarrier) = c.read().map(::previewImport)
    fun importLocal(c: LocalSettingsCarrier) = previewLocalImport(c).map(::commitImport)
    suspend fun backupToCloud(c: CloudSettingsCarrier) = exportToJson().let { r -> c.upload(r.json).map { r } }
    suspend fun previewCloudImport(c: CloudSettingsCarrier) = c.pull().map(::previewImport)
    suspend fun importFromCloud(c: CloudSettingsCarrier) = previewCloudImport(c).map(::commitImport)
    fun undo() = memento.undo(store).also { if (it) onApplied() }
    fun redo() = memento.redo(store).also { if (it) onApplied() }
}

object SettingsPortRegistry {
    val sharedMemento = AdaptiveSettingsMemento()
    @Volatile var cloudCarrier: CloudSettingsCarrier = NoOpCloudSettingsCarrier
}
