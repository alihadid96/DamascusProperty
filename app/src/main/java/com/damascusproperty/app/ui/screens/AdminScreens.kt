@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.damascusproperty.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.damascusproperty.app.data.Commit
import com.damascusproperty.app.data.GitHubAdmin
import com.damascusproperty.app.data.GitHubAdmin.Companion.arr
import com.damascusproperty.app.data.GitHubAdmin.Companion.obj
import com.damascusproperty.app.data.GitHubAdmin.Companion.with
import com.damascusproperty.app.data.Issue
import com.damascusproperty.app.data.PropertyDetail
import com.damascusproperty.app.domain.Export
import com.damascusproperty.app.ui.LocalStr
import com.damascusproperty.app.ui.MainViewModel
import com.damascusproperty.app.ui.components.Bars
import com.damascusproperty.app.ui.components.LocationPicker
import com.damascusproperty.app.ui.components.SectionHeader
import com.damascusproperty.app.ui.components.StatTile
import com.damascusproperty.app.ui.theme.Bad
import com.damascusproperty.app.ui.theme.Good
import com.damascusproperty.app.ui.theme.Muted
import com.damascusproperty.app.ui.theme.Warn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

private fun js(v: String) = JsonPrimitive(v)

@Composable
private fun AdminScaffold(vm: MainViewModel, title: String, back: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    val msg by vm.adminMsg.collectAsState()
    val busy by vm.adminBusy.collectAsState()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(msg) { msg?.let { snack.showSnackbar(it); vm.adminMsg.value = null } }
    Scaffold(topBar = {
        TopAppBar(title = { Text(title) }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
            actions = {
                if (busy) CircularProgressIndicator(Modifier.padding(12.dp).width(22.dp))
                else IconButton(onClick = { vm.refreshAdmin() }) { Icon(Icons.Filled.Refresh, null) }
            })
    }, snackbarHost = { SnackbarHost(snack) }) { content(it) }
}

