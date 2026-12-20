// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences.io

import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsPortTest {
    private class InMemoryStore(
        initial: Map<String, Any?> = emptyMap(),
        private val known: Set<String> = emptySet(),
        private val rules: Map<String, SettingsSchemaRule> = emptyMap(),
        var failNextCommit: Boolean = false,
    ) : SettingsStoreAdapter {
        val data = LinkedHashMap(initial)

        override fun readAll(): Map<String, Any?> = LinkedHashMap(data)

        override fun knownKeys(): Set<String> = known

        override fun schemaRules(): Map<String, SettingsSchemaRule> = rules

        override fun applyAtomic(
            updates: Map<String, Any?>,
            removals: Set<String>,
        ): Boolean {
            if (failNextCommit) {
                failNextCommit = false
                return false
            }
            removals.forEach(data::remove)
            for ((k, v) in updates) {
                if (v == null) data.remove(k) else data[k] = v
            }
            return true
        }
    }

    private class MemoryLocalCarrier(
        var payload: String = "",
    ) : LocalSettingsCarrier {
        override fun write(json: String): Result<Unit> = runCatching { payload = json }

        override fun read(): Result<String> = runCatching { payload }
    }

    private class MemoryCloudCarrier(
        var payload: String = "",
    ) : CloudSettingsCarrier {
        override suspend fun upload(json: String): Result<Unit> = runCatching { payload = json }

        override suspend fun pull(): Result<String> = runCatching { payload }
    }

    @Test
    fun `json envelope round-trip preserves all supported types and metadata`() {
        val srcStore =
            InMemoryStore(
                mapOf(
                    "drawerMode" to "push",
                    "cardZoom" to 120,
                    "lastSyncDurationMs" to 5_000_000_000L,
                    "fontScale" to 1.25f,
                    "nightMode" to true,
                    "pinnedTags" to setOf("vocab", "jlpt"),
                ),
            )
        val codec = SettingsCodec(clock = { "2026-12-12T08:00:00Z" })
        val exporter = SettingsPortStrategy(srcStore, codec = codec)
        val exported = exporter.exportToJson()

        val root = JSONObject(exported.json)
        assertEquals(4, root.length())
        assertEquals(SettingsCodec.CURRENT_SCHEMA_VERSION, root.getInt("schemaVersion"))
        assertEquals(SettingsCodec.APP_ID, root.getString("appId"))
        assertEquals("2026-12-12T08:00:00Z", root.getString("exportedAt"))
        assertEquals(6, exported.exportedCount)
        assertEquals(0, exported.strippedCount)

        val dstStore = InMemoryStore(mapOf("drawerMode" to "full_page", "untouchedDefault" to "keep"))
        val importer = SettingsPortStrategy(dstStore, codec = codec)
        val preview = importer.previewImport(exported.json)
        assertTrue(preview.isValid)
        assertEquals(6, preview.addedOrChangedCount)

        val committed = importer.commitImport(preview)
        assertTrue(committed.applied)
        assertEquals("push", dstStore.data["drawerMode"])
        assertEquals(120, dstStore.data["cardZoom"])
        assertEquals(5_000_000_000L, dstStore.data["lastSyncDurationMs"])
        assertEquals(1.25f, dstStore.data["fontScale"])
        assertEquals(true, dstStore.data["nightMode"])
        assertEquals(setOf("vocab", "jlpt"), dstStore.data["pinnedTags"])
        assertEquals("keep", dstStore.data["untouchedDefault"])
    }

    @Test
    fun `forbidden keys and prefixes are stripped on both export and import`() {
        val forbiddenKeys =
            listOf(
                "hkey",
                "username",
                "password",
                "authToken",
                "jwt",
                "clientSecret",
                "sessionCookie",
                "oauthState",
                "userCredential",
                "apiKey",
                "customSyncUri",
                "customSyncCertificate",
                "deckPath",
                "deviceCornerRadius",
                "analyticsOptIn",
                "analytics_opt_in_v2",
                "cache.decks",
                "tmp.scratch",
                "internal.flag",
                "sync_last_time",
            )
        val initial = LinkedHashMap<String, Any?>()
        initial["drawerMode"] = "overlay"
        forbiddenKeys.forEach { initial[it] = "secret_$it" }

        val srcStore = InMemoryStore(initial)
        val strategy = SettingsPortStrategy(srcStore)
        val exported = strategy.exportToJson()

        assertEquals(1, exported.exportedCount)
        assertEquals(forbiddenKeys.size, exported.strippedCount)
        val exportedSettings = JSONObject(exported.json).getJSONObject("settings")
        assertTrue(exportedSettings.has("drawerMode"))
        forbiddenKeys.forEach { assertFalse(exportedSettings.has(it), "Leaked forbidden key: $it") }

        // Craft malicious import JSON containing all forbidden keys + 1 valid key
        val maliciousSettings = JSONObject().put("drawerMode", "push")
        forbiddenKeys.forEach { maliciousSettings.put(it, "evil_$it") }
        val maliciousJson =
            JSONObject()
                .put("schemaVersion", 1)
                .put("appId", SettingsCodec.APP_ID)
                .put("exportedAt", "2026-12-12T08:00:00Z")
                .put("settings", maliciousSettings)
                .toString()

        val preview = strategy.previewImport(maliciousJson)
        assertTrue(preview.isValid)
        assertEquals(forbiddenKeys.size, preview.strippedForbiddenKeys.size)
        assertEquals(setOf("drawerMode"), preview.validKeys.keys)

        val res = strategy.commitImport(preview)
        assertTrue(res.applied)
        assertEquals("push", srcStore.data["drawerMode"])
        forbiddenKeys.forEach { assertEquals("secret_$it", srcStore.data[it], "Overwrote forbidden key: $it") }
    }

    @Test
    fun `malformed json, bad schemaVersion, bad appId, type mismatch, range error, and commit failure are atomically rejected`() {
        val rules = mapOf("cardZoom" to SettingsSchemaRule(Int::class, min = 50.0, max = 300.0))
        val store =
            InMemoryStore(
                initial = mapOf("drawerMode" to "overlay", "cardZoom" to 100, "nightMode" to false),
                known = setOf("drawerMode", "cardZoom", "nightMode"),
                rules = rules,
            )
        val strategy = SettingsPortStrategy(store)
        val baseline = store.readAll()

        // 1. Malformed JSON
        assertFalse(strategy.previewImport("{not json").isValid)
        // 2. Missing required envelope field
        assertFalse(strategy.previewImport("""{"schemaVersion":1,"appId":"com.ichi2.anki","settings":{}}""").isValid)
        // 3. Bad schemaVersion
        assertFalse(strategy.previewImport("""{"schemaVersion":99,"appId":"com.ichi2.anki","exportedAt":"2026-12-12T00:00:00Z","settings":{}}""").isValid)
        // 4. Bad appId
        assertFalse(strategy.previewImport("""{"schemaVersion":1,"appId":"com.other.app","exportedAt":"2026-12-12T00:00:00Z","settings":{}}""").isValid)
        // 5. Type mismatch (Boolean expected, String given)
        val typeMismatch = """{"schemaVersion":1,"appId":"com.ichi2.anki","exportedAt":"2026-12-12T00:00:00Z","settings":{"drawerMode":"push","nightMode":"yes"}}"""
        val badPreview = strategy.previewImport(typeMismatch)
        assertFalse(badPreview.isValid)
        assertFalse(strategy.commitImport(badPreview).applied)
        assertEquals(baseline, store.readAll())

        // 6. Out of range
        val outOfRange = """{"schemaVersion":1,"appId":"com.ichi2.anki","exportedAt":"2026-12-12T00:00:00Z","settings":{"cardZoom":999}}"""
        assertFalse(strategy.previewImport(outOfRange).isValid)
        assertEquals(baseline, store.readAll())

        // 7. Unknown keys safely ignored (not an error)
        val withUnknown = """{"schemaVersion":1,"appId":"com.ichi2.anki","exportedAt":"2026-12-12T00:00:00Z","settings":{"drawerMode":"push","futureKey":123}}"""
        val okPreview = strategy.previewImport(withUnknown)
        assertTrue(okPreview.isValid)
        assertEquals(listOf("futureKey"), okPreview.skippedUnknownKeys)

        // 8. Commit failure rolls back cleanly
        store.failNextCommit = true
        val failedCommit = strategy.commitImport(okPreview)
        assertFalse(failedCommit.applied)
        assertTrue(failedCommit.rolledBack)
        assertEquals(baseline, store.readAll())
    }

    @Test
    fun `adaptive memento stores DeltaEntry below 30 percent, FullSnapshot at or above 30 percent, caps at 20 steps, and protects forbidden keys`() {
        val memento = AdaptiveSettingsMemento()
        val base = (1..10).associate { "k$it" to it } + mapOf("password" to "p1")
        val store = InMemoryStore(base)

        // 1 of 10 keys changed (10% < 30%) -> DeltaEntry
        val afterSmall = base.toMutableMap().apply { this["k1"] = 99 }
        store.applyAtomic(mapOf("k1" to 99))
        memento.record(base, afterSmall)
        assertIs<AdaptiveSettingsMemento.MementoEntry.DeltaEntry>(memento.peekUndo())

        // 3 of 10 keys changed (30% >= 30%) -> FullSnapshot
        val afterLarge =
            afterSmall.toMutableMap().apply {
                this["k2"] = 200
                this["k3"] = 300
                this["k4"] = 400
            }
        store.applyAtomic(mapOf("k2" to 200, "k3" to 300, "k4" to 400))
        memento.record(afterSmall, afterLarge)
        assertIs<AdaptiveSettingsMemento.MementoEntry.FullSnapshot>(memento.peekUndo())

        // Mutate forbidden key independently; undo/redo must NEVER touch it
        store.applyAtomic(mapOf("password" to "p2"))
        assertTrue(memento.undo(store))
        assertEquals(2, store.data["k2"])
        assertEquals(99, store.data["k1"])
        assertEquals("p2", store.data["password"])

        assertTrue(memento.undo(store))
        assertEquals(1, store.data["k1"])
        assertEquals("p2", store.data["password"])

        assertTrue(memento.redo(store))
        assertEquals(99, store.data["k1"])
        assertEquals("p2", store.data["password"])

        // 20-step ring cap
        memento.clear()
        var prev = mapOf<String, Any?>("k1" to 0, "k2" to 0, "k3" to 0, "k4" to 0)
        for (i in 1..25) {
            val next = prev.toMutableMap().apply { this["k1"] = i }
            memento.record(prev, next)
            prev = next
        }
        assertEquals(AdaptiveSettingsMemento.MAX_STEPS, memento.undoCount)
        val capStore = InMemoryStore(prev)
        var undone = 0
        while (memento.undo(capStore)) {
            undone++
        }
        assertEquals(20, undone)
        assertEquals(5, capStore.data["k1"])
        assertNull(memento.peekUndo())
    }

    @Test
    fun `four-entry strategy shares one pipeline across local and cloud carriers`() =
        runTest {
            val src = InMemoryStore(mapOf("drawerMode" to "push", "hkey" to "secret_key"))
            val dst = InMemoryStore(mapOf("drawerMode" to "full_page", "hkey" to "dst_secret"))
            val srcStrategy = SettingsPortStrategy(src)
            val dstStrategy = SettingsPortStrategy(dst)

            // Local Export + Local Import
            val localCarrier = MemoryLocalCarrier()
            val localExp = srcStrategy.exportLocal(localCarrier).getOrThrow()
            assertEquals(1, localExp.exportedCount)
            assertEquals(1, localExp.strippedCount)
            val localImp = dstStrategy.importLocal(localCarrier).getOrThrow()
            assertTrue(localImp.applied)
            assertEquals("push", dst.data["drawerMode"])
            assertEquals("dst_secret", dst.data["hkey"])

            // Undo bulk import via memento
            assertTrue(dstStrategy.undo())
            assertEquals("full_page", dst.data["drawerMode"])
            assertEquals("dst_secret", dst.data["hkey"])

            // Cloud Backup + Cloud Import
            val cloudCarrier = MemoryCloudCarrier()
            val cloudExp = srcStrategy.backupToCloud(cloudCarrier).getOrThrow()
            assertEquals(1, cloudExp.exportedCount)
            val cloudImp = dstStrategy.importFromCloud(cloudCarrier).getOrThrow()
            assertTrue(cloudImp.applied)
            assertEquals("push", dst.data["drawerMode"])

            // NoOpCloudSettingsCarrier fails cleanly
            assertTrue(srcStrategy.backupToCloud(NoOpCloudSettingsCarrier).isFailure)
            assertTrue(dstStrategy.importFromCloud(NoOpCloudSettingsCarrier).isFailure)
        }

    @Test
    fun `deprecated keys are omitted on export and silently ignored on import while legacy appId migrates`() {
        val initial = LinkedHashMap<String, Any?>()
        initial["drawerMode"] = "push"
        initial[SettingsCodec.KEY_DECK_TIMER] = true
        ForbiddenKeyFilter.DEPRECATED_KEYS.forEach { initial[it] = true }

        val src = InMemoryStore(initial)
        val exported = SettingsPortStrategy(src).exportToJson()
        val root = JSONObject(exported.json)
        assertEquals("asia.jpedu.anki", root.getString("appId"))
        val exportedSettings = root.getJSONObject("settings")
        assertEquals(2, exported.exportedCount)
        assertTrue(exportedSettings.getBoolean(SettingsCodec.KEY_DECK_TIMER))
        ForbiddenKeyFilter.DEPRECATED_KEYS.forEach { assertFalse(exportedSettings.has(it), "Leaked deprecated key: $it") }

        val legacySettings = JSONObject().put("drawerMode", "push").put(SettingsCodec.KEY_DECK_TIMER, true)
        ForbiddenKeyFilter.DEPRECATED_KEYS.forEach { legacySettings.put(it, true) }
        val legacyJson =
            JSONObject()
                .put("schemaVersion", 1)
                .put("appId", SettingsCodec.LEGACY_APP_ID)
                .put("exportedAt", "2026-12-20T08:00:00Z")
                .put("settings", legacySettings)
                .toString()

        val dst = InMemoryStore(mapOf("drawerMode" to "overlay"))
        val strategy = SettingsPortStrategy(dst)
        val preview = strategy.previewImport(legacyJson)
        assertTrue(preview.isValid)
        assertEquals(ForbiddenKeyFilter.DEPRECATED_KEYS.size, preview.skippedUnknownKeys.size)
        assertEquals(setOf("drawerMode", SettingsCodec.KEY_DECK_TIMER), preview.validKeys.keys)

        val commit = strategy.commitImport(preview)
        assertTrue(commit.applied)
        assertEquals("push", dst.data["drawerMode"])
        assertEquals(true, dst.data[SettingsCodec.KEY_DECK_TIMER])
        ForbiddenKeyFilter.DEPRECATED_KEYS.forEach { assertFalse(dst.data.containsKey(it), "Revived deprecated key: $it") }
    }
}
