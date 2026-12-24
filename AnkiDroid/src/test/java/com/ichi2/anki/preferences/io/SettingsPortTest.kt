// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences.io

import com.ichi2.anki.drawer.TouchZoneConfig as Tz
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
    fun `grouped json envelope round-trip preserves drawer and general types`() {
        val srcStore =
            InMemoryStore(
                mapOf(
                    Tz.PREF_NAV_MODE to "push",
                    "navigationDrawerRatioPush" to 85,
                    "cardZoom" to 120,
                    "lastSyncDurationMs" to 5_000_000_000L,
                    "fontScale" to 1.25f,
                    "nightMode" to true,
                    "pinnedTags" to setOf("vocab", "jlpt"),
                ),
            )
        val codec = SettingsCodec(clock = { "2026-12-24T08:00:00Z" })
        val exporter = SettingsPortStrategy(srcStore, codec = codec)
        val exported = exporter.exportToJson()

        val root = JSONObject(exported.json)
        assertEquals(4, root.length())
        assertEquals(SettingsCodec.CURRENT_SCHEMA_VERSION, root.getInt("schemaVersion"))
        assertEquals(SettingsCodec.APP_ID, root.getString("appId"))
        assertEquals("2026-12-24T08:00:00Z", root.getString("exportedAt"))
        val settings = root.getJSONObject("settings")
        assertTrue(settings.has("drawer"))
        assertTrue(settings.has("general"))
        assertEquals("push", settings.getJSONObject("drawer").getString(Tz.PREF_NAV_MODE))
        assertEquals(85, settings.getJSONObject("drawer").getInt("navigationDrawerRatioPush"))
        assertEquals(7, exported.exportedCount)
        assertEquals(0, exported.strippedCount)

        val dstStore = InMemoryStore(mapOf(Tz.PREF_NAV_MODE to "full_page", "untouchedDefault" to "keep"))
        val importer = SettingsPortStrategy(dstStore, codec = codec)
        val preview = importer.previewImport(exported.json)
        assertTrue(preview.isValid)
        assertEquals(7, preview.addedOrChangedCount)

        val committed = importer.commitImport(preview)
        assertTrue(committed.applied)
        assertEquals("push", dstStore.data[Tz.PREF_NAV_MODE])
        assertEquals(85, dstStore.data["navigationDrawerRatioPush"])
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
        initial[Tz.PREF_NAV_MODE] = "overlay"
        forbiddenKeys.forEach { initial[it] = "secret_$it" }

        val srcStore = InMemoryStore(initial)
        val strategy = SettingsPortStrategy(srcStore)
        val exported = strategy.exportToJson()

        assertEquals(1, exported.exportedCount)
        assertEquals(forbiddenKeys.size, exported.strippedCount)
        val exportedDrawer = JSONObject(exported.json).getJSONObject("settings").getJSONObject("drawer")
        assertTrue(exportedDrawer.has(Tz.PREF_NAV_MODE))
        forbiddenKeys.forEach { assertFalse(exportedDrawer.has(it), "Leaked forbidden key: $it") }

        val maliciousDrawer = JSONObject().put(Tz.PREF_NAV_MODE, "push")
        forbiddenKeys.forEach { maliciousDrawer.put(it, "evil_$it") }
        val maliciousJson =
            JSONObject()
                .put("schemaVersion", 1)
                .put("appId", SettingsCodec.APP_ID)
                .put("exportedAt", "2026-12-24T08:00:00Z")
                .put("settings", JSONObject().put("drawer", maliciousDrawer))
                .toString()

        val preview = strategy.previewImport(maliciousJson)
        assertTrue(preview.isValid)
        assertEquals(forbiddenKeys.size, preview.strippedForbiddenKeys.size)
        assertEquals(setOf(Tz.PREF_NAV_MODE), preview.validKeys.keys)

        val res = strategy.commitImport(preview)
        assertTrue(res.applied)
        assertEquals("push", srcStore.data[Tz.PREF_NAV_MODE])
        forbiddenKeys.forEach { assertEquals("secret_$it", srcStore.data[it], "Overwrote forbidden key: $it") }
    }

    @Test
    fun `malformed json, bad schemaVersion, bad appId, type mismatch, range error, and commit failure are atomically rejected`() {
        val rules = mapOf("cardZoom" to SettingsSchemaRule(Int::class, min = 50.0, max = 300.0))
        val store =
            InMemoryStore(
                initial = mapOf(Tz.PREF_NAV_MODE to "overlay", "cardZoom" to 100, "nightMode" to false),
                known = setOf(Tz.PREF_NAV_MODE, "cardZoom", "nightMode"),
                rules = rules,
            )
        val strategy = SettingsPortStrategy(store)
        val baseline = store.readAll()

        assertFalse(strategy.previewImport("{not json").isValid)
        assertFalse(strategy.previewImport("""{"schemaVersion":1,"appId":"asia.jpedu.anki","settings":{}}""").isValid)
        assertFalse(strategy.previewImport("""{"schemaVersion":99,"appId":"asia.jpedu.anki","exportedAt":"2026-12-24T00:00:00Z","settings":{}}""").isValid)
        assertFalse(strategy.previewImport("""{"schemaVersion":1,"appId":"com.other.app","exportedAt":"2026-12-24T00:00:00Z","settings":{}}""").isValid)
        assertFalse(strategy.previewImport("""{"schemaVersion":1,"appId":"asia.jpedu.anki","exportedAt":"not-iso","settings":{}}""").isValid)

        val typeMismatch = """{"schemaVersion":1,"appId":"asia.jpedu.anki","exportedAt":"2026-12-24T00:00:00Z","settings":{"general":{"nightMode":"yes"}}}"""
        val badPreview = strategy.previewImport(typeMismatch)
        assertFalse(badPreview.isValid)
        assertFalse(strategy.commitImport(badPreview).applied)
        assertEquals(baseline, store.readAll())

        val outOfRange = """{"schemaVersion":1,"appId":"asia.jpedu.anki","exportedAt":"2026-12-24T00:00:00Z","settings":{"general":{"cardZoom":999}}}"""
        assertFalse(strategy.previewImport(outOfRange).isValid)
        assertEquals(baseline, store.readAll())

        val withUnknown = """{"schemaVersion":1,"appId":"asia.jpedu.anki","exportedAt":"2026-12-24T00:00:00Z","settings":{"drawer":{"navigationDrawerMode":"push"},"general":{"futureKey":123}}}"""
        val okPreview = strategy.previewImport(withUnknown)
        assertTrue(okPreview.isValid)
        assertEquals(listOf("futureKey"), okPreview.skippedUnknownKeys)

        store.failNextCommit = true
        val failedCommit = strategy.commitImport(okPreview)
        assertFalse(failedCommit.applied)
        assertTrue(failedCommit.rolledBack)
        assertEquals(baseline, store.readAll())
    }

    @Test
    fun `cross-app jmail backup imports drawer only and clamps out-of-range drawer values`() {
        val jmailBackup =
            """
            {
              "schemaVersion": 1,
              "appId": "asia.jpedu.mail",
              "exportedAt": "2026-12-24T08:00:00Z",
              "settings": {
                "drawer": {
                  "navigationDrawerMode": "invalid_mode",
                  "navigationDrawerRatioFullPage": 0,
                  "navigationDrawerRatioOverlay": 150,
                  "overlayPreset": "deep",
                  "overlaySinkScale": 0.99,
                  "overlayMaskAlpha": -0.5,
                  "edgeTouchRatioPercent": 120,
                  "edgeTouchSensitivity": -10,
                  "edgeTouchDampingRatio": 5.0,
                  "edgeTouchStiffness": 1.0,
                  "edgeTouchPageRatioOverrides_reviewer": 45,
                  "edgeTouchPageRatioOverrides_all_mail": 25
                },
                "ui": { "themeMode": "DARK", "pageSize": 50 },
                "backup": { "cloudBackupUrl": "https://api.mail.jpedu.asia/kv-backup" }
              }
            }
            """.trimIndent()
        val dst = InMemoryStore(mapOf("cardZoom" to 110))
        val strategy = SettingsPortStrategy(dst)
        val preview = strategy.previewImport(jmailBackup)
        assertTrue(preview.isValid)
        assertTrue("ui" in preview.skippedUnknownKeys)
        assertTrue("backup" in preview.skippedUnknownKeys)
        assertTrue("edgeTouchPageRatioOverrides_all_mail" in preview.skippedUnknownKeys)

        val res = strategy.commitImport(preview)
        assertTrue(res.applied)
        assertEquals("full_page", dst.data[Tz.PREF_NAV_MODE])
        assertEquals(100, dst.data["navigationDrawerRatioFullPage"])
        assertEquals(100, dst.data["navigationDrawerRatioOverlay"])
        assertEquals("deep", dst.data[Tz.PREF_OV_PRESET])
        assertEquals(0.25f, dst.data[Tz.PREF_OV_SCALE])
        assertEquals(0.0f, dst.data[Tz.PREF_OV_MASK])
        assertEquals(100, dst.data[Tz.PREF_GLOBAL_PERCENT])
        assertEquals(0, dst.data[Tz.PREF_SENSITIVITY])
        assertEquals(1.2f, dst.data[Tz.PREF_DAMPING])
        assertEquals(3.0f, dst.data[Tz.PREF_STIFFNESS])
        assertEquals(45, dst.data["edgeTouchPageRatioOverrides_reviewer"])
        assertFalse(dst.data.containsKey("themeMode"))
        assertEquals(110, dst.data["cardZoom"])
    }

    @Test
    fun `four-entry strategy shares one pipeline across local and cloud carriers`() =
        runTest {
            val src = InMemoryStore(mapOf(Tz.PREF_NAV_MODE to "push", "hkey" to "secret_key"))
            val dst = InMemoryStore(mapOf(Tz.PREF_NAV_MODE to "full_page", "hkey" to "dst_secret"))
            val srcStrategy = SettingsPortStrategy(src)
            val dstStrategy = SettingsPortStrategy(dst)

            val localCarrier = MemoryLocalCarrier()
            val localExp = srcStrategy.exportLocal(localCarrier).getOrThrow()
            assertEquals(1, localExp.exportedCount)
            assertEquals(1, localExp.strippedCount)
            val localImp = dstStrategy.commitImport(dstStrategy.previewLocalImport(localCarrier).getOrThrow())
            assertTrue(localImp.applied)
            assertEquals("push", dst.data[Tz.PREF_NAV_MODE])
            assertEquals("dst_secret", dst.data["hkey"])

            val cloudCarrier = MemoryCloudCarrier()
            val cloudExp = srcStrategy.backupToCloud(cloudCarrier).getOrThrow()
            assertEquals(1, cloudExp.exportedCount)
            val cloudImp = dstStrategy.commitImport(dstStrategy.previewCloudImport(cloudCarrier).getOrThrow())
            assertTrue(cloudImp.applied)
            assertEquals("push", dst.data[Tz.PREF_NAV_MODE])

            assertTrue(srcStrategy.backupToCloud(NoOpCloudSettingsCarrier).isFailure)
            assertTrue(dstStrategy.previewCloudImport(NoOpCloudSettingsCarrier).isFailure)
        }

    @Test
    fun `legacy flat anki backup and legacy appId and navigationDrawerRatios string migrate cleanly`() {
        val legacySettings =
            JSONObject()
                .put(Tz.PREF_NAV_MODE, "push")
                .put("navigationDrawerRatios", """{"full_page":95,"overlay":88,"push":80}""")
                .put("ds_push", 0.04)
                .put(SettingsCodec.KEY_DECK_TIMER, true)
        ForbiddenKeyFilter.DEPRECATED_KEYS.forEach { legacySettings.put(it, true) }
        val legacyJson =
            JSONObject()
                .put("schemaVersion", 1)
                .put("appId", SettingsCodec.LEGACY_APP_ID)
                .put("exportedAt", "2026-12-20T08:00:00Z")
                .put("settings", legacySettings)
                .toString()

        val dst = InMemoryStore(mapOf(Tz.PREF_NAV_MODE to "overlay"))
        val strategy = SettingsPortStrategy(dst)
        val preview = strategy.previewImport(legacyJson)
        assertTrue(preview.isValid)
        assertEquals(ForbiddenKeyFilter.DEPRECATED_KEYS.size, preview.skippedUnknownKeys.size)

        val commit = strategy.commitImport(preview)
        assertTrue(commit.applied)
        assertEquals("push", dst.data[Tz.PREF_NAV_MODE])
        assertEquals(95, dst.data["navigationDrawerRatioFullPage"])
        assertEquals(88, dst.data["navigationDrawerRatioOverlay"])
        assertEquals(80, dst.data["navigationDrawerRatioPush"])
        assertEquals(0.04f, dst.data["drawerScalePush"])
        assertEquals(true, dst.data[SettingsCodec.KEY_DECK_TIMER])
        ForbiddenKeyFilter.DEPRECATED_KEYS.forEach { assertFalse(dst.data.containsKey(it), "Revived deprecated key: $it") }
    }
}
