@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.damascusproperty.app.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.damascusproperty.app.domain.Export
import com.damascusproperty.app.domain.Filters
import com.damascusproperty.app.domain.SortMode
import com.damascusproperty.app.ui.LocalStr
import com.damascusproperty.app.ui.MainViewModel
import com.damascusproperty.app.ui.components.EmptyState
import com.damascusproperty.app.ui.components.LocationPicker
import com.damascusproperty.app.ui.components.PropertyCard
import com.damascusproperty.app.ui.components.SearchField
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(vm: MainViewModel, nav: (String) -> Unit) {
    val s = LocalStr.current
    val spec by vm.search.collectAsState()
    val results by vm.results.collectAsState()
    val geo by vm.geo.collectAsState()
    val meta by vm.meta.collectAsState()
    val favs by vm.favorites.collectAsState()
    val settings by vm.settings.collectAsState()
    val syncing by vm.syncing.collectAsState()
    val favIds = favs.map { it.id }.toSet()
    val cur = spec.filters.currency
    val fx = meta?.fx?.sypNewPerUsd
    val focus = remember { FocusRequester() }
    val fm = LocalFocusManager.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sortOpen by remember { mutableStateOf(false) }
    var exportOpen by remember { mutableStateOf(false) }
    var saveOpen by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val f = spec.filters

    LaunchedEffect(results) { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0) }

    fun label(): String = listOfNotNull(
        spec.query.takeIf { it.isNotBlank() },
        f.locs.mapNotNull { geo.name(it, s.ar) }.joinToString("، ").takeIf { it.isNotEmpty() } ?: f.gov?.let { geo.name(it, s.ar) },
        f.types.mapNotNull { vm.lex.type(it, s.ar) }.joinToString("، ").takeIf { it.isNotEmpty() },
        if (f.minPrice != null || f.maxPrice != null) "${s.compact(f.minPrice, cur)}–${s.compact(f.maxPrice, cur)}" else null,
    ).joinToString(" · ").ifEmpty { s.t("All properties", "كل العقارات") }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp)) {
            SearchField(spec.query, vm::setQuery, s.t("Search: apartment Mezzeh, شقة جرمانا, طابو…", "ابحث: شقة المزة، فيلا يعفور، طابو أخضر…"),
                focusRequester = focus, onSubmit = { fm.clearFocus(); vm.remember(spec, label()) })
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BadgedBox(badge = { if (f.count > 0) Badge { Text("${f.count}") } }) {
                    OutlinedButton(onClick = { nav("filters") }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                        Icon(Icons.Filled.Tune, null); Text(" " + s.t("Filters", "الفلاتر"))
                    }
                }
                OutlinedButton(onClick = { picker = true }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Icon(Icons.Filled.LocationOn, null); Text(" " + s.t("Location", "الموقع"))
                }
                Box {
                    OutlinedButton(onClick = { sortOpen = true }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                        Icon(Icons.AutoMirrored.Filled.List, null); Text(" " + s.sort(spec.sort), maxLines = 1, fontSize = 12.sp)
                    }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        SortMode.entries.forEach { m ->
                            DropdownMenuItem(text = { Text(s.sort(m)) }, onClick = { vm.setSort(m); sortOpen = false })
                        }
                    }
                }
            }
            if (f.locs.isNotEmpty() || f.gov != null || f.types.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (f.locs.isEmpty() && f.gov != null) InputChip(selected = true, onClick = { vm.setFilters(f.copy(gov = null)) },
                    label = { Text((geo.name(f.gov, s.ar) ?: f.gov) + "  ✕") })
                f.locs.forEach { id ->
                    InputChip(selected = true, onClick = { vm.setFilters(f.copy(locs = f.locs - id)) }, label = { Text((geo.name(id, s.ar) ?: id) + "  ✕") })
                }
                f.types.forEach { t ->
                    InputChip(selected = true, onClick = { vm.setFilters(f.copy(types = f.types - t)) }, label = { Text((vm.lex.type(t, s.ar) ?: t) + "  ✕") })
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(results?.let { s.t("${it.size} properties", "${it.size} عقار") } ?: "", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                IconButton(onClick = { nav("map") }) { Icon(Icons.Filled.Map, s.t("Map", "الخريطة")) }
                IconButton(onClick = { saveOpen = true }) { Icon(Icons.Filled.BookmarkAdd, s.t("Save search", "حفظ البحث")) }
                Box {
                    IconButton(onClick = { exportOpen = true }) { Icon(Icons.Filled.FileDownload, s.t("Export", "تصدير")) }
                    DropdownMenu(expanded = exportOpen, onDismissRequest = { exportOpen = false }) {
                        DropdownMenuItem(text = { Text(s.t("Export to Excel", "تصدير إلى Excel")) }, onClick = {
                            exportOpen = false
                            scope.launch { Export.share(ctx, Export.xlsx(ctx, results ?: emptyList(), geo, vm.lex, s, fx)) }
                        })
                        DropdownMenuItem(text = { Text(s.t("Export to PDF", "تصدير إلى PDF")) }, onClick = {
                            exportOpen = false
                            scope.launch { Export.share(ctx, Export.pdf(ctx, label(), results ?: emptyList(), geo, vm.lex, s, cur, fx)) }
                        })
                    }
                }
            }
        }
        val list = results
        when {
            list == null || (syncing && list.isEmpty()) -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> EmptyState(s.t("No matching properties", "لا توجد عقارات مطابقة"),
                s.t("Try a wider area, price or fewer filters.", "جرّب منطقة أوسع أو سعراً مختلفاً أو فلاتر أقل."),
                s.t("Clear filters", "مسح الفلاتر")) { vm.setFilters(Filters(currency = cur)); vm.setQuery("") }
            else -> LazyColumn(state = listState, contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(list, key = { it.id }) { c ->
                    PropertyCard(c, geo, vm.lex, cur, fx, c.id in favIds, { vm.toggleFavorite(c) },
                        { vm.remember(spec, label()); nav("property/${c.id}") })
                }
            }
        }
    }
    if (picker) LocationPicker(geo, f.gov, f.locs, onDone = { g, l ->
        vm.setFilters(f.copy(gov = if (l.isEmpty()) g else (l.firstOrNull()?.let { geo.govOf(it) } ?: g), locs = l)); picker = false
    }, onDismiss = { picker = false })
    if (saveOpen) {
        var name by remember { mutableStateOf(label()) }
        var alert by remember { mutableStateOf(true) }
        AlertDialog(onDismissRequest = { saveOpen = false },
            title = { Text(s.t("Save this search", "حفظ هذا البحث")) },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text(s.t("Name", "الاسم")) }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Checkbox(alert, { alert = it })
                        Text(s.t("Notify me when a matching ad appears", "نبّهني عند ظهور إعلان مطابق"))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.saveSearch(name, spec, alert); saveOpen = false }) { Text(s.t("Save", "حفظ")) } },
            dismissButton = { TextButton(onClick = { saveOpen = false }) { Text(s.t("Cancel", "إلغاء")) } })
    }
}