@Composable
fun AdminScreen(vm: MainViewModel, nav: (String) -> Unit, back: () -> Unit) {
    val s = LocalStr.current
    val st by vm.settings.collectAsState()
    val stats by vm.stats.collectAsState()
    val review by vm.review.collectAsState()
    val meta by vm.meta.collectAsState()
    val busy by vm.adminBusy.collectAsState()
    val results by vm.results.collectAsState()
    val geo by vm.geo.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var fxText by remember(meta) { mutableStateOf(meta?.fx?.sypNewPerUsd?.toLong()?.toString() ?: "") }
    LaunchedEffect(st?.adminToken) { if (!st?.adminToken.isNullOrBlank() && stats == null) vm.refreshAdmin() }

    if (st?.adminToken.isNullOrBlank()) {
        AdminScaffold(vm, s.t("Administration", "الإدارة"), back) { pad ->
            Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState())) {
                Text(s.t("Administrators manage the data through the project's GitHub repository. Every change is a commit, so the repository history is the audit log.",
                    "يدير المشرفون البيانات عبر مستودع المشروع على GitHub. كل تعديل هو commit، فيكون سجل المستودع هو سجل التدقيق."))
                Text(s.t("Create a fine-grained token at GitHub → Settings → Developer settings → Personal access tokens, for the DamascusProperty repository only, with Contents: Read and write (and Actions: Read and write to start collection runs).",
                    "أنشئ رمزاً من GitHub ← Settings ← Developer settings ← Personal access tokens، لمستودع DamascusProperty فقط، بصلاحية Contents: Read and write (و Actions: Read and write لتشغيل الجمع)."),
                    fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
                OutlinedTextField(token, { token = it }, label = { Text("GitHub token") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                err?.let { Text(it, color = Bad, fontSize = 13.sp) }
                Button(enabled = !busy && token.isNotBlank(), onClick = { vm.login(token) { e -> err = e } }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(s.t("Sign in", "تسجيل الدخول"))
                }
                Text(s.t("The token is stored only on this phone.", "يُحفظ الرمز على هذا الهاتف فقط."), fontSize = 12.sp, color = Muted)
            }
        }
        return
    }
    AdminScaffold(vm, s.t("Administration", "الإدارة"), back) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                Text(s.t("Signed in as ${st?.adminUser}", "مسجّل كـ ${st?.adminUser}"), color = Muted, fontSize = 13.sp)
                val x = stats
                if (x != null) {
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile(s.t("Properties", "العقارات"), s.n(x.properties), Modifier.fillMaxWidth(0.48f), sub = s.t("${x.active} active", "${x.active} نشط"))
                        StatTile(s.t("Advertisements", "الإعلانات"), s.n(x.ads), Modifier.fillMaxWidth(0.48f), sub = s.t("${x.adsRemoved} removed", "${x.adsRemoved} محذوف"))
                        StatTile(s.t("Collected today", "جُمع اليوم"), s.n(x.collectedToday), Modifier.fillMaxWidth(0.48f))
                        StatTile(s.t("Multi-ad properties", "عقارات بعدة إعلانات"), s.n(x.multiAd), Modifier.fillMaxWidth(0.48f))
                        StatTile(s.t("Possible duplicates", "تكرارات محتملة"), s.n(x.possibleDuplicates), Modifier.fillMaxWidth(0.48f), color = Warn)
                        StatTile(s.t("Unlocated ads", "إعلانات بلا موقع"), s.n(x.unlocated), Modifier.fillMaxWidth(0.48f), color = Warn)
                        StatTile(s.t("Conflicts", "تعارضات"), s.n(x.withConflicts), Modifier.fillMaxWidth(0.48f))
                        StatTile(s.t("Flagged", "مُنبَّه عليها"), s.n(x.flagged), Modifier.fillMaxWidth(0.48f), color = Bad)
                        StatTile(s.t("Avg completeness", "متوسط الاكتمال"), "${x.avgCompleteness}%", Modifier.fillMaxWidth(0.48f))
                        StatTile(s.t("Collection success (24h)", "نجاح الجمع (24 ساعة)"), x.successRate?.let { "${(it * 100).toInt()}%" } ?: "—", Modifier.fillMaxWidth(0.48f), color = Good)
                    }
                    SectionHeader(s.t("Data quality — share of properties with…", "جودة البيانات — نسبة العقارات التي فيها…"))
                    Bars(x.fieldCoverage.entries.map { s.field(it.key) to it.value * 100 }, valueText = { "${it.toInt()}%" })
                    if (x.rejected.isNotEmpty()) {
                        SectionHeader(s.t("Skipped posts (last runs)", "منشورات مستبعدة (آخر الدورات)"))
                        Text(x.rejected.joinToString(" · ") { r -> "${(r.getOrNull(0) as? JsonPrimitive)?.content}: ${(r.getOrNull(1) as? JsonPrimitive)?.content}" }, fontSize = 12.sp, color = Muted)
                    }
                    if (x.sourceErrors.isNotEmpty()) {
                        SectionHeader(s.t("Collection errors", "أخطاء الجمع"))
                        x.sourceErrors.forEach { (k, v) -> Text("$k: ${v ?: ""}", fontSize = 12.sp, color = Bad) }
                    }
                } else Text(s.t("Loading statistics…", "جاري تحميل الإحصاءات…"), Modifier.padding(top = 8.dp))
            }
            item {
                SectionHeader(s.t("Manage", "الإدارة"))
                listOf(
                    "adminReview" to s.t("Review queue — duplicates (${review?.pairs?.size ?: 0}), unlocated (${review?.unlocated?.size ?: 0})", "قائمة المراجعة — تكرارات (${review?.pairs?.size ?: 0})، بلا موقع (${review?.unlocated?.size ?: 0})"),
                    "adminSources" to s.t("Sources — Facebook, Telegram, websites", "المصادر — فيسبوك، تيليغرام، المواقع"),
                    "adminGeo" to s.t("Cities and neighborhoods", "المدن والأحياء"),
                    "adminManual" to s.t("Manual import (e.g. Facebook posts)", "إدخال يدوي (مثل منشورات فيسبوك)"),
                    "adminAudit" to s.t("Audit history and user reports", "سجل التعديلات وبلاغات المستخدمين"),
                ).forEach { (r, label) ->
                    Row(Modifier.fillMaxWidth().clickable { nav(r) }.padding(vertical = 12.dp)) { Text(label, Modifier.weight(1f), fontWeight = FontWeight.Medium); Text("›") }
                    HorizontalDivider()
                }
            }
            item {
                SectionHeader(s.t("Currency conversion", "تحويل العملة"))
                Text(s.t("New Syrian pounds per US dollar, used to convert SYP prices. Leave empty to keep each ad's own currency.", "عدد الليرات الجديدة لكل دولار، لتحويل الأسعار بالليرة. اتركه فارغاً لإبقاء عملة كل إعلان."),
                    fontSize = 12.sp, color = Muted)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(fxText, { fxText = it.filter { c -> c.isDigit() || c == '.' } }, singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), label = { Text("SYP / USD") })
                    TextButton(enabled = !busy, onClick = {
                        val v = fxText.toDoubleOrNull()
                        vm.adminDo(s.t("Saved. Applies on the next collection run.", "تم الحفظ. يُطبّق في دورة الجمع القادمة.")) { gh ->
                            gh.update("admin/overrides.json", "Admin: set exchange rate ${v ?: "none"} SYP/USD") { o ->
                                o.with("fx", JsonObject(mapOf("syp_new_per_usd" to (v?.let { JsonPrimitive(it) } ?: JsonNull))))
                            }
                        }
                    }) { Text(s.t("Save", "حفظ")) }
                }
            }
            item {
                SectionHeader(s.t("Tools", "أدوات"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !busy, onClick = {
                        vm.adminDo(s.t("Collection started.", "بدأ الجمع.")) { gh -> if (!gh.runCollector()) throw Exception(s.t("The token needs Actions: write", "الرمز يحتاج صلاحية Actions: write")) }
                    }) { Text(s.t("Run collection now", "تشغيل الجمع الآن")) }
                    OutlinedButton(onClick = { scope.launch { Export.share(ctx, Export.xlsx(ctx, results ?: emptyList(), geo, vm.lex, s, vm.fx)) } }) {
                        Text(s.t("Export current search (Excel)", "تصدير البحث الحالي (Excel)"))
                    }
                    OutlinedButton(onClick = { scope.launch { Export.share(ctx, Export.pdf(ctx, s.t("Search export", "تصدير البحث"), results ?: emptyList(), geo, vm.lex, s, "USD", vm.fx)) } }) {
                        Text(s.t("Export current search (PDF)", "تصدير البحث الحالي (PDF)"))
                    }
                    OutlinedButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${com.damascusproperty.app.BuildConfig.REPO}/actions"))) }) {
                        Text(s.t("Collection logs", "سجلات الجمع"))
                    }
                }
                Text(s.t("Users: the app has no accounts; favorites and alerts live on each phone, so there are no user records to manage.",
                    "المستخدمون: لا يوجد في التطبيق حسابات؛ المفضلة والتنبيهات على كل هاتف، فلا توجد سجلات مستخدمين لإدارتها."), fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 10.dp))
                TextButton(onClick = { vm.logout() }) { Text(s.t("Sign out", "تسجيل الخروج"), color = Bad) }
            }
        }
    }
}

