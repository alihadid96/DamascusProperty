package com.damascusproperty.app.domain

import com.damascusproperty.app.data.Card
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime

enum class SortMode { NEWEST, PRICE_ASC, PRICE_DESC, AREA_DESC, PPM2_ASC, PPM2_DESC, COMPLETE }

/** Everything a search can filter on. Serializable so saved searches can store it. */
@Serializable
data class Filters(
    val gov: String? = null,                 // damascus | rural | null (both)
    val locs: Set<String> = emptySet(),      // towns / neighborhoods / areas (any level)
    val types: Set<String> = emptySet(),
    val minPrice: Double? = null,
    val maxPrice: Double? = null,
    val currency: String = "USD",            // USD | SYP
    val minArea: Double? = null,
    val maxArea: Double? = null,
    val minBeds: Int? = null,
    val minBaths: Int? = null,
    val minFloor: Int? = null,
    val maxFloor: Int? = null,
    val finishes: Set<String> = emptySet(),
    val furnished: String? = null,           // yes | no
    val deeds: Set<String> = emptySet(),
    val owner: String? = null,               // owner | agent
    val recentDays: Int? = null,
    val reduced: Boolean = false,
    val verifiedOnly: Boolean = false,
    val duplicatesOnly: Boolean = false,
    val withPhotos: Boolean = false,
    val includeInactive: Boolean = false,
) {
    val count: Int
        get() = listOf(
            gov != null, locs.isNotEmpty(), types.isNotEmpty(), minPrice != null || maxPrice != null,
            minArea != null || maxArea != null, minBeds != null, minBaths != null, minFloor != null || maxFloor != null,
            finishes.isNotEmpty(), furnished != null, deeds.isNotEmpty(), owner != null, recentDays != null, reduced,
            verifiedOnly, duplicatesOnly, withPhotos, includeInactive,
        ).count { it }
}

@Serializable
data class SearchSpec(val query: String = "", val filters: Filters = Filters(), val sort: SortMode = SortMode.NEWEST)

fun parseTime(s: String?): Long = try {
    if (s.isNullOrEmpty()) 0 else OffsetDateTime.parse(s).toInstant().toEpochMilli()
} catch (e: Exception) {
    try { Instant.parse(s).toEpochMilli() } catch (e2: Exception) { 0 }
}

/** Price of a property in the currency the user filters/sorts by. */
fun Card.priceIn(currency: String, fx: Double?): Double? = when (currency) {
    "SYP" -> sypNew ?: if (usd != null && fx != null) usd * fx else null
    else -> usd
}

fun Card.ppm2In(currency: String, fx: Double?): Double? {
    val p = priceIn(currency, fx) ?: return null
    val a = area ?: return null
    return if (a > 0) p / a else null
}

class SearchEngine(private val geo: Geo, private val lex: Lexicon) {
    private val index = HashMap<String, String>()

    /** Normalized search text per property: title, ad excerpt and every name of its places. */
    fun text(c: Card): String = index.getOrPut(c.id) {
        val names = listOfNotNull(c.sub, c.hood, c.city, c.gov).flatMap { id ->
            val l = geo.locs[id]
            if (l != null) listOf(l.ar, l.en) + l.aliases else listOfNotNull(geo.name(id, true), geo.name(id, false))
        }
        TextNorm.normalize((listOfNotNull(c.title, c.q, lex.type(c.type, true), lex.type(c.type, false)) + names).joinToString(" "))
    }

    fun resetIndex() = index.clear()

    fun inArea(c: Card, f: Filters): Boolean {
        if (f.gov != null && c.gov != f.gov) return false
        if (f.locs.isNotEmpty()) {
            val mine = listOfNotNull(c.sub, c.hood, c.city)
            if (mine.none { it in f.locs }) return false
        }
        return true
    }

