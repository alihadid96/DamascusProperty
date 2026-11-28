@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.damascusproperty.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.damascusproperty.app.data.Card as PCard
import com.damascusproperty.app.data.LocStats
import com.damascusproperty.app.domain.Export
import com.damascusproperty.app.domain.Filters
import com.damascusproperty.app.domain.Geo
import com.damascusproperty.app.domain.SearchSpec
import com.damascusproperty.app.domain.SortMode
import com.damascusproperty.app.domain.parseTime
import com.damascusproperty.app.ui.LocalStr
import com.damascusproperty.app.ui.MainViewModel
import com.damascusproperty.app.ui.Str
import com.damascusproperty.app.ui.components.Bars
import com.damascusproperty.app.ui.components.EmptyState
import com.damascusproperty.app.ui.components.LineChart
import com.damascusproperty.app.ui.components.LocationPicker
import com.damascusproperty.app.ui.components.PropertyCard
import com.damascusproperty.app.ui.components.SectionHeader
import com.damascusproperty.app.ui.components.Series
import com.damascusproperty.app.ui.components.StatTile
import com.damascusproperty.app.ui.components.chartColors
import com.damascusproperty.app.ui.theme.Muted
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

fun keyFor(id: String, geo: Geo): String = when {
    geo.govs.containsKey(id) -> "gov:$id"
    geo.locs[id]?.kind == "area" -> "sub:$id"
    geo.locs[id]?.gov == "rural" && geo.locs[id]?.parent == null -> "city:$id"
    else -> "hood:$id"
}

/** On-device statistics for any filtered set (used by comparisons). */
data class Agg(val n: Int, val med: Double?, val avg: Double?, val min: Double?, val max: Double?, val ppm2Avg: Double?, val ppm2Med: Double?,
               val areaAvg: Double?, val types: Map<String, Int>)

fun aggOf(cs: List<PCard>): Agg {
    val p = cs.mapNotNull { it.usd }.sorted()
    val ppm = cs.mapNotNull { c -> c.usd?.let { u -> c.area?.takeIf { it > 0 }?.let { u / it } } }.sorted()
    val ar = cs.mapNotNull { it.area }
    fun med(v: List<Double>) = if (v.isEmpty()) null else if (v.size % 2 == 1) v[v.size / 2] else (v[v.size / 2 - 1] + v[v.size / 2]) / 2
    return Agg(cs.size, med(p), p.takeIf { it.isNotEmpty() }?.average(), p.firstOrNull(), p.lastOrNull(), ppm.takeIf { it.isNotEmpty() }?.average(), med(ppm),
        ar.takeIf { it.isNotEmpty() }?.average(), cs.groupingBy { it.type ?: "unknown" }.eachCount())
}

