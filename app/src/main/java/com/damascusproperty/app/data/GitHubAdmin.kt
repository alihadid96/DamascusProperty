package com.damascusproperty.app.data

import android.util.Base64
import com.damascusproperty.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

data class Commit(val sha: String, val message: String, val author: String, val date: String, val url: String)
data class Issue(val number: Int, val title: String, val body: String, val url: String, val createdAt: String, val state: String)

/** Administration through the GitHub API: every admin action is a commit to
 *  the admin/ folder of the repository, so the commit history is the audit log
 *  and repository write access is the permission check. */
class GitHubAdmin(private val http: OkHttpClient, private val token: String) {
    private val api = "https://api.github.com/repos/${BuildConfig.REPO}"
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    private fun req(url: String) = Request.Builder().url(url)
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .also { if (token.isNotBlank()) it.header("Authorization", "Bearer $token") }

    private fun call(r: Request): Pair<Int, String> = http.newCall(r).execute().use { it.code to (it.body?.string() ?: "") }

    /** → GitHub login when the token can push to the repository. */
    suspend fun verify(): String = withContext(Dispatchers.IO) {
        val (code, body) = call(req(api).build())
        if (code != 200) throw IOException("GitHub: HTTP $code")
        val o = json.parseToJsonElement(body).jsonObject
        val push = o["permissions"]?.jsonObject?.get("push")?.jsonPrimitive?.contentOrNull == "true"
        if (!push) throw IOException("This token cannot write to ${BuildConfig.REPO}")
        val (c2, b2) = call(req("https://api.github.com/user").build())
        if (c2 == 200) json.parseToJsonElement(b2).jsonObject["login"]?.jsonPrimitive?.contentOrNull ?: "admin" else "admin"
    }

    private fun read(path: String): Pair<JsonElement, String?> {
        val (code, body) = call(req("$api/contents/$path?ref=main").build())
        if (code == 404) return JsonObject(emptyMap()) to null
        if (code != 200) throw IOException("GitHub read $path: HTTP $code")
        val o = json.parseToJsonElement(body).jsonObject
        val b64 = o["content"]?.jsonPrimitive?.content ?: ""
        val text = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
        return json.parseToJsonElement(text.ifBlank { "{}" }) to o["sha"]?.jsonPrimitive?.content
    }

    private fun write(path: String, value: JsonElement, sha: String?, message: String): Int {
        val content = Base64.encodeToString((json.encodeToString(JsonElement.serializer(), value) + "\n").toByteArray(), Base64.NO_WRAP)
        val body = JsonObject(buildMap<String, JsonElement> {
            put("message", JsonPrimitive(message))
            put("content", JsonPrimitive(content))
            put("branch", JsonPrimitive("main"))
            if (sha != null) put("sha", JsonPrimitive(sha))
        })
        val r = req("$api/contents/$path").put(json.encodeToString(JsonObject.serializer(), body).toRequestBody("application/json".toMediaType())).build()
        return call(r).first
    }

    /** Read-modify-write of one JSON file; retried once if someone else changed it meanwhile. */
    suspend fun update(path: String, message: String, change: (JsonObject) -> JsonObject) = withContext(Dispatchers.IO) {
        repeat(3) { attempt ->
            val (cur, sha) = read(path)
            val next = change(cur as? JsonObject ?: JsonObject(emptyMap()))
            val code = write(path, next, sha, message)
            if (code in 200..201) return@withContext
            if (code != 409 && code != 422 || attempt == 2) throw IOException("GitHub write $path: HTTP $code")
        }
    }

    suspend fun commits(path: String = "admin"): List<Commit> = withContext(Dispatchers.IO) {
        val (code, body) = call(req("$api/commits?path=$path&per_page=50").build())
        if (code != 200) throw IOException("GitHub: HTTP $code")
        json.parseToJsonElement(body).jsonArray.map { e ->
            val o = e.jsonObject
            val c = o["commit"]!!.jsonObject
            Commit(
                o["sha"]!!.jsonPrimitive.content.take(7),
                c["message"]?.jsonPrimitive?.content ?: "",
                c["author"]?.jsonObject?.get("name")?.jsonPrimitive?.content ?: "",
                c["author"]?.jsonObject?.get("date")?.jsonPrimitive?.content ?: "",
                o["html_url"]?.jsonPrimitive?.content ?: "",
            )
        }
    }

    suspend fun reports(): List<Issue> = withContext(Dispatchers.IO) {
        val (code, body) = call(req("$api/issues?labels=report&state=all&per_page=50").build())
        if (code != 200) throw IOException("GitHub: HTTP $code")
        json.parseToJsonElement(body).jsonArray.map { e ->
            val o = e.jsonObject
            Issue(
                o["number"]!!.jsonPrimitive.content.toInt(), o["title"]?.jsonPrimitive?.content ?: "",
                o["body"]?.jsonPrimitive?.contentOrNull ?: "", o["html_url"]?.jsonPrimitive?.content ?: "",
                o["created_at"]?.jsonPrimitive?.content ?: "", o["state"]?.jsonPrimitive?.content ?: "",
            )
        }
    }

    /** Starts a collection run right away (needs the token's Actions: write permission). */
    suspend fun runCollector(): Boolean = withContext(Dispatchers.IO) {
        val body = """{"ref":"main","inputs":{"force":"true"}}""".toRequestBody("application/json".toMediaType())
        call(req("$api/actions/workflows/collect.yml/dispatches").post(body).build()).first == 204
    }

    companion object {
        fun JsonObject.with(key: String, value: JsonElement) = JsonObject(this + (key to value))
        fun JsonObject.obj(key: String) = (this[key] as? JsonObject) ?: JsonObject(emptyMap())
        fun JsonObject.arr(key: String) = (this[key] as? JsonArray) ?: JsonArray(emptyList())
        fun pair(a: String, b: String) = JsonArray(listOf(JsonPrimitive(a), JsonPrimitive(b)))
        fun strs(v: Collection<String>) = JsonArray(v.map { JsonPrimitive(it) })
    }
}
