package com.aether.files.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aether.files.model.SortConfig
import com.aether.files.model.SortField
import com.aether.files.model.SortOrder
import com.aether.files.model.StorageRoot
import com.aether.files.model.ViewMode
import com.aether.files.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.aetherDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "aether_files_prefs"
)

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val sortConfig: SortConfig = SortConfig(),
    val viewMode: ViewMode = ViewMode.LIST,
    val safRoots: List<StorageRoot> = emptyList(),
    val showHiddenFiles: Boolean = false,
    val hasCleanedLegacyDemo: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val lastUpdateCheckEpochMs: Long = 0L
)

open class UserPreferencesRepository(private val context: Context?) {
    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val SAF_ROOTS = stringPreferencesKey("saf_roots_json")
        val SHOW_HIDDEN_FILES = booleanPreferencesKey("show_hidden_files")
        val HAS_CLEANED_LEGACY_DEMO = booleanPreferencesKey("has_cleaned_legacy_demo")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val LAST_UPDATE_CHECK_EPOCH_MS = longPreferencesKey("last_update_check_epoch_ms")
    }

    open val preferencesFlow: Flow<UserPreferences>
        get() = requireNotNull(context).aetherDataStore.data.map { prefs ->
            val theme = prefs[Keys.THEME_MODE]?.let { name ->
                runCatching { ThemeMode.valueOf(name) }.getOrNull()
            } ?: ThemeMode.SYSTEM
            val sortField = prefs[Keys.SORT_FIELD]?.let { name ->
                runCatching { SortField.valueOf(name) }.getOrNull()
            } ?: SortField.NAME
            val sortOrder = prefs[Keys.SORT_ORDER]?.let { name ->
                runCatching { SortOrder.valueOf(name) }.getOrNull()
            } ?: SortOrder.ASCENDING
            val viewMode = prefs[Keys.VIEW_MODE]?.let { name ->
                runCatching { ViewMode.valueOf(name) }.getOrNull()
            } ?: ViewMode.LIST
            val safRoots = prefs[Keys.SAF_ROOTS]?.let { raw ->
                runCatching { json.decodeFromString<List<StorageRoot>>(raw) }.getOrNull()
            } ?: emptyList()

            UserPreferences(
                themeMode = theme,
                sortConfig = SortConfig(field = sortField, order = sortOrder),
                viewMode = viewMode,
                safRoots = safRoots,
                showHiddenFiles = prefs[Keys.SHOW_HIDDEN_FILES] ?: false,
                hasCleanedLegacyDemo = prefs[Keys.HAS_CLEANED_LEGACY_DEMO] ?: false,
                autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
                lastUpdateCheckEpochMs = prefs[Keys.LAST_UPDATE_CHECK_EPOCH_MS] ?: 0L
            )
        }

    open suspend fun setThemeMode(mode: ThemeMode) {
        context?.aetherDataStore?.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    open suspend fun setSortConfig(config: SortConfig) {
        context?.aetherDataStore?.edit { prefs ->
            prefs[Keys.SORT_FIELD] = config.field.name
            prefs[Keys.SORT_ORDER] = config.order.name
        }
    }

    open suspend fun setViewMode(mode: ViewMode) {
        context?.aetherDataStore?.edit { prefs ->
            prefs[Keys.VIEW_MODE] = mode.name
        }
    }

    open suspend fun setShowHiddenFiles(show: Boolean) {
        context?.aetherDataStore?.edit { prefs ->
            prefs[Keys.SHOW_HIDDEN_FILES] = show
        }
    }

    open suspend fun addSafRoot(root: StorageRoot) {
        context?.aetherDataStore?.edit { prefs ->
            val current = prefs[Keys.SAF_ROOTS]?.let { raw ->
                runCatching { json.decodeFromString<List<StorageRoot>>(raw) }.getOrNull()
            } ?: emptyList()
            val updated = (current.filterNot { it.uri == root.uri } + root)
            prefs[Keys.SAF_ROOTS] = json.encodeToString(updated)
        }
    }

    open suspend fun removeSafRoot(uri: String) {
        context?.aetherDataStore?.edit { prefs ->
            val current = prefs[Keys.SAF_ROOTS]?.let { raw ->
                runCatching { json.decodeFromString<List<StorageRoot>>(raw) }.getOrNull()
            } ?: emptyList()
            val updated = current.filterNot { it.uri == uri }
            prefs[Keys.SAF_ROOTS] = json.encodeToString(updated)
        }
    }

    open suspend fun markLegacyDemoCleaned() {
        context?.aetherDataStore?.edit { prefs ->
            prefs[Keys.HAS_CLEANED_LEGACY_DEMO] = true
        }
    }

    open suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context?.aetherDataStore?.edit { prefs ->
            prefs[Keys.AUTO_CHECK_UPDATES] = enabled
        }
    }

    open suspend fun setLastUpdateCheckEpochMs(epochMs: Long) {
        context?.aetherDataStore?.edit { prefs ->
            prefs[Keys.LAST_UPDATE_CHECK_EPOCH_MS] = epochMs
        }
    }
}
