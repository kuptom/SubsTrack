package com.substrack.viewmodel

import android.content.SharedPreferences

/**
 * No-op android.content.Context for JVM unit tests: subclasses
 * `android.content.ContextWrapper` (a non-abstract class in the stub android.jar),
 * passing null as the base.
 *
 * Historically the ViewModel only stored the context and never called it in the
 * code paths under test. Since the subscription-filter feature, the ViewModel
 * constructor eagerly reads SharedPreferences via FilterPreference.getFilterFlow(context),
 * so this stub now overrides [getSharedPreferences] to return an in-memory
 * [InMemorySharedPreferences] instead of delegating to the (null) base context.
 */
class StubContext : android.content.ContextWrapper(null) {

    private val prefsByName = mutableMapOf<String, InMemorySharedPreferences>()

    override fun getSharedPreferences(name: String, mode: Int): android.content.SharedPreferences =
        prefsByName.getOrPut(name) { InMemorySharedPreferences() }
}

/**
 * Minimal in-memory SharedPreferences implementation for JVM unit tests.
 * Only the operations used by FilterPreference (getString/putString/apply) are
 * fully functional; the rest behave as reasonable no-ops/defaults.
 */
class InMemorySharedPreferences : android.content.SharedPreferences {

    private val map = mutableMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = HashMap(map)

    override fun getString(key: String, defValue: String?): String? =
        map[key] as? String ?: defValue

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
        map[key] as? MutableSet<String> ?: defValues

    override fun getInt(key: String, defValue: Int): Int =
        (map[key] as? Int) ?: defValue

    override fun getLong(key: String, defValue: Long): Long =
        (map[key] as? Long) ?: defValue

    override fun getFloat(key: String, defValue: Float): Float =
        (map[key] as? Float) ?: defValue

    override fun getBoolean(key: String, defValue: Boolean): Boolean =
        (map[key] as? Boolean) ?: defValue

    override fun contains(key: String): Boolean = map.containsKey(key)

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
        // no-op for tests
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
        // no-op for tests
    }

    override fun edit(): SharedPreferences.Editor = Editor()

    /** Test-only helper: direct read of the backing map (bypasses type checks). */
    fun rawGet(key: String): Any? = map[key]

    private inner class Editor : android.content.SharedPreferences.Editor {

        private val pending = mutableMapOf<String, Any?>()
        private val removals = mutableSetOf<String>()
        private var clearAll = false

        override fun putString(key: String, value: String?): SharedPreferences.Editor = apply {
            pending[key] = value
        }

        override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = apply {
            pending[key] = values
        }

        override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply {
            pending[key] = value
        }

        override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply {
            pending[key] = value
        }

        override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply {
            pending[key] = value
        }

        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply {
            pending[key] = value
        }

        override fun remove(key: String): SharedPreferences.Editor = apply {
            removals += key
        }

        override fun clear(): SharedPreferences.Editor = apply {
            clearAll = true
        }

        override fun apply() {
            commit()
        }

        override fun commit(): Boolean {
            if (clearAll) map.clear()
            removals.forEach { map.remove(it) }
            map.putAll(pending)
            return true
        }
    }
}