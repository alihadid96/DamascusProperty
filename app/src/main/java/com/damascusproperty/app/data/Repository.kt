package com.damascusproperty.app.data

import android.content.Context
import com.damascusproperty.app.BuildConfig
import com.damascusproperty.app.domain.Geo
import com.damascusproperty.app.domain.SearchSpec
import com.damascusproperty.app.domain.parseTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface SyncResult {
    data class Updated(val newIds: List<String>, val total: Int) : SyncResult
    data object Unchanged : SyncResult
    data class Failed(val message: String) : SyncResult
}

class Repository(private val ctx: Context, private val assetGeo: String) {
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true; isLenient = true }
    val dao = AppDb.get(ctx).dao()
    val settings = SettingsRepo(ctx)

    val http: OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(ctx.cacheDir, "http"), 30L * 1024 * 1024))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val bases = listOf(BuildConfig.FEED_URL, BuildConfig.FEED_MIRROR_URL)

    private fun get(path: String): String {
        var last: Exception? = null
        for (b in bases) {
            try {
                val req = Request.Builder().url(b + path).header("Cache-Control", "no-cache").build()
                http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("HTTP ${r.code} for $path")
                    return r.body?.string() ?: throw IOException("empty body")
                }
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException("feed unavailable")
    }

    private fun <T> decode(s: KSerializer<T>, text: String): T = json.decodeFromString(s, text)

    val cards: Flow<List<Card>> = dao.observeCards().map { rows ->
        rows.mapNotNull { runCatching { decode(Card.serializer(), it.json) }.getOrNull() }
    }.flowOn(Dispatchers.Default)

    private fun <T> blobFlow(key: String, s: KSerializer<T>): Flow<T?> = dao.observeBlob(key).map { b ->
        b?.let { runCatching { decode(s, it.json) }.getOrNull() }
    }.flowOn(Dispatchers.Default)

    val meta: Flow<Meta?> = blobFlow("meta", Meta.serializer())
    val market: Flow<Market?> = blobFlow("market", Market.serializer())
    val review: Flow<Review?> = blobFlow("review", Review.serializer())
    val stats: Flow<DataStats?> = blobFlow("stats", DataStats.serializer())
    val geo: Flow<Geo> = dao.observeBlob("geo").map { b ->
        b?.let { runCatching { Geo.parse(it.json) }.getOrNull() } ?: Geo.parse(assetGeo)
    }.flowOn(Dispatchers.Default)

    suspend fun sync(force: Boolean = false): SyncResult = withContext(Dispatchers.IO) {
        try {
            val metaText = get("meta.json")
            val meta = decode(Meta.serializer(), metaText)
            val st = settings.current()
            val have = dao.cardIds()
            if (!force && have.isNotEmpty() && meta.generatedAt == st.feedTime) {
                settings.markSynced(meta.generatedAt)
                return@withContext SyncResult.Unchanged
            }
            // decode item by item: one malformed record must not hide the whole feed
            val root = json.parseToJsonElement(get("properties.json")).jsonObject
            val items = (root["items"] as? JsonArray ?: JsonArray(emptyList())).mapNotNull { e ->
                runCatching { json.decodeFromJsonElement(Card.serializer(), e) }.getOrNull()
            }
            val feed = CardsFeed(generatedAt = meta.generatedAt, items = items)
            if (items.isEmpty() && root["items"] is JsonArray && (root["items"] as JsonArray).isNotEmpty()) throw IOException("feed format not understood")
            val old = have.toSet()
            dao.replaceCards(feed.items.map {
                CardEntity(it.id, json.encodeToString(Card.serializer(), it), parseTime(it.published ?: it.firstSeen))
            })
            dao.pruneDetails()
            val now = System.currentTimeMillis()
            dao.putBlob(BlobEntity("meta", metaText, now))
            runCatching { dao.putBlob(BlobEntity("market", get("market.json"), now)) }
            runCatching { val g = get("geo.json"); Geo.parse(g); dao.putBlob(BlobEntity("geo", g, now)) }
            settings.markSynced(meta.generatedAt)
            val newIds = if (old.isEmpty()) emptyList() else feed.items.map { it.id }.filter { it !in old }
            SyncResult.Updated(newIds, feed.items.size)
        } catch (e: Exception) {
            SyncResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /** Admin data (review queue, data-quality statistics) is fetched on demand. */
    suspend fun refreshAdminData(): String? = withContext(Dispatchers.IO) {
        try {
            val now = System.currentTimeMillis()
            dao.putBlob(BlobEntity("review", get("review.json"), now))
            dao.putBlob(BlobEntity("stats", get("stats.json"), now))
            dao.putBlob(BlobEntity("meta", get("meta.json"), now))
            null
        } catch (e: Exception) {
            e.message ?: "error"
        }
    }

    suspend fun detail(id: String, refresh: Boolean = false): PropertyDetail? = withContext(Dispatchers.IO) {
        val cached = dao.detail(id)
        val fresh = cached != null && System.currentTimeMillis() - cached.fetchedAt < 30 * 60_000
        if (cached != null && (fresh && !refresh)) {
            return@withContext runCatching { decode(PropertyDetail.serializer(), cached.json) }.getOrNull()
        }
        try {
            val t = get("p/$id.json")
            val d = decode(PropertyDetail.serializer(), t)
            dao.putDetail(DetailEntity(id, t, System.currentTimeMillis()))
            d
        } catch (e: Exception) {
            cached?.let { runCatching { decode(PropertyDetail.serializer(), it.json) }.getOrNull() }
        }
    }

    suspend fun allCards(): List<Card> = withContext(Dispatchers.Default) {
        dao.cards().mapNotNull { runCatching { decode(Card.serializer(), it.json) }.getOrNull() }
    }

    fun specJson(s: SearchSpec) = json.encodeToString(SearchSpec.serializer(), s)
    fun parseSpec(s: String): SearchSpec? = runCatching { json.decodeFromString(SearchSpec.serializer(), s) }.getOrNull()
}