@Composable
fun FiltersScreen(vm: MainViewModel, back: () -> Unit) {
    val s = LocalStr.current
    val spec by vm.search.collectAsState()
    val geo by vm.geo.collectAsState()
    val results by vm.results.collectAsState()
    var f by remember { mutableStateOf(spec.filters) }
    var picker by remember { mutableStateOf(false) }
    LaunchedEffect(f) { vm.setFilters(f) }

    Scaffold(topBar = {
        TopAppBar(title = { Text(s.t("Filters", "الفلاتر")) },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
            actions = { TextButton(onClick = { f = Filters(currency = f.currency) }) { Text(s.t("Reset", "إعادة ضبط")) } })
    }, bottomBar = {
        Button(onClick = back, modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Text(s.t("Show ${results?.size ?: 0} properties", "عرض ${results?.size ?: 0} عقار"))
        }
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Group(s.t("Governorate", "المحافظة")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(null, "damascus", "rural").forEach { g ->
                        FilterChip(selected = f.gov == g, onClick = { f = f.copy(gov = g, locs = f.locs.filter { geo.govOf(it) == g }.toSet()) },
                            label = { Text(g?.let { geo.name(it, s.ar) } ?: s.t("Both", "الاثنتان")) })
                    }
                }
            }
            Group(s.t("City, town or neighborhood", "المدينة أو البلدة أو الحي")) {
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.LocationOn, null)
                    Text(" " + (if (f.locs.isEmpty()) s.t("Any location", "أي موقع") else f.locs.mapNotNull { geo.name(it, s.ar) }.joinToString("، ")), maxLines = 2)
                }
            }
            Group(s.t("Property type", "نوع العقار")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    vm.lex.data.types.keys.forEach { t ->
                        FilterChip(selected = t in f.types, onClick = { f = f.copy(types = if (t in f.types) f.types - t else f.types + t) },
                            label = { Text(vm.lex.type(t, s.ar) ?: t) })
                    }
                }
            }
            Group(s.t("Price", "السعر")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("USD", "SYP").forEach { c ->
                        FilterChip(selected = f.currency == c, onClick = { if (f.currency != c) f = f.copy(currency = c, minPrice = null, maxPrice = null) },
                            label = { Text(if (c == "USD") s.t("US dollar", "دولار") else s.t("Syrian pound (new)", "ليرة سورية (جديدة)")) })
                    }
                }
                RangeFields(f.minPrice, f.maxPrice, s.t("Min", "من"), s.t("Max", "إلى")) { a, b -> f = f.copy(minPrice = a, maxPrice = b) }
                if (f.currency == "SYP" && vm.fx == null) Text(s.t("No exchange rate is set, so only ads priced in pounds can match.", "لم يُحدَّد سعر صرف، لذا تظهر فقط الإعلانات المسعّرة بالليرة."),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    if (f.currency == "USD") listOf(40_000.0 to 80_000.0, 50_000.0 to 85_000.0, 80_000.0 to 150_000.0, 150_000.0 to 400_000.0).forEach { (a, b) ->
                        FilterChip(selected = f.minPrice == a && f.maxPrice == b, onClick = { f = f.copy(minPrice = a, maxPrice = b) },
                            label = { Text("${s.compact(a)}–${s.compact(b)}", fontSize = 12.sp) })
                    }
                }
            }
            Group(s.t("Area (m²)", "المساحة (م²)")) {
                RangeFields(f.minArea, f.maxArea, s.t("Min", "من"), s.t("Max", "إلى")) { a, b -> f = f.copy(minArea = a, maxArea = b) }
            }
            Group(s.t("Bedrooms (at least)", "غرف النوم (على الأقل)")) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null, 1, 2, 3, 4, 5).forEach { n ->
                        FilterChip(selected = f.minBeds == n, onClick = { f = f.copy(minBeds = n) }, label = { Text(n?.let { "$it+" } ?: s.t("Any", "أي")) })
                    }
                }
            }
            Group(s.t("Bathrooms (at least)", "الحمامات (على الأقل)")) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null, 1, 2, 3).forEach { n ->
                        FilterChip(selected = f.minBaths == n, onClick = { f = f.copy(minBaths = n) }, label = { Text(n?.let { "$it+" } ?: s.t("Any", "أي")) })
                    }
                }
            }
            Group(s.t("Floor", "الطابق")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Triple(null, null, s.t("Any", "أي")), Triple(-1, 0, s.t("Ground / basement", "أرضي / قبو")),
                        Triple(1, 3, s.t("1st–3rd", "الأول–الثالث")), Triple(4, 40, s.t("4th and above", "الرابع فما فوق"))).forEach { (a, b, l) ->
                        FilterChip(selected = f.minFloor == a && f.maxFloor == b, onClick = { f = f.copy(minFloor = a, maxFloor = b) }, label = { Text(l) })
                    }
                }
            }
            Group(s.t("Building condition / finishing", "حالة البناء / الإكساء")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    vm.lex.data.finishes.keys.forEach { k ->
                        FilterChip(selected = k in f.finishes, onClick = { f = f.copy(finishes = if (k in f.finishes) f.finishes - k else f.finishes + k) },
                            label = { Text(vm.lex.finish(k, s.ar) ?: k) })
                    }
                }
            }
            Group(s.t("Furnished", "الفرش")) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null, "yes", "no").forEach { v ->
                        FilterChip(selected = f.furnished == v, onClick = { f = f.copy(furnished = v) },
                            label = { Text(if (v == null) s.t("Any", "أي") else s.furnished(v)) })
                    }
                }
            }
            Group(s.t("Title deed type", "نوع الملكية")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    vm.lex.data.deeds.keys.forEach { k ->
                        FilterChip(selected = k in f.deeds, onClick = { f = f.copy(deeds = if (k in f.deeds) f.deeds - k else f.deeds + k) },
                            label = { Text(vm.lex.deed(k, s.ar) ?: k) })
                    }
                }
            }
            Group(s.t("Advertiser", "المعلن")) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null, "owner", "agent").forEach { v ->
                        FilterChip(selected = f.owner == v, onClick = { f = f.copy(owner = v) }, label = { Text(if (v == null) s.t("Any", "أي") else s.owner(v)) })
                    }
                }
            }
            Group(s.t("Published", "تاريخ النشر")) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null, 1, 7, 30).forEach { d ->
                        FilterChip(selected = f.recentDays == d, onClick = { f = f.copy(recentDays = d) },
                            label = { Text(when (d) { null -> s.t("Any time", "أي وقت"); 1 -> s.t("24 h", "24 ساعة"); else -> s.t("$d days", "$d يوم") }) })
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Toggle(s.t("Recently reduced price", "انخفض سعرها مؤخراً"), f.reduced) { f = f.copy(reduced = it) }
            Toggle(s.t("Verified information only", "معلومات موثّقة فقط"), f.verifiedOnly) { f = f.copy(verifiedOnly = it) }
            Toggle(s.t("Advertised on several platforms / possible duplicates", "معلن على عدة منصات / تكرار محتمل"), f.duplicatesOnly) { f = f.copy(duplicatesOnly = it) }
            Toggle(s.t("With photos", "مع صور"), f.withPhotos) { f = f.copy(withPhotos = it) }
            Toggle(s.t("Include ads no longer listed", "تضمين إعلانات لم تعد معروضة"), f.includeInactive) { f = f.copy(includeInactive = it) }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (picker) LocationPicker(geo, f.gov, f.locs, onDone = { g, l ->
        f = f.copy(gov = if (l.isEmpty()) g else (l.firstOrNull()?.let { geo.govOf(it) } ?: g), locs = l); picker = false
    }, onDismiss = { picker = false })
}

@Composable
fun Group(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 14.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 6.dp))
        content()
    }
}

@Composable
fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(value, onChange)
    }
}

@Composable
fun RangeFields(min: Double?, max: Double?, minLabel: String, maxLabel: String, onChange: (Double?, Double?) -> Unit) {
    var a by remember(min) { mutableStateOf(min?.toLong()?.toString() ?: "") }
    var b by remember(max) { mutableStateOf(max?.toLong()?.toString() ?: "") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(a, { a = it.filter(Char::isDigit); onChange(a.toDoubleOrNull(), b.toDoubleOrNull()) }, label = { Text(minLabel) },
            singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(b, { b = it.filter(Char::isDigit); onChange(a.toDoubleOrNull(), b.toDoubleOrNull()) }, label = { Text(maxLabel) },
            singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    }
}
