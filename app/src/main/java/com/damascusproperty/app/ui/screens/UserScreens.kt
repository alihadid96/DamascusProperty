@file:OptIn(ExperimentalMaterial3Api::class)

package com.damascusproperty.app.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.damascusproperty.app.BuildConfig
import com.damascusproperty.app.ui.LocalStr
import com.damascusproperty.app.ui.MainViewModel
import com.damascusproperty.app.ui.components.EmptyState
import com.damascusproperty.app.ui.components.Pill
import com.damascusproperty.app.ui.components.PropertyCard
import com.damascusproperty.app.ui.components.SectionHeader
import com.damascusproperty.app.ui.theme.Bad
import com.damascusproperty.app.ui.theme.Good
import com.damascusproperty.app.ui.theme.Muted
import com.damascusproperty.app.ui.theme.Warn

@Composable
fun FavoritesScreen(vm: MainViewModel, nav: (String) -> Unit, back: () -> Unit, startTab: Int = 0) {
    val s = LocalStr.current
    val favs by vm.favorites.collectAsState()
    val saved by vm.saved.collectAsState()
    val hist by vm.history.collectAsState()
    val alerts by vm.alerts.collectAsState()
    val byId by vm.byId.collectAsState()
    val geo by vm.geo.collectAsState()
    val settings by vm.settings.collectAsState()
    val meta by vm.meta.collectAsState()
    var tab by remember { mutableIntStateOf(startTab) }
    val cur = settings?.currency ?: "USD"
    Scaffold(topBar = {
        TopAppBar(title = { Text(s.t("My properties", "عقاراتي")) }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } })
    }) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text(s.t("Saved", "المفضلة"), fontSize = 13.sp) })
                Tab(tab == 1, { tab = 1 }, text = { Text(s.t("Searches", "البحوث"), fontSize = 13.sp) })
                Tab(tab == 2, { tab = 2 }, text = { Text(s.t("History", "السجل"), fontSize = 13.sp) })
                Tab(tab == 3, { tab = 3 }, text = { Text(s.t("Alerts", "التنبيهات"), fontSize = 13.sp) })
            }
            when (tab) {
                0 -> if (favs.isEmpty()) EmptyState(s.t("No saved properties", "لا توجد عقارات محفوظة"), s.t("Tap ♡ on any property. You'll be alerted when its price drops or it appears on another platform.", "اضغط ♡ على أي عقار لتصلك تنبيهات عند انخفاض سعره أو ظهوره على منصة أخرى."))
                else LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(favs, key = { it.id }) { f ->
                        val c = byId[f.id]
                        if (c == null) Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s.t("This property is no longer in the feed.", "لم يعد هذا العقار موجوداً في البيانات."), Modifier.weight(1f), color = Muted)
                            IconButton(onClick = { vm.toggleFavoriteId(f.id) }) { Icon(Icons.Filled.Delete, null) }
                        } else PropertyCard(c, geo, vm.lex, cur, meta?.fx?.sypNewPerUsd, true, { vm.toggleFavorite(c) }, { nav("property/${c.id}") }, compact = true)
                    }
                }
                1 -> if (saved.isEmpty()) EmptyState(s.t("No saved searches", "لا توجد بحوث محفوظة"), s.t("Use the bookmark button on the search screen.", "استخدم زر الحفظ في شاشة البحث."))
                else LazyColumn(contentPadding = PaddingValues(14.dp)) {
                    items(saved, key = { it.id }) { sv ->
                        Row(Modifier.fillMaxWidth().clickable { vm.repo.parseSpec(sv.spec)?.let { vm.searchWith(it); nav("search") } }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(sv.name, fontWeight = FontWeight.Medium)
                                Text(s.t("Matches now: ", "المطابق الآن: ") + (vm.repo.parseSpec(sv.spec)?.let { sp -> vm.engine.value.search(vm.cards.value, sp, vm.fx).size } ?: 0),
                                    fontSize = 12.sp, color = Muted)
                            }
                            Text(s.t("Alert", "تنبيه"), fontSize = 12.sp)
                            Switch(sv.alert, { vm.updateSaved(sv.copy(alert = it)); if (it) vm.setNotify(true) })
                            IconButton(onClick = { vm.deleteSaved(sv.id) }) { Icon(Icons.Filled.Delete, null) }
                        }
                        HorizontalDivider()
                    }
                }
                2 -> if (hist.isEmpty()) EmptyState(s.t("No search history", "لا يوجد سجل بحث"))
                else LazyColumn(contentPadding = PaddingValues(14.dp)) {
                    item { TextButton(onClick = { vm.clearHistory() }) { Text(s.t("Clear history", "مسح السجل")) } }
                    items(hist, key = { it.id }) { h ->
                        Row(Modifier.fillMaxWidth().clickable { vm.repo.parseSpec(h.spec)?.let { vm.searchWith(it); nav("search") } }.padding(vertical = 10.dp)) {
                            Text(h.label, Modifier.weight(1f))
                            Text(s.relative(java.time.Instant.ofEpochMilli(h.at).toString()), fontSize = 12.sp, color = Muted)
                        }
                        HorizontalDivider()
                    }
                }
                else -> if (alerts.isEmpty()) EmptyState(s.t("No alerts yet", "لا توجد تنبيهات بعد"), s.t("Alerts appear here for price drops, new ads of saved properties and saved-search matches.", "تظهر هنا تنبيهات انخفاض الأسعار والإعلانات الجديدة للعقارات المحفوظة ومطابقات البحوث."))
                else LazyColumn(contentPadding = PaddingValues(14.dp)) {
                    item { TextButton(onClick = { vm.clearAlerts() }) { Text(s.t("Clear alerts", "مسح التنبيهات")) } }
                    items(alerts, key = { it.id }) { a ->
                        Column(Modifier.fillMaxWidth().clickable { a.propertyId?.let { nav("property/$it") } ?: nav("search") }.padding(vertical = 8.dp)) {
                            Row { Text(a.title, Modifier.weight(1f), fontWeight = FontWeight.Medium); Text(s.relative(java.time.Instant.ofEpochMilli(a.at).toString()), fontSize = 11.sp, color = Muted) }
                            Text(a.body, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreItem(icon: ImageVector, title: String, sub: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            if (sub != null) Text(sub, fontSize = 12.sp, color = Muted)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Muted)
    }
    HorizontalDivider()
}

@Composable
fun MoreScreen(vm: MainViewModel, nav: (String) -> Unit) {
    val s = LocalStr.current
    val settings by vm.settings.collectAsState()
    val meta by vm.meta.collectAsState()
    LazyColumn(contentPadding = PaddingValues(16.dp)) {
        item {
            Text(s.t("More", "المزيد"), style = MaterialTheme.typography.headlineSmall)
            MoreItem(Icons.Filled.Apartment, s.t("Damascus", "دمشق"), s.t("Neighborhoods and their listings", "الأحياء وإعلاناتها")) { nav("region/damascus") }
            MoreItem(Icons.Filled.Terrain, s.t("Rural Damascus", "ريف دمشق"), s.t("Towns, villages and their listings", "المدن والبلدات وإعلاناتها")) { nav("region/rural") }
            MoreItem(Icons.Filled.BarChart, s.t("Market intelligence", "ذكاء السوق"), s.t("Reports for every city and neighborhood", "تقارير لكل مدينة وحي")) { nav("marketHome") }
            MoreItem(Icons.Filled.Favorite, s.t("Favorites, saved searches & alerts", "المفضلة والبحوث المحفوظة والتنبيهات")) { nav("favorites") }
            MoreItem(Icons.Filled.Source, s.t("Data sources", "مصادر البيانات"), meta?.let { s.t("${it.sources.count { x -> x.status == "ok" }} connected", "${it.sources.count { x -> x.status == "ok" }} متصل") }) { nav("sources") }
            MoreItem(Icons.Filled.AdminPanelSettings, s.t("Administration", "الإدارة"),
                if (settings?.adminToken.isNullOrBlank()) s.t("Sign in with a GitHub token", "تسجيل الدخول برمز GitHub") else s.t("Signed in as ${settings?.adminUser}", "مسجّل كـ ${settings?.adminUser}")) { nav("admin") }
            MoreItem(Icons.Filled.Settings, s.t("Settings", "الإعدادات")) { nav("settings") }
            MoreItem(Icons.Filled.Info, s.t("About", "حول التطبيق"), "v${BuildConfig.VERSION_NAME}") { nav("about") }
        }
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel, back: () -> Unit) {
    val s = LocalStr.current
    val st by vm.settings.collectAsState()
    val meta by vm.meta.collectAsState()
    val syncing by vm.syncing.collectAsState()
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> vm.setNotify(ok) }
    Scaffold(topBar = {
        TopAppBar(title = { Text(s.t("Settings", "الإعدادات")) }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                SectionHeader(s.t("Language", "اللغة"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(st?.lang == "ar", { vm.setLang("ar") }, label = { Text("العربية") })
                    FilterChip(st?.lang == "en", { vm.setLang("en") }, label = { Text("English") })
                }
                SectionHeader(s.t("Appearance", "المظهر"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system" to s.t("System", "النظام"), "light" to s.t("Light", "فاتح"), "dark" to s.t("Dark", "داكن")).forEach { (k, l) ->
                        FilterChip(st?.theme == k, { vm.setTheme(k) }, label = { Text(l) })
                    }
                }
                SectionHeader(s.t("Currency", "العملة"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(st?.currency == "USD", { vm.setCurrency("USD") }, label = { Text(s.t("US dollar", "الدولار")) })
                    FilterChip(st?.currency == "SYP", { vm.setCurrency("SYP") }, label = { Text(s.t("Syrian pound (new)", "الليرة السورية (الجديدة)")) })
                }
                Text(meta?.fx?.sypNewPerUsd?.let { s.t("Conversion rate set by the admin: ${s.n(it)} SYP per USD", "سعر التحويل المحدد من الإدارة: ${s.n(it)} ل.س للدولار") }
                    ?: s.t("No conversion rate is set — prices stay in the currency of each ad.", "لا يوجد سعر تحويل — تبقى الأسعار بعملة كل إعلان."), fontSize = 12.sp, color = Muted)
                SectionHeader(s.t("Notifications", "الإشعارات"))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.t("Price drops, new ads for saved properties, saved-search matches", "انخفاض الأسعار، إعلانات جديدة للعقارات المحفوظة، مطابقات البحوث"), Modifier.weight(1f))
                    Switch(st?.notify == true, { on ->
                        if (on && Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.setNotify(on)
                    })
                }
                SectionHeader(s.t("Data", "البيانات"))
                Text(s.t("Last update: ", "آخر تحديث: ") + s.relative(meta?.generatedAt) + " · " + s.t("${meta?.count ?: 0} properties", "${meta?.count ?: 0} عقار"))
                TextButton(enabled = !syncing, onClick = { vm.refresh(force = true) }) { Text(s.t("Refresh now", "تحديث الآن")) }
                Text(s.t("Favorites, saved searches, history and alerts are stored only on this phone. No account is needed.",
                    "المفضلة والبحوث المحفوظة والسجل والتنبيهات محفوظة على هذا الهاتف فقط. لا حاجة لحساب."), fontSize = 12.sp, color = Muted)
            }
        }
    }
}

@Composable
fun SourcesScreen(vm: MainViewModel, back: () -> Unit) {
    val s = LocalStr.current
    val ctx = LocalContext.current
    val meta by vm.meta.collectAsState()
    Scaffold(topBar = {
        TopAppBar(title = { Text(s.t("Data sources", "مصادر البيانات")) }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                Text(s.t("Only publicly accessible ads are collected: public Telegram channels, websites as their robots.txt allows, official APIs and manual imports. Private groups and logins are never used.",
                    "تُجمع الإعلانات المتاحة للعامة فقط: قنوات تيليغرام العامة، والمواقع حسب ما يسمح به ملف robots.txt، والواجهات الرسمية، والإدخال اليدوي. لا تُستخدم المجموعات الخاصة أو تسجيلات الدخول."),
                    fontSize = 13.sp, color = Muted)
            }
            items(meta?.sources ?: emptyList(), key = { it.id }) { src ->
                Card(Modifier.fillMaxWidth().padding(top = 10.dp).clickable { src.url?.let { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(src.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            SourceStatus(src.status, src.enabled)
                        }
                        Text("${s.platform(src.platform)} · ${s.t("${src.count} properties", "${src.count} عقار")}" +
                            (src.lastOk?.let { " · " + s.t("checked ", "آخر فحص ") + s.relative(it) } ?: ""), fontSize = 12.sp, color = Muted)
                        src.note?.let { Text(it, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                        if (src.status == "error") src.lastError?.let { Text(it, fontSize = 11.sp, color = Bad) }
                    }
                }
            }
        }
    }
}

@Composable
fun SourceStatus(status: String, enabled: Boolean) {
    val s = LocalStr.current
    when {
        !enabled -> Pill(s.t("Disabled", "معطّل"), Muted)
        status == "ok" -> Pill(s.t("Connected", "متصل"), Good)
        status == "needs_config" -> Pill(s.t("Requires configuration", "يحتاج إعداد"), Warn)
        status == "error" -> Pill(s.t("Error", "خطأ"), Bad)
        else -> Pill(s.t("Pending", "بالانتظار"), Muted)
    }
}

@Composable
fun AboutScreen(back: () -> Unit) {
    val s = LocalStr.current
    Scaffold(topBar = {
        TopAppBar(title = { Text(s.t("About", "حول التطبيق")) }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp)) {
            Text(s.t("Damascus Property Intelligence", "دليل عقارات دمشق الذكي"), style = MaterialTheme.typography.titleLarge)
            Text("v${BuildConfig.VERSION_NAME}", color = Muted)
            Text(s.t(
                "This app gathers publicly published for-sale ads for Damascus and Rural Damascus, recognises the same property advertised on different platforms, and compares asking prices. Prices are what advertisers ask, not completed sales. Details are as stated by the advertiser unless marked verified. A removed ad is not treated as sold. Always inspect the property and verify the title deed before paying.",
                "يجمع هذا التطبيق إعلانات البيع المنشورة للعامة في دمشق وريف دمشق، ويتعرّف على نفس العقار المعلن على منصات مختلفة، ويقارن الأسعار المطلوبة. الأسعار هي ما يطلبه المعلنون وليست أسعار بيع منفّذة. التفاصيل حسب المعلن ما لم تُعلَّم موثّقة. حذف الإعلان لا يعني أن العقار بيع. عاين العقار وتحقّق من سند الملكية دائماً قبل الدفع."),
                modifier = Modifier.padding(top = 12.dp))
            Text(s.t("Map data © OpenStreetMap contributors.", "بيانات الخريطة © مساهمو OpenStreetMap."), fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 12.dp))
        }
    }
}
