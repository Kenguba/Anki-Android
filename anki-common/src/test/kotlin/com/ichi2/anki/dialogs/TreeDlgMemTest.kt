// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.dialogs

import android.content.SharedPreferences
import androidx.fragment.app.Fragment
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TreeDlgMemTest {
    private class InMemoryPrefs : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = HashMap(data)

        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.let { HashSet(it) } ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue

        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor =
            object : SharedPreferences.Editor {
                private val pending = linkedMapOf<String, Any?>()
                private val removed = hashSetOf<String>()
                private var cleared = false

                override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }

                override fun putStringSet(key: String?, values: MutableSet<String>?) =
                    apply { if (key != null) pending[key] = values?.let { HashSet(it) } }

                override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }

                override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }

                override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }

                override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }

                override fun remove(key: String?) = apply { if (key != null) removed.add(key) }

                override fun clear() = apply { cleared = true }

                override fun commit(): Boolean {
                    apply()
                    return true
                }

                override fun apply() {
                    if (cleared) data.clear()
                    removed.forEach { data.remove(it) }
                    pending.forEach { (k, v) -> if (v == null) data.remove(k) else data[k] = v }
                }
            }

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }

    @Test
    fun `key uses cache prefix excluded from settings export`() {
        val k = TreeDlgMem.key(Fragment(), "decks")
        assertTrue(k.startsWith("cache.te_"), "expected cache.te_ prefix, got $k")
    }

    @Test
    fun `read migrates legacy te_ key and removes old key without Fragment access`() {
        val sp = InMemoryPrefs()
        sp.edit().putStringSet("te_Host_decks", mutableSetOf("+1", "-2")).apply()

        val result = TreeDlgMem.read(sp, "cache.te_Host_decks")

        assertEquals(mapOf("1" to true, "2" to false), result)
        assertNull(sp.getStringSet("te_Host_decks", null))
        assertEquals(setOf("+1", "-2"), sp.getStringSet("cache.te_Host_decks", null)?.toSet())
    }

    @Test
    fun `save enforces 256 entry cap and preserves latest entry`() {
        val sp = InMemoryPrefs()
        val key = "cache.te_Host_tags"
        for (i in 1..270) {
            TreeDlgMem.save(sp, key, "t$i", i % 2 == 0)
        }

        val stored = sp.getStringSet(key, null).orEmpty()
        assertTrue(stored.size <= 256, "expected <= 256 entries, got ${stored.size}")
        assertTrue("+t270" in stored, "latest entry must be retained")
    }
}
