package com.damascusproperty.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** JSON contract of the public feed published by the collector (`data` branch). */

@Serializable
data class Card(
    val id: String,
    val title: String? = null,
    val type: String? = null,
    val gov: String? = null,
    val city: String? = null,
    val hood: String? = null,
    val sub: String? = null,
    val area: Double? = null,
    val beds: Double? = null,
    val baths: Double? = null,
    val floor: Double? = null,
    val finish: String? = null,
    val furnished: String? = null,
    val deed: String? = null,
    val owner: String? = null,
    val elevator: Boolean? = null,
    val garage: Boolean? = null,
    val garden: Boolean? = null,
    val solar: Boolean? = null,
    val occupancy: String? = null,
    val price: Double? = null,
    val cur: String? = null,
    val usd: Double? = null,
    @SerialName("syp_new") val sypNew: Double? = null,
    @SerialName("price_note") val priceNote: String? = null,
    val ppm2: Double? = null,
    val pmin: Double? = null,
    val pmax: Double? = null,
    val drop: Double? = null,
    @SerialName("drop_at") val dropAt: String? = null,
    @SerialName("reduced_text") val reducedText: Boolean? = null,
    val status: String? = null,
    @SerialName("first_seen") val firstSeen: String? = null,
    val published: String? = null,
    val updated: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val completeness: Int? = null,
    val flags: List<String> = emptyList(),
    val verified: List<String> = emptyList(),
    @SerialName("loc_conf") val locConf: String? = null,
    val ads: Int = 1,
    @SerialName("active_ads") val activeAds: Int = 1,
    val platforms: List<String> = emptyList(),
    val sources: List<String> = emptyList(),
    val img: String? = null,
    val imgs: Int? = null,
    val cand: Int? = null,
    val match: Double? = null,
    val q: String? = null,
)

@Serializable
data class CardsFeed(val schema: Int = 1, @SerialName("generated_at") val generatedAt: String = "", val items: List<Card> = emptyList())

@Serializable
data class SourceInfo(
    val id: String,
    val name: String = "",
    val type: String = "",
    val platform: String? = null,
    val region: String? = null,
    val url: String? = null,
    val enabled: Boolean = true,
    val status: String = "pending",
    val note: String? = null,
    val count: Int = 0,
    @SerialName("last_ok") val lastOk: String? = null,
    @SerialName("last_error") val lastError: String? = null,
    @SerialName("added_by_admin") val addedByAdmin: Boolean? = null,
)

@Serializable
data class Fx(@SerialName("syp_new_per_usd") val sypNewPerUsd: Double? = null)

@Serializable
data class Meta(
    val schema: Int = 1,
    @SerialName("generated_at") val generatedAt: String = "",
    val count: Int = 0,
    val active: Int = 0,
    val sources: List<SourceInfo> = emptyList(),
    val fx: Fx = Fx(),
    @SerialName("ai_enabled") val aiEnabled: Boolean = false,
)

@Serializable
data class FieldVal(val v: JsonElement, val src: String = "ad", val ad: String? = null)

@Serializable
data class ConflictVal(val v: JsonElement, val ad: String = "")

@Serializable
data class Conflict(val field: String, val values: List<ConflictVal> = emptyList())

@Serializable
data class HistPoint(
    val at: String,
    val price: Double? = null,
    val cur: String? = null,
    val usd: Double? = null,
    val ad: String = "",
    val source: String? = null,
)

@Serializable
data class Candidate(
    val id: String,
    val conf: Double = 0.0,
    val why: List<String> = emptyList(),
    val conflicts: List<String> = emptyList(),
    val ad: String = "",
    @SerialName("other_ad") val otherAd: String = "",
)

@Serializable
data class AdPub(
    val id: String,
    val source: String = "",
    @SerialName("source_name") val sourceName: String? = null,
    @SerialName("source_kind") val sourceKind: String? = null,
    val platform: String? = null,
    val url: String? = null,
    val title: String? = null,
    val text: String? = null,
    val published: String? = null,
    @SerialName("first_seen") val firstSeen: String? = null,
    @SerialName("last_seen") val lastSeen: String? = null,
    @SerialName("last_checked") val lastChecked: String? = null,
    val status: String? = null,
    @SerialName("removed_at") val removedAt: String? = null,
    val price: Double? = null,
    val cur: String? = null,
    @SerialName("syp_new") val sypNew: Double? = null,
    @SerialName("price_note") val priceNote: String? = null,
    val images: List<String> = emptyList(),
    val videos: List<String> = emptyList(),
    val phones: List<String> = emptyList(),
    val whatsapp: List<String> = emptyList(),
    val telegram: List<String> = emptyList(),
    val seller: String? = null,
    val agency: String? = null,
    val owner: String? = null,
    @SerialName("summary_ar") val summaryAr: String? = null,
    @SerialName("summary_en") val summaryEn: String? = null,
    @SerialName("translation_en") val translationEn: String? = null,
    @SerialName("translation_ar") val translationAr: String? = null,
    val ai: Boolean? = null,
    @SerialName("ai_fields") val aiFields: List<String> = emptyList(),
    val area: Double? = null,
    val beds: Double? = null,
    val baths: Double? = null,
    val floor: Double? = null,
    val hood: String? = null,
    val city: String? = null,
    val deed: String? = null,
    val finish: String? = null,
    @SerialName("loc_match") val locMatch: String? = null,
    val usd: Double? = null,
    val active: Boolean? = null,
)

