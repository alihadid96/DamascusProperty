package com.damascusproperty.app.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class GovDef(val id: String, val ar: String, val en: String, val aliases: List<String> = emptyList(), val c: List<Double> = emptyList())

@Serializable
data class GroupDef(val id: String, val gov: String, val ar: String, val en: String)

@Serializable
data class LocDef(
    val id: String,
    val gov: String,
    val kind: String = "neighborhood",
    val ar: String,
    val en: String,
    val group: String? = null,
    val parent: String? = null,
    val aliases: List<String> = emptyList(),
    val c: List<Double> = emptyList(),
    val approx: Boolean? = null,
    val note: String? = null,
    val added: Boolean? = null,
    val hidden: Boolean? = null,
)

@Serializable
data class GeoData(
    val version: Int = 1,
    val governorates: List<GovDef> = emptyList(),
    val groups: List<GroupDef> = emptyList(),
    val localities: List<LocDef> = emptyList(),
)

/** Damascus / Rural Damascus hierarchy: governorate → town → neighborhood → area. */
class Geo(val data: GeoData) {
    val govs = data.governorates.associateBy { it.id }
    val groups = data.groups.associateBy { it.id }
    val locs = data.localities.filter { it.hidden != true }.associateBy { it.id }
    private val children = locs.values.groupBy { it.parent ?: "" }
    private val norms: Map<String, List<String>> = locs.values.associate { l ->
        l.id to (listOf(l.ar, l.en) + l.aliases).map { TextNorm.normalize(it) }.filter { it.isNotEmpty() }.distinct()
    }

    fun name(id: String?, ar: Boolean): String? {
        if (id == null) return null
        locs[id]?.let { return if (ar) it.ar else it.en }
        govs[id]?.let { return if (ar) it.ar else it.en }
        groups[id]?.let { return if (ar) it.ar else it.en }
        if (id == "damascus_city") return if (ar) "مدينة دمشق" else "Damascus City"
        return null
    }

    /** Top-level choices inside a governorate: towns for Rural Damascus, neighborhoods for Damascus. */
    fun topLevel(gov: String): List<LocDef> = locs.values.filter {
        it.gov == gov && (if (gov == "damascus") it.parent == "damascus_city" else it.parent == null)
    }.sortedBy { it.ar }

    fun childrenOf(id: String): List<LocDef> = (children[id] ?: emptyList()).sortedBy { it.ar }

    fun ancestors(id: String): List<String> {
        val out = mutableListOf<String>()
        var cur = locs[id]
        var guard = 0
        while (cur != null && guard < 6) {
            out.add(cur.id); cur = cur.parent?.let { locs[it] }; guard++
        }
        return out
    }

    fun govOf(id: String): String? = locs[id]?.gov ?: if (govs.containsKey(id)) id else null

    /** Search by Arabic or English names and alternative spellings. */
    fun search(query: String, gov: String? = null): List<LocDef> {
        val q = TextNorm.normalize(query)
        if (q.isEmpty()) return emptyList()
        return locs.values.filter { gov == null || it.gov == gov }
            .mapNotNull { l ->
                val ns = norms[l.id] ?: emptyList()
                val score = when {
                    ns.any { it == q } -> 0
                    ns.any { it.startsWith(q) } -> 1
                    ns.any { it.contains(q) } -> 2
                    q.length >= 4 && ns.any { n -> n.split(' ').any { TextNorm.levenshtein(it, q, 1) <= 1 } } -> 3
                    else -> -1
                }
                if (score >= 0) score to l else null
            }.sortedWith(compareBy({ it.first }, { it.second.ar })).map { it.second }
    }

    /** Locality ids mentioned in free text (used to turn "شقة جرمانا" into a location filter). */
    fun mentioned(normText: String): List<String> = norms.entries.filter { (_, ns) ->
        ns.any { n -> n.length >= 3 && TextNorm.containsTerm(normText, n, prefix = false) }
    }.map { it.key }

    fun center(id: String?): Pair<Double, Double>? {
        val l = id?.let { locs[it] }
        if (l != null && l.c.size == 2) return l.c[0] to l.c[1]
        val g = id?.let { govs[it] }
        if (g != null && g.c.size == 2) return g.c[0] to g.c[1]
        return null
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String) = Geo(json.decodeFromString(GeoData.serializer(), text))
    }
}
