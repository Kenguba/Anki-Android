// SPDX-License-Identifier: GPL-3.0-or-later
package com.ichi2.anki.preferences.io

import android.annotation.SuppressLint
import android.content.SharedPreferences
import com.ichi2.anki.drawer.TouchZoneConfig as Tz
import com.ichi2.anki.drawer.TouchZonePage
import com.ichi2.anki.settings.enums.DrawerMode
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
data class ImportPreview(val validKeys: Map<String, Any>, val addedOrChangedCount: Int, val skippedUnknownKeys: List<String>, val strippedForbiddenKeys: List<String>, val errors: List<String>) {
    val isValid get() = errors.isEmpty()
}
data class CommitResult(val applied: Boolean, val appliedCount: Int, val strippedCount: Int, val rolledBack: Boolean = false, val errors: List<String> = emptyList())

class SettingsCodec(private val appId: String = APP_ID, private val clock: () -> String = { Instant.now().toString() }) {
    fun encode(entries: Map<String, Any?>): ExportResult {
        val f = ForbiddenKeyFilter.filterAllowed(entries)
        val drw = JSONObject(); val gen = JSONObject()
        var cnt = 0
        for ((k, v) in f.allowed) if (k !in ForbiddenKeyFilter.DEPRECATED_KEYS) {
            val d = if (isDrawerKey(k)) drw else gen
            when (v) {
                is Boolean, is Int, is Long, is String -> { d.put(k, v); cnt++ }
                is Float -> if (v.isFinite()) { d.put(k, v.toDouble()); cnt++ }
                is Double -> if (v.isFinite()) { d.put(k, v); cnt++ }
                is Set<*> -> { d.put(k, JSONArray(v.filterIsInstance<String>().sorted())); cnt++ }
            }
        }
        val set = JSONObject()
        if (drw.length() > 0) set.put("drawer", drw)
        if (gen.length() > 0) set.put("general", gen)
        val env = JSONObject().put("schemaVersion", CURRENT_SCHEMA_VERSION).put("appId", appId).put("exportedAt", clock()).put("settings", set)
        return ExportResult(env.toString(2), cnt, f.strippedKeys.size, f.strippedKeys)
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val APP_ID = "asia.jpedu.anki"
        const val LEGACY_APP_ID = "com.ichi2.anki"
        const val JMAIL_APP_ID = "asia.jpedu.mail"
        const val KEY_DECK_TIMER = "deck_timer"
        const val PAGE_PFX = "edgeTouchPageRatioOverrides_"
        val DRAWER_KEYS = setOf(
            Tz.PREF_NAV_MODE, "navigationDrawerRatioFullPage", "navigationDrawerRatioOverlay", "navigationDrawerRatioPush",
            Tz.PREF_OV_PRESET, Tz.PREF_OV_SCALE, Tz.PREF_OV_MASK,
            "drawerScaleFullPage", "drawerScalePush", "drawerMaskFullPage", "drawerMaskPush",
            Tz.PREF_GLOBAL_PERCENT, Tz.PREF_SENSITIVITY, Tz.PREF_DAMPING, Tz.PREF_STIFFNESS,
        )
        fun isDrawerKey(k: String) = k in DRAWER_KEYS || k.startsWith(PAGE_PFX)
    }
}

