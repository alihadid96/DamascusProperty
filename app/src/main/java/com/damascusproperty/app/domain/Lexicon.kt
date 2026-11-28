package com.damascusproperty.app.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class LexEntry(val ar: String, val en: String, val terms: List<String> = emptyList())

@Serializable
data class LexData(
    val version: Int = 1,
    val types: Map<String, LexEntry> = emptyMap(),
    val deeds: Map<String, LexEntry> = emptyMap(),
    val finishes: Map<String, LexEntry> = emptyMap(),
    val synonyms: List<List<String>> = emptyList(),
)

/** Shared vocabulary (shared/lexicon.json): property types, deed types, finishing
 *  levels and search synonyms. The collector uses the same file. */
class Lexicon(val data: LexData) {
    private val synIndex: Map<String, List<String>> = buildMap {
        for (g in data.synonyms) {
            val ng = g.map { TextNorm.normalize(it) }.filter { it.isNotEmpty() }
            for (t in ng) put(t, (get(t) ?: emptyList()) + ng)
        }
    }
    private val typeTerms: List<Pair<String, String>> = data.types.flatMap { (k, v) -> v.terms.map { TextNorm.normalize(it) to k } }
        .sortedByDescending { it.first.length }

    fun type(k: String?, ar: Boolean) = k?.let { data.types[it]?.let { e -> if (ar) e.ar else e.en } ?: it }
    fun deed(k: String?, ar: Boolean) = k?.let { data.deeds[it]?.let { e -> if (ar) e.ar else e.en } ?: it }
    fun finish(k: String?, ar: Boolean) = k?.let { data.finishes[it]?.let { e -> if (ar) e.ar else e.en } ?: it }

    fun expand(normTerm: String): List<String> = (synIndex[normTerm] ?: emptyList()) + normTerm

    /** Property type named in a free-text query, if any. */
    fun typeIn(normQuery: String): String? = typeTerms.firstOrNull { (t, _) -> TextNorm.containsTerm(normQuery, t, prefix = false) }?.second

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String) = Lexicon(json.decodeFromString(LexData.serializer(), text))
    }
}
