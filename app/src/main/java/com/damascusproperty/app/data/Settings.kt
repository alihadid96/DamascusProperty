package com.damascusproperty.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

data class AppSettings(
    val lang: String = "ar",              // ar (default) | en
    val theme: String = "system",         // system | light | dark
    val currency: String = "USD",         // display / filter currency: USD | SYP
    val notify: Boolean = false,
    val lastSync: Long = 0,
    val feedTime: String = "",
    val adminToken: String = "",
    val adminUser: String = "",
)

/** Stored on this phone only; there is no server-side account. */
class SettingsRepo(private val ctx: Context) {
    private object K {
        val lang = stringPreferencesKey("lang")
        val theme = stringPreferencesKey("theme")
        val currency = stringPreferencesKey("currency")
        val notify = booleanPreferencesKey("notify")
        val lastSync = longPreferencesKey("last_sync")
        val feedTime = stringPreferencesKey("feed_time")
        val known = stringSetPreferencesKey("known_ids")
        val token = stringPreferencesKey("admin_token")
        val user = stringPreferencesKey("admin_user")
    }

    val flow: Flow<AppSettings> = ctx.store.data.map {
        AppSettings(
            lang = it[K.lang] ?: "ar",
            theme = it[K.theme] ?: "system",
            currency = it[K.currency] ?: "USD",
            notify = it[K.notify] ?: false,
            lastSync = it[K.lastSync] ?: 0,
            feedTime = it[K.feedTime] ?: "",
            adminToken = it[K.token] ?: "",
            adminUser = it[K.user] ?: "",
        )
    }

    suspend fun current() = flow.first()
    suspend fun setLang(v: String) = ctx.store.edit { it[K.lang] = v }
    suspend fun setTheme(v: String) = ctx.store.edit { it[K.theme] = v }
    suspend fun setCurrency(v: String) = ctx.store.edit { it[K.currency] = v }
    suspend fun setNotify(v: Boolean) = ctx.store.edit { it[K.notify] = v }
    suspend fun markSynced(feedTime: String) = ctx.store.edit { it[K.lastSync] = System.currentTimeMillis(); it[K.feedTime] = feedTime }
    suspend fun knownIds(): Set<String>? = ctx.store.data.first()[K.known]
    suspend fun setKnownIds(ids: Set<String>) = ctx.store.edit { it[K.known] = ids }
    suspend fun setAdmin(token: String, user: String) = ctx.store.edit { it[K.token] = token; it[K.user] = user }
}
