package dev.ponkotuapps.picTsumu.appAndroid

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.ponkotuapps.picTsumu.common.pref.PrefStore
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreFactory
import dev.ponkotuapps.picTsumu.common.util.checkIo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Base64

private const val MAX_PREFERENCE_NAME_BYTES = 180

internal class AndroidPrefStore(private val preferences: SharedPreferences) : PrefStore {
    private val lock = Any()

    private val state = MutableStateFlow(snapshot())

    private fun snapshot(): Map<String, String?> = preferences.all
        .mapValues { (_, value) -> value?.toString() }

    override fun all(): StateFlow<Map<String, String?>> = state.asStateFlow()

    override fun update(block: PrefStore.PrefUpdater.() -> Unit) = synchronized(lock) {
        preferences.edit {
            val editor = this
            block.invoke(
                object : PrefStore.PrefUpdater {
                    override fun set(key: String, value: String?) {
                        if (value == null) editor.remove(key) else editor.putString(key, value)
                    }
                },
            )
        }
        state.value = snapshot()
    }

    override fun updateDurably(block: PrefStore.PrefUpdater.() -> Unit) = synchronized(lock) {
        val editor = preferences.edit()
        block.invoke(
            object : PrefStore.PrefUpdater {
                override fun set(key: String, value: String?) {
                    when (value) {
                        null -> editor.remove(key)
                        else -> editor.putString(key, value)
                    }
                }
            },
        )
        checkIo(editor.commit()) { "Failed to persist preferences" }
        state.value = snapshot()
    }

    override fun clear() = synchronized(lock) {
        preferences.edit { clear() }
        state.value = snapshot()
    }

    init {
        // SharedPreferences keeps listeners weakly, so retain the listener here.
        preferences.registerOnSharedPreferenceChangeListener { _, _ ->
            state.value = snapshot()
        }
    }
}

internal class AndroidPrefStoreFactory(
    /** 保持期間に適した Context は呼び出し側が用意すること */
    private val context: Context,
) : PrefStoreFactory {
    companion object {
        internal fun prefFileName(name: String): String {
            val bytes = name.toByteArray(Charsets.UTF_8)
            require(
                bytes.isNotEmpty() && bytes.size <= MAX_PREFERENCE_NAME_BYTES && bytes.toString(Charsets.UTF_8) == name
            ) { "Invalid preference store name" }
            return "prefs-" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }
    }

    private val lock = Any()
    private val stores = mutableMapOf<String, PrefStore>()
    override fun prefStore(storeName: String): PrefStore = synchronized(lock) {
        stores[storeName] ?: run {
            val name = prefFileName(storeName)
            AndroidPrefStore(context.getSharedPreferences(name, Context.MODE_PRIVATE))
        }.also { stores[storeName] = it }
    }
}
