package at.stefl.quire.store

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.dataStore by preferencesDataStore(name = "settings")

/**
 * The settings of the app. One instance for the app (the screens and the uploads share it); the
 * demo mode has one that keeps nothing ([memory]).
 */
class Store private constructor(private val dataStore: DataStore<Preferences>?, initial: Settings) {
    private val state = MutableStateFlow(initial)
    private val mutex = Mutex()

    val settings: StateFlow<Settings> = state.asStateFlow()

    /** Changes the settings and keeps them. */
    suspend fun update(change: (Settings) -> Settings) {
        mutex.withLock {
            val next = change(state.value)
            state.value = next
            dataStore?.edit { it[KEY] = next.toJson() }
        }
    }

    companion object {
        private val KEY = stringPreferencesKey("settings")

        /**
         * The store of the app. It reads the settings once, at the start, so the first screen is
         * the right one (the welcome screen or Home).
         */
        fun open(context: Context): Store {
            val dataStore = context.applicationContext.dataStore
            val json = runBlocking { dataStore.data.first()[KEY] }
            return Store(dataStore, json?.let(Settings::fromJson) ?: Settings())
        }

        fun memory(settings: Settings): Store = Store(null, settings)
    }
}