@Composable
fun AdminReviewScreen(vm: MainViewModel, nav: (String) -> Unit, back: () -> Unit) {
    val s = LocalStr.current
    val review by vm.review.collectAsState()
    val byId by vm.byId.collectAsState()
    val geo by vm.geo.collectAsState()
    val busy by vm.adminBusy.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var locFor by remember { mutableStateOf<String?>(null) }
    AdminScaffold(vm, s.t("Review queue", "قائمة المراجعة"), back) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text(s.t("Duplicates", "التكرارات"), fontSize = 13.sp) })
                Tab(tab == 1, { tab = 1 }, text = { Text(s.t("No location", "بلا موقع"), fontSize = 13.sp) })
                Tab(tab == 2, { tab = 2 }, text = { Text(s.t("Flagged", "تنبيهات"), fontSize = 13.sp) })
            }
            when (tab) {
                0 -> LazyColumn(contentPadding = PaddingValues(14.dp)) {
                    items(review?.pairs ?: emptyList(), key = { it.a + it.b }) { p ->
                        Card(Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable { nav("pair/${p.a}/${p.b}") },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(s.t("Confidence ${(p.conf * 100).toInt()}%", "نسبة التطابق ${(p.conf * 100).toInt()}%"), fontWeight = FontWeight.SemiBold, color = Warn)
                                Text(byId[p.a]?.title ?: p.a, fontSize = 13.sp, maxLines = 1)
                                Text(byId[p.b]?.title ?: p.b, fontSize = 13.sp, maxLines = 1)
                                Text((p.why.map { s.why(it) } + p.conflicts.map { "✕ " + s.why(it) }).joinToString(" · "), fontSize = 11.sp, color = Muted)
                            }
                        }
                    }
                    if (review?.pairs.isNullOrEmpty()) item { Text(s.t("Nothing to review.", "لا شيء للمراجعة."), color = Muted) }
                }
                1 -> LazyColumn(contentPadding = PaddingValues(14.dp)) {
                    items(review?.unlocated ?: emptyList(), key = { it.id }) { u ->
                        Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(u.source + " · " + s.relative(u.at), fontSize = 12.sp, color = Muted)
                                Text(u.text ?: "", fontSize = 13.sp, maxLines = 6)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(enabled = !busy, onClick = { locFor = u.id }) { Text(s.t("Set location", "تحديد الموقع")) }
                                    TextButton(enabled = !busy, onClick = {
                                        vm.adminDo(s.t("Hidden.", "تم الإخفاء.")) { gh ->
                                            gh.update("admin/overrides.json", "Admin: hide ad ${u.id} (out of scope / not a property)") { o ->
                                                o.with("ads", o.obj("ads").with(u.id, o.obj("ads").obj(u.id).with("hide", JsonPrimitive(true))))
                                            }
                                        }
                                    }) { Text(s.t("Not relevant — hide", "غير مناسب — إخفاء"), color = Bad) }
                                }
                            }
                        }
                    }
                    if (review?.unlocated.isNullOrEmpty()) item { Text(s.t("Nothing to review.", "لا شيء للمراجعة."), color = Muted) }
                }
                else -> LazyColumn(contentPadding = PaddingValues(14.dp)) {
                    items((review?.flagged ?: emptyList()) + (review?.conflicts ?: emptyList()).distinct(), key = { it }) { id ->
                        val c = byId[id]
                        Row(Modifier.fillMaxWidth().clickable { nav("property/$id") }.padding(vertical = 10.dp)) {
                            Text(c?.title ?: id, Modifier.weight(1f), maxLines = 1)
                            Text(c?.flags?.joinToString { s.flag(it) }?.take(40) ?: "", fontSize = 11.sp, color = Bad)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
    locFor?.let { adId ->
        LocationPicker(geo, null, emptySet(), multi = false, onDone = { g, l ->
            val leaf = l.firstOrNull()
            val gov = leaf?.let { geo.govOf(it) } ?: g
            locFor = null
            if (gov != null) vm.adminDo(s.t("Location saved.", "تم حفظ الموقع.")) { gh ->
                gh.update("admin/overrides.json", "Admin: set location of ad $adId to ${leaf ?: gov}") { o ->
                    val chain = leaf?.let { geo.ancestors(it).reversed() } ?: emptyList()
                    val patch = mutableMapOf<String, JsonElement>("gov" to js(gov))
                    if (gov == "damascus") {
                        patch["city"] = js("damascus_city")
                        chain.getOrNull(0)?.let { patch["hood"] = js(it) }; chain.getOrNull(1)?.let { patch["sub"] = js(it) }
                    } else {
                        chain.getOrNull(0)?.let { patch["city"] = js(it) }; chain.getOrNull(1)?.let { patch["hood"] = js(it) }; chain.getOrNull(2)?.let { patch["sub"] = js(it) }
                    }
                    o.with("ads", o.obj("ads").with(adId, JsonObject(o.obj("ads").obj(adId) + patch)))
                }
            }
        }, onDismiss = { locFor = null })
    }
}

@Composable
fun AdminEditScreen(vm: MainViewModel, id: String, back: () -> Unit) {
    val s = LocalStr.current
    val geo by vm.geo.collectAsState()
    val busy by vm.adminBusy.collectAsState()
    var d by remember { mutableStateOf<PropertyDetail?>(null) }
    LaunchedEffect(id) { d = vm.detail(id, refresh = true) }
    val det = d
    val keys = listOf("type", "area", "beds", "baths", "floor", "finish", "deed", "furnished", "elevator")
    val values = remember(det) { mutableStateOf(keys.associateWith { k -> det?.fields?.get(k)?.v?.let { (it as? JsonPrimitive)?.content } ?: "" }) }
    var price by remember(det) { mutableStateOf(det?.price?.toLong()?.toString() ?: "") }
    var cur by remember(det) { mutableStateOf(det?.cur ?: "USD") }
    var verified by remember(det) { mutableStateOf(det?.verified?.toSet() ?: emptySet()) }
    var loc by remember(det) { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf(false) }
    var splitAd by remember { mutableStateOf<String?>(null) }
    AdminScaffold(vm, s.t("Edit property", "تعديل العقار"), back) { pad ->
        if (det == null) { Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@AdminScaffold }
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                Text(det.title ?: det.id, fontWeight = FontWeight.Bold)
                Text(s.t("Corrections apply to this property on the next collection run. Tick 'verified' only for details you have checked yourself.",
                    "تُطبّق التصحيحات على هذا العقار في دورة الجمع القادمة. علّم «موثّق» فقط للمعلومات التي تحققت منها بنفسك."), fontSize = 12.sp, color = Muted)
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(s.t("Location: ", "الموقع: ") + (loc?.let { geo.name(it, s.ar) } ?: listOfNotNull(det.fields["sub"], det.fields["hood"], det.fields["city"])
                        .firstOrNull()?.let { (it.v as? JsonPrimitive)?.content?.let { x -> geo.name(x, s.ar) } } ?: "—"))
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(price, { price = it.filter(Char::isDigit) }, label = { Text(s.field("price")) }, singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    listOf("USD", "SYP").forEach { c -> FilterChip(cur == c, { cur = c }, label = { Text(c) }, modifier = Modifier.padding(start = 4.dp)) }
                    Checkbox("price" in verified, { verified = if (it) verified + "price" else verified - "price" })
                }
            }
            items(keys) { k ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(values.value[k] ?: "", { v -> values.value = values.value + (k to v) }, singleLine = true, modifier = Modifier.weight(1f),
                        label = { Text(s.field(k) + when (k) { "type" -> " (apartment/house/villa/land/farm/building/commercial)"; "finish" -> " (" + vm.lex.data.finishes.keys.joinToString("/") + ")"
                            "deed" -> " (" + vm.lex.data.deeds.keys.joinToString("/") + ")"; "furnished" -> " (yes/no)"; "elevator" -> " (true/false)"; else -> "" }, fontSize = 11.sp) })
                    Text(s.t("verified", "موثّق"), fontSize = 11.sp)
                    Checkbox(k in verified, { verified = if (it) verified + k else verified - k })
                }
            }
            item {
                Button(enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), onClick = {
                    val fields = mutableMapOf<String, JsonElement>()
                    values.value.forEach { (k, v) ->
                        val orig = det.fields[k]?.v?.let { (it as? JsonPrimitive)?.content } ?: ""
                        if (v.isNotBlank() && v != orig) fields[k] = when (k) {
                            "area", "beds", "baths", "floor" -> v.toDoubleOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(v)
                            "elevator" -> JsonPrimitive(v.trim().lowercase() in listOf("true", "yes", "نعم"))
                            else -> JsonPrimitive(v.trim())
                        }
                    }
                    if (price.isNotBlank() && (price.toDoubleOrNull() != det.price || cur != det.cur)) { fields["price"] = JsonPrimitive(price.toDouble()); fields["cur"] = JsonPrimitive(cur) }
                    loc?.let { leaf ->
                        val g = geo.govOf(leaf) ?: return@let
                        val chain = geo.ancestors(leaf).reversed()
                        fields["gov"] = js(g)
                        if (g == "damascus") { fields["city"] = js("damascus_city"); chain.getOrNull(0)?.let { fields["hood"] = js(it) }; chain.getOrNull(1)?.let { fields["sub"] = js(it) } }
                        else { chain.getOrNull(0)?.let { fields["city"] = js(it) }; chain.getOrNull(1)?.let { fields["hood"] = js(it) }; chain.getOrNull(2)?.let { fields["sub"] = js(it) } }
                    }
                    vm.adminDo(s.t("Saved.", "تم الحفظ.")) { gh ->
                        gh.update("admin/overrides.json", "Admin: correct property ${det.id} (${(fields.keys + verified.map { "✓$it" }).joinToString(", ")})") { o ->
                            val cur0 = o.obj("properties").obj(det.id)
                            val merged = JsonObject(cur0.obj("fields") + fields)
                            o.with("properties", o.obj("properties").with(det.id, cur0.with("fields", merged).with("verified", GitHubAdmin.strs(verified))))
                        }
                    }
                }) { Text(s.t("Save corrections", "حفظ التصحيحات")) }
            }
            item {
                SectionHeader(s.t("Linked advertisements", "الإعلانات المرتبطة"))
                det.adList.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        Text("${s.platform(a.platform)} · ${a.sourceName}", Modifier.weight(1f), fontSize = 13.sp)
                        if (det.adList.size > 1) TextButton(enabled = !busy, onClick = { splitAd = a.id }) { Text(s.t("Split off", "فصل"), fontSize = 12.sp) }
                        TextButton(enabled = !busy, onClick = {
                            vm.adminDo(s.t("Ad hidden.", "تم إخفاء الإعلان.")) { gh ->
                                gh.update("admin/overrides.json", "Admin: remove ad ${a.id} from property ${det.id}") { o ->
                                    o.with("ads", o.obj("ads").with(a.id, o.obj("ads").obj(a.id).with("hide", JsonPrimitive(true))))
                                }
                            }
                        }) { Text(s.t("Remove", "حذف"), color = Bad, fontSize = 12.sp) }
                    }
                }
                TextButton(enabled = !busy, onClick = {
                    vm.adminDo(s.t("Property hidden.", "تم إخفاء العقار.")) { gh ->
                        gh.update("admin/overrides.json", "Admin: hide property ${det.id}") { o ->
                            o.with("properties", o.obj("properties").with(det.id, o.obj("properties").obj(det.id).with("hide", JsonPrimitive(true))))
                        }
                    }
                }) { Text(s.t("Hide this whole property (unauthorized / not for sale)", "إخفاء العقار كاملاً (غير مصرّح / ليس للبيع)"), color = Bad) }
            }
        }
    }
    if (picker) LocationPicker(geo, null, emptySet(), multi = false, onDone = { _, l -> loc = l.firstOrNull(); picker = false }, onDismiss = { picker = false })
    splitAd?.let { ad ->
        AlertDialog(onDismissRequest = { splitAd = null }, title = { Text(s.t("Split this ad off?", "فصل هذا الإعلان؟")) },
            text = { Text(s.t("It will be kept as a separate property and never linked to the other ads again.", "سيبقى عقاراً منفصلاً ولن يُربط بالإعلانات الأخرى مجدداً.")) },
            confirmButton = {
                TextButton(onClick = {
                    val others = d?.adList?.map { it.id }?.filter { it != ad } ?: emptyList()
                    splitAd = null
                    vm.adminDo(s.t("Saved.", "تم الحفظ.")) { gh ->
                        gh.update("admin/overrides.json", "Admin: split ad $ad from property $id") { o ->
                            o.with("different", JsonArray(o.arr("different") + others.map { GitHubAdmin.pair(ad, it) }))
                                .with("same", JsonArray(o.arr("same").filter { p -> (p as? JsonArray)?.any { (it as? JsonPrimitive)?.content == ad } != true }))
                        }
                    }
                }) { Text(s.t("Split", "فصل")) }
            }, dismissButton = { TextButton(onClick = { splitAd = null }) { Text(s.t("Cancel", "إلغاء")) } })
    }
}