class SettingsValidator(private val expectedAppId: String = SettingsCodec.APP_ID) {
    fun preview(rawJson: String, current: Map<String, Any?>, knownKeys: Set<String> = emptySet(), rules: Map<String, SettingsSchemaRule> = emptyMap()): ImportPreview {
        val root = try { JSONObject(rawJson) } catch (_: JSONException) { return bad("Malformed JSON") }
        val errs = listOf("schemaVersion", "appId", "exportedAt", "settings").filterNot(root::has).map { "Missing $it" }.toMutableList()
        val appId = root.opt("appId") as? String
        if (errs.isEmpty()) {
            if (root.opt("schemaVersion") != SettingsCodec.CURRENT_SCHEMA_VERSION) errs += "Bad schemaVersion"
            if (appId != expectedAppId && (expectedAppId != SettingsCodec.APP_ID || (appId != SettingsCodec.LEGACY_APP_ID && appId != SettingsCodec.JMAIL_APP_ID))) errs += "Bad appId"
            val ts = root.opt("exportedAt") as? String
            if (ts.isNullOrBlank() || runCatching { Instant.parse(ts) }.isFailure) errs += "Bad exportedAt"
        }
        val setObj = root.opt("settings") as? JSONObject ?: return bad(errs + "Bad settings")
        if (errs.isNotEmpty()) return bad(errs)

        val valid = LinkedHashMap<String, Any>(); val unknown = mutableListOf<String>(); val stripped = mutableListOf<String>()
        var changed = 0
        val crossApp = appId == SettingsCodec.JMAIL_APP_ID

        fun accept(k: String, raw: Any?, inDrawer: Boolean) {
            if (ForbiddenKeyFilter.isForbidden(k)) { stripped += k; return }
            if (k in ForbiddenKeyFilter.DEPRECATED_KEYS) { unknown += k; return }
            if (k.startsWith(SettingsCodec.PAGE_PFX) && k.removePrefix(SettingsCodec.PAGE_PFX) !in ANKI_PAGES) { unknown += k; return }
            if (knownKeys.isNotEmpty() && k !in knownKeys && !inDrawer) { unknown += k; return }
            if (inDrawer || SettingsCodec.isDrawerKey(k)) {
                val cv = clampDrawer(k, raw) ?: run { unknown += k; return }
                valid[k] = cv; if (current[k] != cv) changed++; return
            }
            val v = decode(raw, current[k], rules[k]) ?: run { errs += "Bad value: $k"; return }
            val r = rules[k]
            if (r != null && v is Number && ((r.min != null && v.toDouble() < r.min) || (r.max != null && v.toDouble() > r.max))) { errs += "Out of range: $k"; return }
            valid[k] = v; if (current[k] != v) changed++
        }

        if (isGrouped(setObj)) {
            setObj.keys().forEach { g ->
                val obj = setObj.optJSONObject(g) ?: return@forEach
                if ((crossApp && g != "drawer") || (g != "drawer" && g != "general")) { unknown += g; return@forEach }
                obj.keys().forEach { k -> accept(k, obj.opt(k), g == "drawer") }
            }
        } else if (!crossApp) {
            setObj.keys().forEach { k ->
                if (k == "navigationDrawerRatios") {
                    val m = (setObj.opt(k) as? JSONObject) ?: runCatching { JSONObject(setObj.optString(k)) }.getOrNull()
                    if (m != null) LEGACY_RATIOS.forEach { (mk, fk) -> if (m.has(mk)) accept(fk, m.opt(mk), true) } else unknown += k
                } else accept(LEGACY_KEYS[k] ?: k, setObj.opt(k), k in LEGACY_KEYS)
            }
        }
        return if (errs.isNotEmpty()) ImportPreview(emptyMap(), 0, unknown, stripped, errs) else ImportPreview(valid, changed, unknown, stripped, emptyList())
    }

    private fun isGrouped(s: JSONObject): Boolean {
        var any = false
        s.keys().forEach { k -> if (s.opt(k) is JSONObject) any = true else return false }
        return any
    }

    private fun num(v: Any?) = (v as? Number)?.toDouble()?.takeIf { it.isFinite() }?.toInt()
    private fun fl(v: Any?) = (v as? Number)?.toFloat() ?: Float.NaN