@Serializable
data class PropertyDetail(
    val id: String,
    val anchor: String = "",
    val fields: Map<String, FieldVal> = emptyMap(),
    val conflicts: List<Conflict> = emptyList(),
    val status: String? = null,
    val price: Double? = null,
    val cur: String? = null,
    val usd: Double? = null,
    @SerialName("syp_new") val sypNew: Double? = null,
    @SerialName("price_note") val priceNote: String? = null,
    @SerialName("price_src") val priceSrc: String? = null,
    val pmin: Double? = null,
    val pmax: Double? = null,
    val ppm2: Double? = null,
    val history: List<HistPoint> = emptyList(),
    val drop: Double? = null,
    @SerialName("drop_at") val dropAt: String? = null,
    @SerialName("reduced_text") val reducedText: Boolean? = null,
    val images: List<String> = emptyList(),
    val videos: List<String> = emptyList(),
    val lat: Double? = null,
    val lon: Double? = null,
    @SerialName("first_seen") val firstSeen: String? = null,
    val published: String? = null,
    @SerialName("last_seen") val lastSeen: String? = null,
    val updated: String? = null,
    val title: String? = null,
    @SerialName("ad_list") val adList: List<AdPub> = emptyList(),
    val platforms: List<String> = emptyList(),
    val verified: List<String> = emptyList(),
    @SerialName("loc_conf") val locConf: String? = null,
    val ai: Boolean? = null,
    val candidates: List<Candidate> = emptyList(),
    @SerialName("match_conf") val matchConf: Double? = null,
    @SerialName("match_why") val matchWhy: List<String> = emptyList(),
    val flags: List<String> = emptyList(),
    val missing: List<String> = emptyList(),
    val completeness: Int? = null,
    @SerialName("photo_reuse") val photoReuse: List<String> = emptyList(),
)

@Serializable
data class Stat(val min: Double? = null, val max: Double? = null, val avg: Double? = null, val med: Double? = null, val n: Int = 0)

@Serializable
data class LocStats(
    val n: Int = 0,
    val types: Map<String, Int> = emptyMap(),
    @SerialName("usd_n") val usdN: Int = 0,
    val price: Stat = Stat(),
    val ppm2: Stat = Stat(),
    @SerialName("ppm2_n") val ppm2N: Int = 0,
    @SerialName("ppm2_med") val ppm2Med: Double? = null,
    @SerialName("area_avg") val areaAvg: Double? = null,
    val sizes: Map<String, Int> = emptyMap(),
    val dups: Int = 0,
    val drops30: Int = 0,
    val new7: Int = 0,
    @SerialName("no_usd") val noUsd: Int = 0,
    @SerialName("apt_price") val aptPrice: Stat = Stat(),
    @SerialName("apt_ppm2") val aptPpm2: Stat = Stat(),
    val hist: List<List<JsonElement>> = emptyList(),
)

@Serializable
data class Market(@SerialName("generated_at") val generatedAt: String = "", val locs: Map<String, LocStats> = emptyMap())

@Serializable
data class ReviewPair(
    val a: String, val b: String, val conf: Double = 0.0,
    val why: List<String> = emptyList(), val conflicts: List<String> = emptyList(),
    @SerialName("a_ad") val aAd: String = "", @SerialName("b_ad") val bAd: String = "",
)

@Serializable
data class Unlocated(val id: String, val source: String = "", val url: String? = null, val text: String? = null, val at: String? = null)

@Serializable
data class Review(
    @SerialName("generated_at") val generatedAt: String = "",
    val pairs: List<ReviewPair> = emptyList(),
    val unlocated: List<Unlocated> = emptyList(),
    val conflicts: List<String> = emptyList(),
    val flagged: List<String> = emptyList(),
)

@Serializable
data class DataStats(
    @SerialName("generated_at") val generatedAt: String = "",
    val properties: Int = 0,
    val active: Int = 0,
    val ads: Int = 0,
    @SerialName("ads_active") val adsActive: Int = 0,
    @SerialName("ads_removed") val adsRemoved: Int = 0,
    @SerialName("collected_today") val collectedToday: Int = 0,
    @SerialName("multi_ad_properties") val multiAd: Int = 0,
    @SerialName("possible_duplicates") val possibleDuplicates: Int = 0,
    @SerialName("with_conflicts") val withConflicts: Int = 0,
    val flagged: Int = 0,
    val unlocated: Int = 0,
    @SerialName("avg_completeness") val avgCompleteness: Int = 0,
    @SerialName("field_coverage") val fieldCoverage: Map<String, Double> = emptyMap(),
    @SerialName("by_source") val bySource: List<List<JsonElement>> = emptyList(),
    @SerialName("by_type") val byType: List<List<JsonElement>> = emptyList(),
    @SerialName("rejected_24h") val rejected: List<List<JsonElement>> = emptyList(),
    @SerialName("collection_success_rate") val successRate: Double? = null,
    @SerialName("source_errors") val sourceErrors: Map<String, String?> = emptyMap(),
)