@Composable
fun AdminSourcesScreen(vm: MainViewModel, back: () -> Unit) {
    val s = LocalStr.current
    val meta by vm.meta.collectAsState()
    val busy by vm.adminBusy.collectAsState()
    var kind by remember { mutableStateOf("telegram") }
    var name by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var pattern by remember { mutableStateOf("") }
    var region by remember { mutableStateOf("both") }
    AdminScaffold(vm, s.t("Sources", "المصادر"), back) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp)) {
            items(meta?.sources ?: emptyList(), key = { it.id }) { src ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) { Text(src.name, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f, fill = false)); SourceStatus(src.status, src.enabled) }
                        Text("${src.id} · ${src.count} · " + (src.lastOk?.let { s.relative(it) } ?: "—"), fontSize = 11.sp, color = Muted)
                        if (src.status == "error" || src.status == "needs_config") src.lastError?.let { Text(it, fontSize = 11.sp, color = Bad, maxLines = 3) }
                    }
                    Switch(src.enabled, { on ->
                        vm.adminDo(s.t("Saved.", "تم الحفظ.")) { gh ->
                            gh.update("admin/overrides.json", "Admin: ${if (on) "enable" else "disable"} source ${src.id}") { o ->
                                o.with("sources", o.obj("sources").with(src.id, o.obj("sources").obj(src.id).with("enabled", JsonPrimitive(on))))
                            }
                        }
                    }, enabled = !busy)
                }
                HorizontalDivider()
            }
            item {
                SectionHeader(s.t("Add a source", "إضافة مصدر"))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("telegram" to "Telegram", "web" to s.t("Website", "موقع"), "facebook" to "Facebook").forEach { (k, l) ->
                        FilterChip(kind == k, { kind = k }, label = { Text(l) })
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text(s.t("Display name", "الاسم الظاهر")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value, { value = it.trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = {
                    Text(when (kind) { "telegram" -> s.t("Public channel username or t.me link", "اسم القناة العامة أو رابط t.me"); "web" -> s.t("Listing page URL", "رابط صفحة الإعلانات"); else -> s.t("Facebook page id", "معرّف صفحة فيسبوك") })
                })
                if (kind == "web") OutlinedTextField(pattern, { pattern = it.trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(s.t("Ad link pattern (regex, e.g. /property/)", "نمط رابط الإعلان (مثل /property/)")) })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("damascus", "rural", "both").forEach { r -> FilterChip(region == r, { region = r }, label = { Text(when (r) { "damascus" -> s.t("Damascus", "دمشق"); "rural" -> s.t("Rural", "الريف"); else -> s.t("Both", "الاثنتان") }) }) }
                }
                if (kind == "facebook") Text(s.t("Facebook needs an approved Graph API token saved as the FB_PAGE_TOKEN repository secret; groups cannot be read by any authorized API. Until then the source shows 'Requires configuration'.",
                    "فيسبوك يحتاج رمز Graph API معتمداً محفوظاً كسر FB_PAGE_TOKEN في المستودع؛ لا يمكن قراءة المجموعات بأي واجهة مصرّح بها. حتى ذلك يظهر المصدر «يحتاج إعداد»."), fontSize = 12.sp, color = Warn)
                Button(enabled = !busy && value.isNotBlank(), modifier = Modifier.padding(top = 8.dp), onClick = {
                    val handle = value.removePrefix("https://").removePrefix("t.me/").removePrefix("s/").removePrefix("@").substringBefore('/').substringBefore('?')
                    val sid = (kind.take(2) + "_" + (if (kind == "web") Uri.parse(value).host ?: "site" else handle)).lowercase().replace(Regex("[^a-z0-9_]"), "_").take(40)
                    val src = JsonObject(buildMap<String, JsonElement> {
                        put("id", js(sid)); put("name", js(name.ifBlank { sid })); put("type", js(kind)); put("region", js(region)); put("enabled", JsonPrimitive(true))
                        when (kind) {
                            "telegram" -> { put("channel", js(handle)); put("platform", js("telegram")); put("interval_minutes", JsonPrimitive(30)); put("public_url", js("https://t.me/$handle")) }
                            "web" -> { put("lists", JsonArray(listOf(js(value)))); put("platform", js("website")); put("interval_minutes", JsonPrimitive(120))
                                if (pattern.isNotBlank()) put("link_pattern", js(pattern)); put("public_url", js(value)) }
                            else -> { put("page_id", js(value)); put("platform", js("facebook")); put("token_env", js("FB_PAGE_TOKEN")) }
                        }
                    })
                    vm.adminDo(s.t("Source added. It is collected on the next run.", "تمت إضافة المصدر. يُجمع في الدورة القادمة.")) { gh ->
                        gh.update("admin/sources_added.json", "Admin: add source $sid") { o -> o.with("sources", JsonArray(o.arr("sources") + src)) }
                    }
                    name = ""; value = ""; pattern = ""
                }) { Text(s.t("Add source", "إضافة المصدر")) }
            }
        }
    }
}

