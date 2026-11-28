@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.damascusproperty.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.damascusproperty.app.domain.Filters
import com.damascusproperty.app.domain.SearchSpec
import com.damascusproperty.app.domain.SortMode
import com.damascusproperty.app.domain.parseTime
import com.damascusproperty.app.ui.LocalStr
import com.damascusproperty.app.ui.MainViewModel
import com.damascusproperty.app.ui.components.EmptyState
import com.damascusproperty.app.ui.components.LocationPicker
import com.damascusproperty.app.ui.components.PropertyCard
import com.damascusproperty.app.ui.components.SectionHeader
import com.damascusproperty.app.ui.components.StatTile
import com.damascusproperty.app.ui.theme.Gold
import com.damascusproperty.app.ui.theme.Green
import com.damascusproperty.app.ui.theme.Navy

@Composable
fun HomeScreen(vm: MainViewModel, nav: (String) -> Unit, openSearch: () -> Unit) {
    val s = LocalStr.current
    val cards by vm.cards.collectAsState()
    val geo by vm.geo.collectAsState()
    val meta by vm.meta.collectAsState()
    val market by vm.market.collectAsState()
    val favs by vm.favorites.collectAsState()
    val syncing by vm.syncing.collectAsState()
    val err by vm.syncError.collectAsState()
    val loaded by vm.loaded.collectAsState()
    val settings by vm.settings.collectAsState()
    val cur = settings?.currency ?: "USD"
    val fx = meta?.fx?.sypNewPerUsd
    val favIds = favs.map { it.id }.toSet()

    var gov by remember { mutableStateOf<String?>(null) }
    var locs by remember { mutableStateOf(setOf<String>()) }
    var type by remember { mutableStateOf<String?>(null) }
    var minP by remember { mutableStateOf("") }
    var maxP by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf(false) }

    val active = cards.filter { it.status != "inactive" }
    val latest = active.sortedByDescending { parseTime(it.published ?: it.firstSeen) }.take(10)
    val reduced = active.filter { it.drop != null || it.reducedText == true }.sortedByDescending { parseTime(it.dropAt ?: it.updated) }.take(10)
    val dups = active.filter { it.ads > 1 }.sortedByDescending { parseTime(it.updated) }.take(10)
    val popular = market?.locs?.entries?.filter { it.key.startsWith("hood:") || it.key.startsWith("city:") }
        ?.sortedByDescending { it.value.n }?.take(10) ?: emptyList()

    PullToRefreshBox(isRefreshing = syncing, onRefresh = { vm.refresh(force = true) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Navy, Green))).padding(18.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(s.t("Damascus Property Intelligence", "دليل عقارات دمشق الذكي"), color = Color.White,
                                    style = MaterialTheme.typography.headlineSmall)
                                Text(s.t("Every for-sale ad in Damascus & Rural Damascus, in one place", "كل إعلانات البيع في دمشق وريفها في مكان واحد"),
                                    color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
                            }
                            IconButton(onClick = { nav("favorites") }) { Icon(Icons.Filled.Favorite, null, tint = Color.White) }
                        }
                        Spacer(Modifier.height(14.dp))
                        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.padding(14.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(null to s.t("All", "الكل"), "damascus" to (geo.name("damascus", s.ar) ?: ""), "rural" to (geo.name("rural", s.ar) ?: "")).forEach { (id, label) ->
                                        FilterChip(selected = gov == id, onClick = { gov = id; locs = emptySet() }, label = { Text(label) })
                                    }
                                }
                                OutlinedTextField(
                                    value = if (locs.isEmpty()) "" else locs.mapNotNull { geo.name(it, s.ar) }.joinToString("، "),
                                    onValueChange = {}, readOnly = true, singleLine = true, enabled = false,
                                    label = { Text(s.t("City / neighborhood", "المدينة / الحي")) },
                                    placeholder = { Text(s.t("Any — tap to choose", "أي موقع — اضغط للاختيار")) },
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clickable { picker = true },
                                )
                                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("apartment", "house", "villa", "land", "commercial").forEach { t ->
                                        FilterChip(selected = type == t, onClick = { type = if (type == t) null else t },
                                            label = { Text(vm.lex.type(t, s.ar) ?: t, fontSize = 12.sp) })
                                    }
                                }
                                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(minP, { minP = it.filter(Char::isDigit) }, singleLine = true, modifier = Modifier.weight(1f),
                                        label = { Text(s.t("Min price ($cur)", "أدنى سعر ($cur)")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                                    OutlinedTextField(maxP, { maxP = it.filter(Char::isDigit) }, singleLine = true, modifier = Modifier.weight(1f),
                                        label = { Text(s.t("Max price ($cur)", "أعلى سعر ($cur)")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                                }
                                Button(onClick = {
                                    vm.searchWith(SearchSpec(filters = Filters(
                                        gov = gov ?: locs.firstOrNull()?.let { geo.govOf(it) }, locs = locs, types = setOfNotNull(type),
                                        minPrice = minP.toDoubleOrNull(), maxPrice = maxP.toDoubleOrNull(), currency = cur)))
                                    openSearch()
                                }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                                    Icon(Icons.Filled.Search, null); Text("  " + s.t("Search properties", "ابحث عن عقار"))
                                }
                            }
                        }
                    }
                }
            }
            if (err != null && cards.isEmpty()) item {
                EmptyState(s.t("Could not load properties", "تعذّر تحميل العقارات"), err, s.t("Try again", "حاول مجدداً")) { vm.refresh(true) }
            }
            if (cards.isEmpty() && err == null) item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    if (!loaded || syncing) CircularProgressIndicator()
                    else EmptyState(s.t("No properties yet", "لا توجد عقارات بعد"), s.t("The collector publishes the first results within minutes.", "يظهر أول ما يجمعه النظام خلال دقائق."))
                }
            }
            item {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RegionTile(s.t("Damascus", "دمشق"), market?.locs?.get("gov:damascus")?.n ?: 0, Icons.Filled.Apartment, Navy, Modifier.weight(1f)) { nav("region/damascus") }
                    RegionTile(s.t("Rural Damascus", "ريف دمشق"), market?.locs?.get("gov:rural")?.n ?: 0, Icons.Filled.Terrain, Green, Modifier.weight(1f)) { nav("region/rural") }
                }
            }
            if (meta != null) item {
                val d = market?.locs?.get("gov:damascus"); val r = market?.locs?.get("gov:rural")
                Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(s.t("Active listings", "إعلانات نشطة"), s.n(meta!!.active), Modifier.weight(1f))
                    StatTile(s.t("Median · Damascus", "الوسيط · دمشق"), s.compact(d?.price?.med), Modifier.weight(1f), color = Navy)
                    StatTile(s.t("Median · Rural", "الوسيط · الريف"), s.compact(r?.price?.med), Modifier.weight(1f), color = Green)
                }
                Text(s.t("Advertised asking prices, not completed sales · updated ", "أسعار مطلوبة في الإعلانات وليست أسعار بيع فعلية · آخر تحديث ") + s.relative(meta!!.generatedAt),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            if (popular.isNotEmpty()) item {
                Column(Modifier.padding(horizontal = 14.dp)) {
                    SectionHeader(s.t("Most active locations", "أكثر المواقع نشاطاً"), s.t("Map", "الخريطة")) { nav("map") }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        popular.forEach { (k, v) ->
                            val id = k.substringAfter(':')
                            Column(Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface)
                                .clickable { nav("market/$k") }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(geo.name(id, s.ar) ?: id, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text("${v.n} · ${s.compact(v.price.med)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            fun section(title: String, list: List<com.damascusproperty.app.data.Card>, spec: SearchSpec) {
                if (list.isEmpty()) return
                item {
                    Column(Modifier.padding(horizontal = 14.dp)) {
                        SectionHeader(title, s.t("See all", "عرض الكل")) { vm.searchWith(spec); openSearch() }
                    }
                }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(list, key = { it.id }) { c ->
                            Box(Modifier.width(290.dp)) {
                                PropertyCard(c, geo, vm.lex, cur, fx, c.id in favIds, { vm.toggleFavorite(c) }, { nav("property/${c.id}") })
                            }
                        }
                    }
                }
            }
            section(s.t("Latest advertisements", "أحدث الإعلانات"), latest, SearchSpec(sort = SortMode.NEWEST))
            section(s.t("Price reduced", "انخفض سعرها"), reduced, SearchSpec(filters = Filters(reduced = true)))
            section(s.t("Same property on several platforms", "نفس العقار على عدة منصات"), dups, SearchSpec(filters = Filters(duplicatesOnly = true)))
            item {
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(s.t("Map", "الخريطة"), Icons.Filled.Map, Modifier.weight(1f)) { nav("map") }
                    QuickTile(s.t("Market reports", "تقارير السوق"), Icons.Filled.Apartment, Modifier.weight(1f)) { nav("marketHome") }
                }
            }
        }
    }
    if (picker) LocationPicker(geo, gov, locs, onDone = { g, l -> gov = g; locs = l; picker = false }, onDismiss = { picker = false })
}

@Composable
private fun RegionTile(title: String, count: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) {
    val s = LocalStr.current
    Card(modifier.clickable(onClick = onClick), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = color)) {
        Column(Modifier.padding(16.dp)) {
            Icon(icon, null, tint = Gold)
            Text(title, color = Color.White, style = MaterialTheme.typography.titleLarge)
            Text(s.t("$count properties", "$count عقار"), color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
        }
    }
}

@Composable
private fun QuickTile(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.clickable(onClick = onClick), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(title, fontWeight = FontWeight.SemiBold)
        }
    }
}
