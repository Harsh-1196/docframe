package com.docframe.gallery.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.docframe.gallery.domain.model.PhotoSource
import com.docframe.gallery.domain.model.SyncMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.docFrameDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "docframe_preferences"
)

data class UserPreferences(
    val standardTreeUri: String? = null,
    val businessTreeUri: String? = null,
    val syncMode: SyncMode = SyncMode.MANUAL,
    val onboardingCompleted: Boolean = false,
    val demoModeEnabled: Boolean = false,
    val lastScanTimestamp: Long = 0L,
    val lastNotifiedSignature: String? = null
) {
    fun treeUriFor(source: PhotoSource): String? = when (source) {
        PhotoSource.STANDARD -> standardTreeUri
        PhotoSource.BUSINESS -> businessTreeUri
        PhotoSource.DEMO -> null
    }

    val hasConnectedRealFolder: Boolean
        get() = !standardTreeUri.isNullOrBlank() || !businessTreeUri.isNullOrBlank()
}

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val STANDARD_TREE_URI = stringPreferencesKey("standard_tree_uri")
        val BUSINESS_TREE_URI = stringPreferencesKey("business_tree_uri")
        val SYNC_MODE = stringPreferencesKey("sync_mode")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val DEMO_MODE_ENABLED = booleanPreferencesKey("demo_mode_enabled")
        val LAST_SCAN_TIMESTAMP = longPreferencesKey("last_scan_timestamp")
        val LAST_NOTIFIED_SIGNATURE = stringPreferencesKey("last_notified_signature")
    }

    val preferencesFlow: Flow<UserPreferences> = context.docFrameDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            UserPreferences(
                standardTreeUri = prefs[Keys.STANDARD_TREE_URI],
                businessTreeUri = prefs[Keys.BUSINESS_TREE_URI],
                syncMode = SyncMode.fromName(prefs[Keys.SYNC_MODE]),
                onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
                demoModeEnabled = prefs[Keys.DEMO_MODE_ENABLED] ?: false,
                lastScanTimestamp = prefs[Keys.LAST_SCAN_TIMESTAMP] ?: 0L,
                lastNotifiedSignature = prefs[Keys.LAST_NOTIFIED_SIGNATURE]
            )
        }

    suspend fun getCurrent(): UserPreferences = preferencesFlow.first()

    suspend fun setFolderTreeUri(source: PhotoSource, uri: String?) {
        val key = when (source) {
            PhotoSource.STANDARD -> Keys.STANDARD_TREE_URI
            PhotoSource.BUSINESS -> Keys.BUSINESS_TREE_URI
            PhotoSource.DEMO -> return
        }
        context.docFrameDataStore.edit { prefs ->
            if (uri.isNullOrBlank()) {
                prefs.remove(key)
            } else {
                prefs[key] = uri
            }
        }
    }

    suspend fun setSyncMode(mode: SyncMode) {
        context.docFrameDataStore.edit { prefs ->
            prefs[Keys.SYNC_MODE] = mode.name
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.docFrameDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun setDemoModeEnabled(enabled: Boolean) {
        context.docFrameDataStore.edit { prefs ->
            prefs[Keys.DEMO_MODE_ENABLED] = enabled
        }
    }

    suspend fun setLastScanTimestamp(timestamp: Long) {
        context.docFrameDataStore.edit { prefs ->
            prefs[Keys.LAST_SCAN_TIMESTAMP] = timestamp
        }
    }

    suspend fun setLastNotifiedSignature(signature: String?) {
        context.docFrameDataStore.edit { prefs ->
            if (signature == null) {
                prefs.remove(Keys.LAST_NOTIFIED_SIGNATURE)
            } else {
                prefs[Keys.LAST_NOTIFIED_SIGNATURE] = signature
            }
        }
    }
}