    private fun clampDrawer(k: String, raw: Any?): Any? {
        if (raw == null || raw === JSONObject.NULL || raw is JSONObject || raw is JSONArray) return null
        return when {
            k == Tz.PREF_NAV_MODE -> DrawerMode.fromKeyOrLegacy(raw as? String).key
            k == "navigationDrawerRatioFullPage" || k == "navigationDrawerRatioOverlay" || k == "navigationDrawerRatioPush" -> {
                val def = if (k.endsWith("FullPage")) 100 else 90
                num(raw)?.let { if (it == 0) def else it.coerceIn(1, 100) } ?: def
            }
            k == Tz.PREF_OV_PRESET -> if (raw == Tz.P_DEEP) Tz.P_DEEP else Tz.P_SHALLOW
            k == Tz.PREF_OV_SCALE -> Tz.clampScale(fl(raw))
            k == Tz.PREF_OV_MASK -> Tz.clampMask(fl(raw))
            k == "drawerScaleFullPage" || k == "drawerScalePush" -> Tz.clampScale(fl(raw), Tz.PLAIN.overlayScale)
            k == "drawerMaskFullPage" || k == "drawerMaskPush" -> Tz.clampMask(fl(raw), Tz.PLAIN.overlayMask)
            k == Tz.PREF_GLOBAL_PERCENT -> Tz.clampPercent(num(raw) ?: Tz.DEFAULT_ZONE_PERCENT)
            k == Tz.PREF_SENSITIVITY -> Tz.clampSensitivity(num(raw) ?: Tz.DEFAULT_SENSITIVITY)
            k == Tz.PREF_DAMPING -> Tz.clampDamping(fl(raw))
            k == Tz.PREF_STIFFNESS -> Tz.clampStiffness(fl(raw))
            k.startsWith(SettingsCodec.PAGE_PFX) -> num(raw)?.let(Tz::clampPercent)
            else -> null
        }
    }

    private fun decode(raw: Any?, existing: Any?, rule: SettingsSchemaRule?): Any? {
        val base: Any = when (raw) {
            null, JSONObject.NULL, is JSONObject -> return null
            is Boolean, is String, is Int, is Long -> raw
            is Number -> raw.toDouble().let { if (it.isFinite()) it.toFloat() else return null }
            is JSONArray -> (0 until raw.length()).mapTo(LinkedHashSet()) { raw.opt(it) as? String ?: return null }
            else -> return null
        }
        return when (val t = rule?.expectedType ?: if (existing is Set<*>) Set::class else existing?.let { it::class }) {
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

    companion object {
        private val ANKI_PAGES = TouchZonePage.entries.mapTo(HashSet()) { it.key }
        private val LEGACY_RATIOS = listOf("full_page" to "navigationDrawerRatioFullPage", "overlay" to "navigationDrawerRatioOverlay", "push" to "navigationDrawerRatioPush")
        private val LEGACY_KEYS = mapOf("ds_full_page" to "drawerScaleFullPage", "ds_push" to "drawerScalePush", "dm_full_page" to "drawerMaskFullPage", "dm_push" to "drawerMaskPush")
    }
}

interface LocalSettingsCarrier { fun write(json: String): Result<Unit>; fun read(): Result<String> }
interface CloudSettingsCarrier { suspend fun upload(json: String): Result<Unit>; suspend fun pull(): Result<String> }

object NoOpCloudSettingsCarrier : CloudSettingsCarrier {
    override suspend fun upload(json: String) = Result.failure<Unit>(UnsupportedOperationException("Cloud carrier unconfigured"))
    override suspend fun pull() = Result.failure<String>(UnsupportedOperationException("Cloud carrier unconfigured"))
}

/** 4-entry single strategy pipeline: Local Export/Import + Cloud Backup/Import. */
class SettingsPortStrategy(
    private val store: SettingsStoreAdapter,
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
        onApplied()
        return CommitResult(true, safe.allowed.size, stripped)
    }

    fun exportLocal(c: LocalSettingsCarrier) = exportToJson().let { r -> c.write(r.json).map { r } }
    fun previewLocalImport(c: LocalSettingsCarrier) = c.read().map(::previewImport)
    fun importLocal(c: LocalSettingsCarrier) = previewLocalImport(c).map(::commitImport)
    suspend fun backupToCloud(c: CloudSettingsCarrier) = exportToJson().let { r -> c.upload(r.json).map { r } }
    suspend fun previewCloudImport(c: CloudSettingsCarrier) = c.pull().map(::previewImport)
    suspend fun importFromCloud(c: CloudSettingsCarrier) = previewCloudImport(c).map(::commitImport)
}

object SettingsPortRegistry {
    @Volatile var cloudCarrier: CloudSettingsCarrier = NoOpCloudSettingsCarrier
}