    fun matches(c: Card, f: Filters, fx: Double?, now: Long = System.currentTimeMillis()): Boolean {
        if (!f.includeInactive && c.status == "inactive") return false
        if (!inArea(c, f)) return false
        if (f.types.isNotEmpty() && c.type !in f.types) return false
        if (f.minPrice != null || f.maxPrice != null) {
            val p = c.priceIn(f.currency, fx) ?: return false
            if (f.minPrice != null && p < f.minPrice) return false
            if (f.maxPrice != null && p > f.maxPrice) return false
        }
        if (f.minArea != null || f.maxArea != null) {
            val a = c.area ?: return false
            if (f.minArea != null && a < f.minArea) return false
            if (f.maxArea != null && a > f.maxArea) return false
        }
        if (f.minBeds != null && (c.beds ?: return false) < f.minBeds) return false
        if (f.minBaths != null && (c.baths ?: return false) < f.minBaths) return false
        if (f.minFloor != null && (c.floor ?: return false) < f.minFloor) return false
        if (f.maxFloor != null && (c.floor ?: return false) > f.maxFloor) return false
        if (f.finishes.isNotEmpty() && c.finish !in f.finishes) return false
        if (f.furnished != null && c.furnished != f.furnished && !(f.furnished == "yes" && c.furnished == "optional")) return false
        if (f.deeds.isNotEmpty() && c.deed !in f.deeds) return false
        if (f.owner != null && c.owner != f.owner) return false
        if (f.recentDays != null && now - parseTime(c.published ?: c.firstSeen) > f.recentDays * 86_400_000L) return false
        if (f.reduced && c.drop == null && c.reducedText != true) return false
        if (f.verifiedOnly && c.verified.isEmpty()) return false
        if (f.duplicatesOnly && c.ads < 2 && (c.cand ?: 0) == 0) return false
        if (f.withPhotos && c.img == null) return false
        return true
    }

    private fun queryMatch(c: Card, terms: List<List<String>>): Boolean {
        if (terms.isEmpty()) return true
        val t = text(c)
        return terms.all { alts -> alts.any { TextNorm.containsTerm(t, it) } }
    }

    fun search(all: List<Card>, spec: SearchSpec, fx: Double?): List<Card> {
        val nq = TextNorm.normalize(spec.query)
        val terms = if (nq.isEmpty()) emptyList() else splitTerms(nq).map { lex.expand(it) }
        val now = System.currentTimeMillis()
        val res = all.filter { matches(it, spec.filters, fx, now) && queryMatch(it, terms) }
        return sort(res, spec.sort, spec.filters.currency, fx)
    }

    /** Multi-word place names ("ريف دمشق", "باب توما") stay one term. */
    private fun splitTerms(nq: String): List<String> {
        var rest = " $nq "
        val out = mutableListOf<String>()
        val phrases = geo.locs.values.flatMap { listOf(it.ar, it.en) + it.aliases }
            .map { TextNorm.normalize(it) }.filter { it.contains(' ') }.sortedByDescending { it.length }
        for (p in phrases + listOf("ريف دمشق", "rural damascus", "سوبر ديلوكس", "طابو اخضر")) {
            if (rest.contains(" $p ")) { out.add(p); rest = rest.replace(" $p ", " ") }
        }
        out += rest.trim().split(' ').filter { it.length >= 2 }
        return out
    }

    fun sort(list: List<Card>, mode: SortMode, currency: String, fx: Double?): List<Card> = when (mode) {
        SortMode.NEWEST -> list.sortedByDescending { parseTime(it.published ?: it.firstSeen) }
        SortMode.PRICE_ASC -> list.sortedWith(compareBy<Card, Double?>(nullsLast()) { it.priceIn(currency, fx) })
        SortMode.PRICE_DESC -> list.sortedWith(compareByDescending<Card, Double?>(nullsFirst()) { it.priceIn(currency, fx) })
        SortMode.AREA_DESC -> list.sortedWith(compareByDescending<Card, Double?>(nullsFirst()) { it.area })
        SortMode.PPM2_ASC -> list.sortedWith(compareBy<Card, Double?>(nullsLast()) { it.ppm2In(currency, fx) })
        SortMode.PPM2_DESC -> list.sortedWith(compareByDescending<Card, Double?>(nullsFirst()) { it.ppm2In(currency, fx) })
        SortMode.COMPLETE -> list.sortedByDescending { it.completeness ?: 0 }
    }
}