fun histSeries(st: LocStats?, which: Int): List<Pair<Long, Double>> = st?.hist?.mapNotNull { row ->
    val t = (row.getOrNull(0) as? JsonPrimitive)?.content?.let { parseTime(it + "T00:00:00Z") } ?: return@mapNotNull null
    val v = (row.getOrNull(which) as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
    t to v
} ?: emptyList()

@Composable
fun MarketScreen(vm: MainViewModel, key: String, nav: (String) -> Unit, back: () -> Unit) {
    val s = LocalStr.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val market by vm.market.collectAsState()
    val geo by vm.geo.collectAsState()
    val cards by vm.cards.collectAsState()
    val favs by vm.favorites.collectAsState()
    val settings by vm.settings.collectAsState()
    val meta by vm.meta.collectAsState()
    val id = key.substringAfter(':')
    val st = market?.locs?.get(key)
    val name = geo.name(id, s.ar) ?: id
    val mine = remember(cards, key) {
        cards.filter { c -> c.status != "inactive" && when { key.startsWith("gov:") -> c.gov == id; else -> id in listOfNotNull(c.city, c.hood, c.sub) } }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(s.t("Market report · ", "تقرير السوق · ") + name, maxLines = 1) },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
            actions = {
                IconButton(onClick = { scope.launch { Export.share(ctx, Export.pdf(ctx, s.t("Market report · ", "تقرير السوق · ") + name, mine, geo, vm.lex, s, settings?.currency ?: "USD", meta?.fx?.sypNewPerUsd)) } }) {
                    Icon(Icons.Filled.FileDownload, null)
                }
            })
    }) { pad ->
        if (st == null) { Box(Modifier.padding(pad)) { EmptyState(s.t("No active listings here yet", "لا توجد إعلانات نشطة هنا بعد")) }; return@Scaffold }
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                Text(s.t("Based on advertised asking prices — not completed sales.", "مبني على الأسعار المطلوبة في الإعلانات — وليس على أسعار بيع منفّذة."),
                    fontSize = 12.sp, color = Muted)
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(s.t("Active ads", "إعلانات نشطة"), s.n(st.n), Modifier.fillMaxWidth(0.48f))
                    StatTile(s.t("Median asking price", "وسيط السعر المطلوب"), s.compact(st.price.med), Modifier.fillMaxWidth(0.48f), sub = s.t("${st.usdN} with a USD price", "${st.usdN} بسعر بالدولار"))
                    StatTile(s.t("Average asking price", "متوسط السعر المطلوب"), s.compact(st.price.avg), Modifier.fillMaxWidth(0.48f))
                    StatTile(s.t("Lowest asking price", "أدنى سعر مطلوب"), s.compact(st.price.min), Modifier.fillMaxWidth(0.48f))
                    StatTile(s.t("Highest asking price", "أعلى سعر مطلوب"), s.compact(st.price.max), Modifier.fillMaxWidth(0.48f))
                    StatTile(s.t("Avg price per m²", "متوسط سعر المتر"), st.ppm2.avg?.let { "$" + s.n(it) } ?: "—", Modifier.fillMaxWidth(0.48f), sub = s.t("median ", "الوسيط ") + (st.ppm2Med?.let { "$" + s.n(it) } ?: "—"))
                    StatTile(s.t("Average size", "متوسط المساحة"), st.areaAvg?.let { "${s.n(it)} ${s.t("m²", "م²")}" } ?: "—", Modifier.fillMaxWidth(0.48f))
                    StatTile(s.t("On several platforms", "على عدة منصات"), s.n(st.dups), Modifier.fillMaxWidth(0.48f))
                    StatTile(s.t("Price drops (30 days)", "تخفيضات (30 يوماً)"), s.n(st.drops30), Modifier.fillMaxWidth(0.48f))
                    StatTile(s.t("New this week", "جديد هذا الأسبوع"), s.n(st.new7), Modifier.fillMaxWidth(0.48f))
                }
                if (st.aptPrice.n > 0) Text(s.t("Apartments only: median ${s.compact(st.aptPrice.med)}, ${st.aptPpm2.med?.let { "$" + s.n(it) } ?: "—"}/m² (${st.aptPrice.n})",
                    "الشقق فقط: الوسيط ${s.compact(st.aptPrice.med)}، ${st.aptPpm2.med?.let { s.n(it) + "$" } ?: "—"} للمتر (${st.aptPrice.n})"), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                if (st.noUsd > 0) Text(s.t("${st.noUsd} ads priced in pounds or without a price are not in the USD figures.", "${st.noUsd} إعلان بالليرة أو بلا سعر غير محسوب في أرقام الدولار."), fontSize = 11.sp, color = Muted)
            }
            item {
                SectionHeader(s.t("Asking price over time", "السعر المطلوب عبر الزمن"))
                LineChart(listOf(Series(s.t("Median price", "وسيط السعر"), chartColors[0], histSeries(st, 2))), Modifier.fillMaxWidth()) { s.compact(it) }
                SectionHeader(s.t("Price per m² over time", "سعر المتر عبر الزمن"))
                LineChart(listOf(Series(s.t("Median $/m²", "وسيط سعر المتر"), chartColors[1], histSeries(st, 3))), Modifier.fillMaxWidth()) { "$" + s.n(it) }
            }
            item {
                SectionHeader(s.t("Property types", "أنواع العقارات"))
                Bars(st.types.entries.sortedByDescending { it.value }.map { (vm.lex.type(it.key, s.ar) ?: s.t("Unknown", "غير محدد")) to it.value.toDouble() })
                SectionHeader(s.t("Most common sizes (m²)", "المساحات الأكثر شيوعاً (م²)"))
                val order = listOf("<60", "60-90", "90-120", "120-160", "160-220", "220+")
                Bars(order.filter { st.sizes.containsKey(it) }.map { k ->
                    (when (k) { "<60" -> s.t("under 60", "أقل من 60"); "220+" -> s.t("220 and over", "220 فأكثر"); else -> "\u200E" + k }) to (st.sizes[k] ?: 0).toDouble()
                }, color = MaterialTheme.colorScheme.primary)
            }
            val drops = mine.filter { it.drop != null }.sortedByDescending { parseTime(it.dropAt) }.take(10)
            if (drops.isNotEmpty()) {
                item { SectionHeader(s.t("Latest price changes", "آخر تغييرات الأسعار")) }
                items(drops, key = { "d" + it.id }) { c ->
                    Row(Modifier.fillMaxWidth().clickable { nav("property/${c.id}") }.padding(vertical = 6.dp)) {
                        Text(c.title ?: c.id, modifier = Modifier.weight(1f), maxLines = 1, fontSize = 13.sp)
                        Text("−" + s.compact(c.drop) + " · " + s.date(c.dropAt), fontSize = 13.sp, color = MaterialTheme.colorScheme.secondary)
                    }
                    HorizontalDivider()
                }
            }
            item {
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        vm.searchWith(SearchSpec(filters = Filters(gov = geo.govOf(id), locs = if (key.startsWith("gov:")) emptySet() else setOf(id),
                            currency = settings?.currency ?: "USD"), sort = SortMode.NEWEST)); nav("search")
                    }) { Text(s.t("All ${st.n} listings", "كل الإعلانات (${st.n})")) }
                    OutlinedButton(onClick = { nav("compare?locs=$id") }) { Text(s.t("Compare", "قارن")) }
                }
            }
            if (key.startsWith("gov:") || key.startsWith("city:")) {
                val subs = market?.locs?.filter { (k, v) ->
                    val lid = k.substringAfter(':')
                    if (key.startsWith("gov:")) (k.startsWith("hood:") || k.startsWith("city:")) && geo.locs[lid]?.gov == id && (id == "damascus" || k.startsWith("city:"))
                    else k.startsWith("hood:") && geo.locs[lid]?.parent == id
                }?.entries?.sortedByDescending { it.value.n } ?: emptyList()
                if (subs.isNotEmpty()) {
                    item { SectionHeader(s.t("Reports by location", "تقارير حسب الموقع")) }
                    items(subs, key = { it.key }) { (k, v) ->
                        Row(Modifier.fillMaxWidth().clickable { nav("market/$k") }.padding(vertical = 8.dp)) {
                            Text(geo.name(k.substringAfter(':'), s.ar) ?: k, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            Text("${v.n} · ${s.compact(v.price.med)} · ${v.ppm2Med?.let { "$" + s.n(it) + "/m²" } ?: "—"}", fontSize = 13.sp, color = Muted)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

/** Damascus / Rural Damascus browsing: governorate figures and every locality with listings. */
@Composable
fun RegionScreen(vm: MainViewModel, gov: String, nav: (String) -> Unit, back: () -> Unit) {
    val s = LocalStr.current
    val geo by vm.geo.collectAsState()
    val market by vm.market.collectAsState()
    val settings by vm.settings.collectAsState()
    val st = market?.locs?.get("gov:$gov")
    Scaffold(topBar = {
        TopAppBar(title = { Text(geo.name(gov, s.ar) ?: gov) }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(s.t("Active ads", "إعلانات نشطة"), s.n(st?.n), Modifier.weight(1f))
                    StatTile(s.t("Median price", "وسيط السعر"), s.compact(st?.price?.med), Modifier.weight(1f))
                    StatTile(s.t("Median $/m²", "وسيط سعر المتر"), st?.ppm2Med?.let { "$" + s.n(it) } ?: "—", Modifier.weight(1f))
                }
                FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.searchWith(SearchSpec(filters = Filters(gov = gov, currency = settings?.currency ?: "USD"))); nav("search") }) {
                        Text(s.t("Search here", "ابحث هنا"))
                    }
                    OutlinedButton(onClick = { nav("market/gov:$gov") }) { Text(s.t("Market report", "تقرير السوق")) }
                    OutlinedButton(onClick = { nav("map?focus=$gov") }) { Text(s.t("Map", "الخريطة")) }
                }
            }
            val groups: List<Pair<String?, List<com.damascusproperty.app.domain.LocDef>>> =
                if (gov == "rural") geo.data.groups.filter { it.gov == "rural" }.map { g -> (if (s.ar) g.ar else g.en) to geo.topLevel("rural").filter { it.group == g.id } } +
                    listOf<Pair<String?, List<com.damascusproperty.app.domain.LocDef>>>(s.t("Other", "أخرى") to geo.topLevel("rural").filter { it.group == null })
                else listOf(null to geo.topLevel("damascus"))
            groups.forEach { (title, locs) ->
                if (locs.isEmpty()) return@forEach
                if (title != null) item { SectionHeader(title) }
                items(locs, key = { it.id }) { l ->
                    val k = keyFor(l.id, geo)
                    val ls = market?.locs?.get(k)
                    Row(Modifier.fillMaxWidth().clickable {
                        vm.searchWith(SearchSpec(filters = Filters(gov = gov, locs = setOf(l.id), currency = settings?.currency ?: "USD"))); nav("search")
                    }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (s.ar) l.ar else l.en, fontWeight = FontWeight.Medium)
                            Text(if (s.ar) l.en else l.ar, fontSize = 11.sp, color = Muted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(s.t("${ls?.n ?: 0} ads", "${ls?.n ?: 0} إعلان"), fontSize = 13.sp)
                            if (ls != null) Text(s.compact(ls.price.med), fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary)
                        }
                        if (ls != null) TextButton(onClick = { nav("market/$k") }) { Text(s.t("Report", "تقرير"), fontSize = 12.sp) }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

/** Market reports entry: Damascus, Rural Damascus and the busiest locations. */
@Composable
fun MarketHome(vm: MainViewModel, nav: (String) -> Unit, back: () -> Unit) {
    val s = LocalStr.current
    val market by vm.market.collectAsState()
    val geo by vm.geo.collectAsState()
    Scaffold(topBar = {
        TopAppBar(title = { Text(s.t("Market intelligence", "ذكاء السوق")) }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("damascus", "rural").forEach { g ->
                        val st = market?.locs?.get("gov:$g")
                        Card(Modifier.weight(1f).clickable { nav("market/gov:$g") }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(geo.name(g, s.ar) ?: g, fontWeight = FontWeight.Bold)
                                Text(s.t("${st?.n ?: 0} ads", "${st?.n ?: 0} إعلان"), fontSize = 13.sp)
                                Text(s.t("median ", "الوسيط ") + s.compact(st?.price?.med), fontSize = 13.sp, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
                SectionHeader(s.t("Locations", "المواقع"))
            }
            val rows = market?.locs?.entries?.filter { !it.key.startsWith("gov:") }?.sortedByDescending { it.value.n } ?: emptyList()
            items(rows, key = { it.key }) { (k, v) ->
                Row(Modifier.fillMaxWidth().clickable { nav("market/$k") }.padding(vertical = 9.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(geo.name(k.substringAfter(':'), s.ar) ?: k, fontWeight = FontWeight.Medium)
                        Text(geo.name(geo.govOf(k.substringAfter(':')), s.ar) ?: "", fontSize = 11.sp, color = Muted)
                    }
                    Text("${v.n} · ${s.compact(v.price.med)} · ${v.ppm2Med?.let { "$" + s.n(it) + "/m²" } ?: "—"}", fontSize = 13.sp)
                }
                HorizontalDivider()
            }
        }
    }
}

/** Compare locations (and, on the second tab, saved properties side by side). */
@Composable
fun CompareScreen(vm: MainViewModel, initial: List<String>, nav: (String) -> Unit) {
    val s = LocalStr.current
    val geo by vm.geo.collectAsState()
    val cards by vm.cards.collectAsState()
    val market by vm.market.collectAsState()
    val cmp by vm.compare.collectAsState()
    val byId by vm.byId.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var locs by remember(initial) { mutableStateOf(initial.ifEmpty { listOf("jaramana", "zamalka", "ein_tarma") }) }
    var type by remember { mutableStateOf<String?>("apartment") }
    var size by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var finish by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf(false) }
    Column {
        TabRow(selectedTabIndex = tab) {
            Tab(tab == 0, { tab = 0 }, text = { Text(s.t("Locations", "المواقع")) })
            Tab(tab == 1, { tab = 1 }, text = { Text(s.t("Properties (${cmp.size})", "العقارات (${cmp.size})")) })
        }
        if (tab == 0) LazyColumn(contentPadding = PaddingValues(16.dp)) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    locs.forEach { id -> InputChip(true, { locs = locs - id }, label = { Text((geo.name(id, s.ar) ?: id) + " ✕") }) }
                    if (locs.size < 4) OutlinedButton(onClick = { picker = true }) { Icon(Icons.Filled.Add, null); Text(s.t("Add", "إضافة")) }
                }
                Text(s.t("Compare like with like:", "قارن المتشابه:"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null, "apartment", "house", "villa", "land").forEach { t ->
                        FilterChip(type == t, { type = t }, label = { Text(t?.let { vm.lex.type(it, s.ar) } ?: s.t("All types", "كل الأنواع")) })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null, 0.0 to 90.0, 90.0 to 130.0, 130.0 to 180.0, 180.0 to 10_000.0).forEach { r ->
                        FilterChip(size == r, { size = r }, label = {
                            Text(r?.let { if (it.second > 5000) "${s.n(it.first)}+ ${s.t("m²", "م²")}" else "${s.n(it.first)}–${s.n(it.second)} ${s.t("m²", "م²")}" } ?: s.t("Any size", "أي مساحة"))
                        })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null, "super_deluxe", "deluxe", "finished", "unfinished").forEach { f ->
                        FilterChip(finish == f, { finish = f }, label = { Text(f?.let { vm.lex.finish(it, s.ar) } ?: s.t("Any condition", "أي إكساء")) })
                    }
                }
            }
            val rows = locs.map { id ->
                val list = cards.filter { c -> c.status != "inactive" && (id == c.gov || id in listOfNotNull(c.city, c.hood, c.sub)) &&
                    (type == null || c.type == type) && (finish == null || c.finish == finish) &&
                    (size == null || (c.area != null && c.area >= size!!.first && c.area < size!!.second)) }
                id to aggOf(list)
            }
            item {
                Column(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState())) {
                    val metrics: List<Pair<String, (Agg) -> String>> = listOf(
                        s.t("Active ads", "إعلانات نشطة") to { a: Agg -> s.n(a.n) },
                        s.t("Median price", "وسيط السعر") to { a: Agg -> s.compact(a.med) },
                        s.t("Average price", "متوسط السعر") to { a: Agg -> s.compact(a.avg) },
                        s.t("Lowest", "الأدنى") to { a: Agg -> s.compact(a.min) },
                        s.t("Highest", "الأعلى") to { a: Agg -> s.compact(a.max) },
                        s.t("Avg $/m²", "متوسط سعر المتر") to { a: Agg -> a.ppm2Avg?.let { "$" + s.n(it) } ?: "—" },
                        s.t("Median $/m²", "وسيط سعر المتر") to { a: Agg -> a.ppm2Med?.let { "$" + s.n(it) } ?: "—" },
                        s.t("Average size", "متوسط المساحة") to { a: Agg -> a.areaAvg?.let { s.n(it) + s.t(" m²", " م²") } ?: "—" },
                        s.t("Types", "الأنواع") to { a: Agg -> a.types.entries.sortedByDescending { it.value }.take(3).joinToString("\n") { (vm.lex.type(it.key, s.ar) ?: "?") + " " + it.value } },
                    )
                    Row {
                        Text("", Modifier.width(120.dp))
                        rows.forEach { (id, _) -> Text(geo.name(id, s.ar) ?: id, Modifier.width(120.dp).padding(4.dp), fontWeight = FontWeight.Bold, color = chartColors[rows.indexOfFirst { it.first == id } % chartColors.size]) }
                    }
                    HorizontalDivider()
                    metrics.forEach { (label, fn) ->
                        Row(Modifier.padding(vertical = 6.dp)) {
                            Text(label, Modifier.width(120.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            rows.forEach { (_, a) -> Text(fn(a), Modifier.width(120.dp).padding(horizontal = 4.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                        }
                        HorizontalDivider()
                    }
                }
                Text(s.t("Advertised asking prices. Filters above make the comparison fairer.", "أسعار مطلوبة في الإعلانات. الفلاتر أعلاه تجعل المقارنة أدق."), fontSize = 11.sp, color = Muted,
                    modifier = Modifier.padding(top = 6.dp))
            }
            item {
                SectionHeader(s.t("Historical median price", "الوسيط التاريخي للسعر"))
                LineChart(locs.mapIndexed { i, id -> Series(geo.name(id, s.ar) ?: id, chartColors[i % chartColors.size], histSeries(market?.locs?.get(keyFor(id, geo)), 2)) },
                    Modifier.fillMaxWidth()) { s.compact(it) }
            }
        } else {
            val props = cmp.mapNotNull { byId[it.id] }
            if (props.isEmpty()) EmptyState(s.t("No properties to compare", "لا توجد عقارات للمقارنة"),
                s.t("Tap the ⇄ icon on a property page to add up to 4.", "اضغط أيقونة ⇄ في صفحة العقار لإضافة حتى 4 عقارات."))
            else LazyColumn(contentPadding = PaddingValues(12.dp)) {
                item {
                    Column(Modifier.horizontalScroll(rememberScrollState())) {
                        Row {
                            Text("", Modifier.width(110.dp))
                            props.forEach { p -> Text(p.title ?: p.id, Modifier.width(150.dp).padding(4.dp).clickable { nav("property/${p.id}") }, fontSize = 12.sp,
                                fontWeight = FontWeight.Bold, maxLines = 3, color = MaterialTheme.colorScheme.primary) }
                        }
                        val rowsP: List<Pair<String, (PCard) -> String>> = listOf(
                            s.field("price") to { c: PCard -> com.damascusproperty.app.ui.components.priceLine(c, s, "USD", vm.fx) },
                            s.t("$/m²", "سعر المتر") to { c: PCard -> c.usd?.let { u -> c.area?.takeIf { it > 0 }?.let { "$" + s.n(u / it) } } ?: "—" },
                            s.field("location") to { c: PCard -> com.damascusproperty.app.ui.components.placeText(c, geo, s.ar) },
                            s.field("type") to { c: PCard -> vm.lex.type(c.type, s.ar) ?: "—" },
                            s.field("area") to { c: PCard -> c.area?.let { s.n(it) + s.t(" m²", " م²") } ?: "—" },
                            s.field("beds") to { c: PCard -> s.n(c.beds) },
                            s.field("baths") to { c: PCard -> s.n(c.baths) },
                            s.field("floor") to { c: PCard -> s.floor(c.floor) },
                            s.field("finish") to { c: PCard -> vm.lex.finish(c.finish, s.ar) ?: "—" },
                            s.field("deed") to { c: PCard -> vm.lex.deed(c.deed, s.ar) ?: "—" },
                            s.field("furnished") to { c: PCard -> s.furnished(c.furnished) },
                            s.field("elevator") to { c: PCard -> s.yesNo(c.elevator) },
                            s.t("Ads / platforms", "الإعلانات / المنصات") to { c: PCard -> "${c.ads} · " + c.platforms.joinToString(", ") { s.platform(it) } },
                            s.t("Published", "تاريخ النشر") to { c: PCard -> s.date(c.published ?: c.firstSeen) },
                        )
                        rowsP.forEach { (label, fn) ->
                            Row(Modifier.padding(vertical = 6.dp)) {
                                Text(label, Modifier.width(110.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                props.forEach { p -> Text(fn(p), Modifier.width(150.dp).padding(horizontal = 4.dp), fontSize = 12.sp) }
                            }
                            HorizontalDivider()
                        }
                    }
                    TextButton(onClick = { vm.clearCompare() }) { Text(s.t("Clear comparison", "مسح المقارنة")) }
                }
            }
        }
    }
    if (picker) LocationPicker(geo, null, emptySet(), multi = false, onDone = { _, l -> locs = (locs + l).distinct().take(4); picker = false }, onDismiss = { picker = false })
}