@Composable
fun AdminGeoScreen(vm: MainViewModel, back: () -> Unit) {
    val s = LocalStr.current
    val geo by vm.geo.collectAsState()
    val busy by vm.adminBusy.collectAsState()
    var gov by remember { mutableStateOf("rural") }
    var parent by remember { mutableStateOf<String?>(null) }
    var ar by remember { mutableStateOf("") }
    var en by remember { mutableStateOf("") }
    var aliases by remember { mutableStateOf("") }
    var lat by remember { mutableStateOf("") }
    var lon by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf(false) }
    AdminScaffold(vm, s.t("Cities and neighborhoods", "المدن والأحياء"), back) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                SectionHeader(s.t("Add a locality", "إضافة موقع"))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("damascus", "rural").forEach { g -> FilterChip(gov == g, { gov = g; parent = null }, label = { Text(geo.name(g, s.ar) ?: g) }) }
                }
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.padding(top = 6.dp)) {
                    Text(s.t("Inside: ", "يتبع لـ: ") + (parent?.let { geo.name(it, s.ar) } ?: if (gov == "rural") s.t("— (a new town)", "— (بلدة جديدة)") else s.t("Damascus city", "مدينة دمشق")))
                }
                OutlinedTextField(ar, { ar = it }, label = { Text(s.t("Arabic name", "الاسم بالعربية")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(en, { en = it }, label = { Text(s.t("English name", "الاسم بالإنجليزية")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(aliases, { aliases = it }, label = { Text(s.t("Other spellings (comma separated)", "تهجئات أخرى (مفصولة بفواصل)")) }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(lat, { lat = it }, label = { Text("lat") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(lon, { lon = it }, label = { Text("lon") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text(s.t("Coordinates are optional; the Geo check workflow verifies positions with OpenStreetMap.", "الإحداثيات اختيارية؛ يتحقق سير عمل Geo check من المواقع عبر OpenStreetMap."), fontSize = 12.sp, color = Muted)
                Button(enabled = !busy && ar.isNotBlank() && en.isNotBlank(), modifier = Modifier.padding(top = 8.dp), onClick = {
                    val id = en.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(40).ifBlank { "loc_${System.currentTimeMillis() / 1000}" }
                    val loc = JsonObject(buildMap<String, JsonElement> {
                        put("id", js(id)); put("gov", js(gov)); put("ar", js(ar.trim())); put("en", js(en.trim()))
                        put("kind", js(if (gov == "rural" && parent == null) "city" else if (parent != null && geo.locs[parent!!]?.kind != "city" && gov == "damascus") "area" else if (parent != null && gov == "rural") "area" else "neighborhood"))
                        parent?.let { put("parent", js(it)) }
                        put("aliases", JsonArray(aliases.split(',', '،').map { it.trim() }.filter { it.isNotEmpty() }.map { js(it) }))
                        val la = lat.toDoubleOrNull(); val lo = lon.toDoubleOrNull()
                        if (la != null && lo != null) { put("c", JsonArray(listOf(JsonPrimitive(la), JsonPrimitive(lo)))); put("approx", JsonPrimitive(true)) }
                    })
                    vm.adminDo(s.t("Locality added.", "تمت إضافة الموقع.")) { gh ->
                        gh.update("admin/geo_additions.json", "Admin: add locality $id ($ar)") { o -> o.with("localities", JsonArray(o.arr("localities") + loc)) }
                    }
                    ar = ""; en = ""; aliases = ""; lat = ""; lon = ""
                }) { Text(s.t("Add", "إضافة")) }
            }
            item { SectionHeader(s.t("Added by administrators", "مضاف من الإدارة")) }
            items(geo.locs.values.filter { it.added == true }.sortedBy { it.ar }, key = { it.id }) { l ->
                Text("${l.ar} · ${l.en} · ${geo.name(l.parent, s.ar) ?: geo.name(l.gov, s.ar)}", modifier = Modifier.padding(vertical = 6.dp))
                HorizontalDivider()
            }
            item {
                SectionHeader(s.t("Notes in the dataset", "ملاحظات في البيانات"))
                geo.locs.values.filter { it.note != null }.forEach { Text("• ${if (s.ar) it.ar else it.en}: ${it.note}", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(vertical = 2.dp)) }
            }
        }
    }
    if (picker) LocationPicker(geo, gov, emptySet(), multi = false, onDone = { _, l -> parent = l.firstOrNull(); picker = false }, onDismiss = { picker = false })
}

@Composable
fun AdminManualScreen(vm: MainViewModel, back: () -> Unit) {
    val s = LocalStr.current
    val busy by vm.adminBusy.collectAsState()
    var text by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf("facebook") }
    var src by remember { mutableStateOf("") }
    var images by remember { mutableStateOf("") }
    AdminScaffold(vm, s.t("Manual import", "إدخال يدوي"), back) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState())) {
            Text(s.t("Paste an advertisement you are allowed to use — for example a public Facebook post or an ad an office sent you. It goes through the same extraction and duplicate detection.",
                "الصق إعلاناً يحق لك استخدامه — مثل منشور فيسبوك عام أو إعلان أرسله مكتب. يمر بنفس الاستخراج وكشف التكرار."), fontSize = 13.sp, color = Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                listOf("facebook" to "Facebook", "telegram" to "Telegram", "manual" to s.t("Other", "أخرى")).forEach { (k, l) -> FilterChip(platform == k, { platform = k }, label = { Text(l) }) }
            }
            OutlinedTextField(src, { src = it }, label = { Text(s.t("Source name (page / group / office)", "اسم المصدر (صفحة / مجموعة / مكتب)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(url, { url = it.trim() }, label = { Text(s.t("Link to the original ad", "رابط الإعلان الأصلي")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(text, { text = it }, label = { Text(s.t("Advertisement text", "نص الإعلان")) }, minLines = 6, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(images, { images = it }, label = { Text(s.t("Image links (one per line, optional)", "روابط الصور (رابط بكل سطر، اختياري)")) }, minLines = 2, modifier = Modifier.fillMaxWidth())
            Button(enabled = !busy && text.length > 20, modifier = Modifier.padding(top = 10.dp), onClick = {
                val ad = JsonObject(buildMap<String, JsonElement> {
                    put("id", js("m${System.currentTimeMillis()}")); put("platform", js(platform)); put("text", js(text.trim()))
                    put("source_name", js(src.ifBlank { platform })); put("url", js(url)); put("published", js(java.time.Instant.now().toString()))
                    put("images", JsonArray(images.lines().map { it.trim() }.filter { it.startsWith("http") }.map { js(it) }))
                })
                vm.adminDo(s.t("Imported. It appears after the next collection run.", "تم الإدخال. يظهر بعد دورة الجمع القادمة.")) { gh ->
                    gh.update("admin/manual_ads.json", "Admin: manual import from ${src.ifBlank { platform }}") { o -> o.with("ads", JsonArray(o.arr("ads") + ad)) }
                }
                text = ""; url = ""; images = ""
            }) { Text(s.t("Import", "إدخال")) }
        }
    }
}

@Composable
fun AdminAuditScreen(vm: MainViewModel, back: () -> Unit) {
    val s = LocalStr.current
    val ctx = LocalContext.current
    var commits by remember { mutableStateOf<List<Commit>?>(null) }
    var reports by remember { mutableStateOf<List<Issue>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val gh = vm.admin()
        try { commits = gh?.commits("admin"); reports = gh?.reports() } catch (e: Exception) { err = e.message }
    }
    AdminScaffold(vm, s.t("Audit and reports", "التدقيق والبلاغات"), back) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text(s.t("Change history", "سجل التعديلات")) })
                Tab(tab == 1, { tab = 1 }, text = { Text(s.t("User reports", "بلاغات المستخدمين")) })
            }
            err?.let { Text(it, color = Bad, modifier = Modifier.padding(16.dp)) }
            LazyColumn(contentPadding = PaddingValues(16.dp)) {
                if (tab == 0) items(commits ?: emptyList(), key = { it.sha }) { c ->
                    Column(Modifier.fillMaxWidth().clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.url))) }.padding(vertical = 8.dp)) {
                        Text(c.message.lines().first(), fontWeight = FontWeight.Medium, fontSize = 13.sp)
                        Text("${c.author} · ${s.date(c.date)} · ${c.sha}", fontSize = 11.sp, color = Muted)
                    }
                    HorizontalDivider()
                } else items(reports ?: emptyList(), key = { it.number }) { r ->
                    Column(Modifier.fillMaxWidth().clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.url))) }.padding(vertical = 8.dp)) {
                        Text("#${r.number} ${r.title}", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                        Text("${r.state} · ${s.date(r.createdAt)}", fontSize = 11.sp, color = if (r.state == "open") Warn else Muted)
                        Text(r.body.take(200), fontSize = 12.sp)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
