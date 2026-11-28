@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.damascusproperty.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.damascusproperty.app.data.AdPub
import com.damascusproperty.app.data.GitHubAdmin
import com.damascusproperty.app.data.GitHubAdmin.Companion.arr
import com.damascusproperty.app.data.GitHubAdmin.Companion.with
import com.damascusproperty.app.data.PropertyDetail
import com.damascusproperty.app.ui.LocalStr
import com.damascusproperty.app.ui.MainViewModel
import com.damascusproperty.app.ui.Str
import com.damascusproperty.app.ui.components.Pill
import com.damascusproperty.app.ui.components.SectionHeader
import com.damascusproperty.app.ui.theme.Bad
import com.damascusproperty.app.ui.theme.Good
import com.damascusproperty.app.ui.theme.Muted
import com.damascusproperty.app.ui.theme.Warn
import kotlinx.serialization.json.JsonArray

private fun adPriceText(a: AdPub, s: Str) = a.price?.let { s.money(if (a.cur == "SYP") (a.sypNew ?: it) else it, a.cur) } ?: s.t("no price", "بدون سعر")

/** "PROPERTY MATCH DETECTED": every advertisement linked to one property, side by side. */
@Composable
fun DuplicateScreen(vm: MainViewModel, id: String, nav: (String) -> Unit, back: () -> Unit) {
    val s = LocalStr.current
    val ctx = LocalContext.current
    val geo by vm.geo.collectAsState()
    val settings by vm.settings.collectAsState()
    var d by remember { mutableStateOf<PropertyDetail?>(null) }
    LaunchedEffect(id) { d = vm.detail(id) }
    val isAdmin = !settings?.adminToken.isNullOrBlank()
    Scaffold(topBar = {
        TopAppBar(title = { Text(s.t("Advertisements comparison", "مقارنة الإعلانات")) },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } })
    }) { pad ->
        val det = d ?: run { CircularProgressIndicator(Modifier.padding(pad).padding(32.dp)); return@Scaffold }
        val ads = det.adList
        val usd = ads.mapNotNull { it.usd }
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                Text(if (ads.size > 1) s.t("PROPERTY MATCH DETECTED", "تم اكتشاف تطابق في العقار") else s.t("Single advertisement", "إعلان واحد"),
                    style = MaterialTheme.typography.titleLarge, color = if (ads.size > 1) Warn else MaterialTheme.colorScheme.onSurface)
                det.matchConf?.let { Text(s.t("Match confidence ${(it * 100).toInt()}%", "نسبة التطابق ${(it * 100).toInt()}%"), fontWeight = FontWeight.SemiBold) }
                if (det.matchWhy.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    det.matchWhy.forEach { Pill(s.why(it), Good) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Text(s.t("Platform", "المنصة"), fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.4f))
                    Text(s.t("Price", "السعر"), fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.3f))
                    Text(s.t("Date", "التاريخ"), fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.3f))
                }
                HorizontalDivider()
                ads.forEach { a ->
                    Row(Modifier.fillMaxWidth().clickable { a.url?.let { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } }.padding(vertical = 6.dp)) {
                        Text("${s.platform(a.platform ?: a.sourceKind)}\n${a.sourceName ?: a.source}", fontSize = 13.sp, modifier = Modifier.weight(0.4f))
                        Text(adPriceText(a, s), fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.3f))
                        Text(s.date(a.published ?: a.firstSeen) + if (a.status == "removed") "\n" + s.t("removed", "محذوف") else "", fontSize = 13.sp, modifier = Modifier.weight(0.3f))
                    }
                    HorizontalDivider()
                }
                if (usd.size >= 2) {
                    val lo = usd.min(); val hi = usd.max()
                    val latest = ads.maxByOrNull { it.published ?: it.firstSeen ?: "" }
                    Column(Modifier.padding(top = 10.dp)) {
                        Text(s.t("Lowest advertised price: ", "أقل سعر معلن: ") + s.money(lo, "USD"), color = Good)
                        Text(s.t("Highest advertised price: ", "أعلى سعر معلن: ") + s.money(hi, "USD"), color = Bad)
                        Text(s.t("Difference: ", "الفرق: ") + s.money(hi - lo, "USD") + " (" + String.format(java.util.Locale.US, "%.1f", (hi - lo) / lo * 100) + "%)")
                        latest?.let { Text(s.t("Most recent ad: ", "أحدث إعلان: ") + "${it.sourceName ?: it.source} · ${s.date(it.published ?: it.firstSeen)}") }
                    }
                }
            }
            item { SectionHeader(s.t("Photos from each advertisement", "صور كل إعلان")) }
            items(ads, key = { it.id }) { a ->
                Column(Modifier.padding(bottom = 10.dp)) {
                    Text(a.sourceName ?: a.source, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    if (a.images.isEmpty()) Text(s.t("No photos", "بدون صور"), fontSize = 12.sp, color = Muted)
                    else LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(a.images) { u -> AsyncImage(u, null, contentScale = ContentScale.Crop, modifier = Modifier.size(110.dp).clip(RoundedCornerShape(8.dp))) }
                    }
                }
            }
            item { SectionHeader(s.t("Differences in the descriptions", "الاختلافات في الوصف")) }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ads.forEach { a ->
                        Card(Modifier.width(260.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.padding(10.dp)) {
                                Text(a.sourceName ?: a.source, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                listOf("area" to a.area?.let { "${s.n(it)} ${s.t("m²", "م²")}" }, "beds" to a.beds?.let { s.n(it) },
                                    "baths" to a.baths?.let { s.n(it) }, "floor" to a.floor?.let { s.floor(it) },
                                    "hood" to a.hood?.let { geo.name(it, s.ar) }, "deed" to vm.lex.deed(a.deed, s.ar),
                                    "finish" to vm.lex.finish(a.finish, s.ar)).forEach { (k, v) ->
                                    val conflict = det.conflicts.any { it.field == k }
                                    Text("${s.field(k)}: ${v ?: "—"}", fontSize = 12.sp, color = if (conflict) Bad else MaterialTheme.colorScheme.onSurface)
                                }
                                Text(a.text ?: "", fontSize = 12.sp, maxLines = 14, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
            }
            if (det.candidates.isNotEmpty()) {
                item { SectionHeader(s.t("Possible matches (not merged)", "تطابقات محتملة (غير مدمجة)")) }
                items(det.candidates, key = { it.id }) { c ->
                    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable { nav("pair/${det.id}/${c.id}") },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(s.t("Confidence ${(c.conf * 100).toInt()}%", "نسبة التطابق ${(c.conf * 100).toInt()}%"), fontWeight = FontWeight.SemiBold, color = Warn)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                c.why.forEach { Pill(s.why(it), Good) }
                                c.conflicts.forEach { Pill(s.why(it), Bad) }
                            }
                            Text(s.t("Compare side by side →", "قارن جنباً إلى جنب ←"), color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                        }
                    }
                }
            }
            if (isAdmin && ads.size > 1) item {
                Text(s.t("Administrators can split wrongly linked ads from the edit screen.", "يمكن للمشرف فصل الإعلانات المرتبطة خطأً من شاشة التعديل."),
                    fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}

/** Side-by-side comparison of two properties that may be the same, with admin decision buttons. */
@Composable
fun PairScreen(vm: MainViewModel, a: String, b: String, nav: (String) -> Unit, back: () -> Unit) {
    val s = LocalStr.current
    val geo by vm.geo.collectAsState()
    val settings by vm.settings.collectAsState()
    val busy by vm.adminBusy.collectAsState()
    var da by remember { mutableStateOf<PropertyDetail?>(null) }
    var db by remember { mutableStateOf<PropertyDetail?>(null) }
    LaunchedEffect(a, b) { da = vm.detail(a); db = vm.detail(b) }
    val isAdmin = !settings?.adminToken.isNullOrBlank()
    Scaffold(topBar = {
        TopAppBar(title = { Text(s.t("Same property?", "هل هو نفس العقار؟")) },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } })
    }) { pad ->
        val x = da; val y = db
        if (x == null || y == null) { CircularProgressIndicator(Modifier.padding(pad).padding(32.dp)); return@Scaffold }
        val cand = x.candidates.firstOrNull { it.id == y.id }
        Column(Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp)) {
                item {
                    cand?.let {
                        Text(s.t("Confidence ${(it.conf * 100).toInt()}%", "نسبة التطابق ${(it.conf * 100).toInt()}%"), style = MaterialTheme.typography.titleLarge, color = Warn)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            it.why.forEach { w -> Pill(s.why(w), Good) }
                            it.conflicts.forEach { w -> Pill(s.why(w), Bad) }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(x, y).forEach { p ->
                            Column(Modifier.weight(1f).clickable { nav("property/${p.id}") }) {
                                p.images.firstOrNull()?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(8.dp))) }
                                Text(p.price?.let { s.money(if (p.cur == "SYP") (p.sypNew ?: it) else it, p.cur) } ?: "—", fontWeight = FontWeight.Bold)
                                Text(p.title ?: "", fontSize = 12.sp, maxLines = 3)
                                listOf("hood", "area", "beds", "baths", "floor", "finish", "deed").forEach { k ->
                                    val other = if (p === x) y else x
                                    val mine = fieldText(k, p.fields[k]?.v, s, geo, vm.lex)
                                    val theirs = fieldText(k, other.fields[k]?.v, s, geo, vm.lex)
                                    Text("${s.field(k)}: ${mine ?: "—"}", fontSize = 12.sp,
                                        color = if (mine != null && theirs != null && mine != theirs) Bad else MaterialTheme.colorScheme.onSurface)
                                }
                                Text(p.adList.joinToString("\n") { "${s.platform(it.platform)} · ${it.sourceName}" }, fontSize = 11.sp, color = Muted)
                                Text(p.adList.firstOrNull()?.text ?: "", fontSize = 11.sp, maxLines = 12)
                            }
                        }
                    }
                }
            }
            if (isAdmin) Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy, onClick = {
                    vm.adminDo(s.t("Saved: same property. The feed updates on the next collection run.", "تم الحفظ: نفس العقار. يتحدث العرض في دورة الجمع القادمة.")) { gh ->
                        gh.update("admin/overrides.json", "Admin: confirm same property ${x.id} = ${y.id}") { o ->
                            o.with("same", JsonArray(o.arr("same") + GitHubAdmin.pair(x.anchor, y.anchor)))
                        }
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = Good), modifier = Modifier.weight(1f)) { Text(s.t("Same property", "نفس العقار")) }
                OutlinedButton(enabled = !busy, onClick = {
                    vm.adminDo(s.t("Saved: different properties.", "تم الحفظ: عقاران مختلفان.")) { gh ->
                        gh.update("admin/overrides.json", "Admin: reject match ${x.id} ≠ ${y.id}") { o ->
                            val pairs = x.adList.flatMap { p -> y.adList.map { q -> GitHubAdmin.pair(p.id, q.id) } }
                            o.with("different", JsonArray(o.arr("different") + pairs))
                        }
                    }
                }, modifier = Modifier.weight(1f)) { Text(s.t("Different", "مختلفان")) }
            }
        }
    }
}
