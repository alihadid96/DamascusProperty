@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package com.damascusproperty.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.damascusproperty.app.BuildConfig
import com.damascusproperty.app.data.AdPub
import com.damascusproperty.app.data.Card
import com.damascusproperty.app.data.FieldVal
import com.damascusproperty.app.data.PropertyDetail
import com.damascusproperty.app.domain.Geo
import com.damascusproperty.app.domain.Lexicon
import com.damascusproperty.app.domain.parseTime
import com.damascusproperty.app.ui.LocalStr
import com.damascusproperty.app.ui.MainViewModel
import com.damascusproperty.app.ui.Str
import com.damascusproperty.app.ui.components.EmptyState
import com.damascusproperty.app.ui.components.InfoRow
import com.damascusproperty.app.ui.components.LineChart
import com.damascusproperty.app.ui.components.Pill
import com.damascusproperty.app.ui.components.PropertyCard
import com.damascusproperty.app.ui.components.SectionHeader
import com.damascusproperty.app.ui.components.Series
import com.damascusproperty.app.ui.theme.Bad
import com.damascusproperty.app.ui.theme.Good
import com.damascusproperty.app.ui.theme.Muted
import com.damascusproperty.app.ui.theme.Warn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.net.URLEncoder
import kotlin.math.cos
import kotlin.math.sqrt

/** Renders one field value in the user's language. */
fun fieldText(field: String, v: JsonElement?, s: Str, geo: Geo, lex: Lexicon): String? {
    if (v == null) return null
    if (v is JsonArray) return v.mapNotNull { (it as? JsonPrimitive)?.content }.joinToString("\n").ifEmpty { null }
    val p = v as? JsonPrimitive ?: return v.toString()
    val str = p.content
    val num = p.doubleOrNull
    val b = p.booleanOrNull
    return when (field) {
        "type" -> lex.type(str, s.ar)
        "deed" -> lex.deed(str, s.ar)
        "finish" -> lex.finish(str, s.ar)
        "gov", "city", "hood", "sub" -> geo.name(str, s.ar) ?: str
        "area", "area_net", "land_area" -> num?.let { "${s.n(it)} ${s.t("m²", "م²")}" }
        "floor" -> s.floor(num)
        "floor_label" -> s.floor(null, str)
        "age" -> num?.let { s.t("${s.n(it)} years", "${s.n(it)} سنة") }
        "furnished" -> s.furnished(str)
        "owner" -> s.owner(str)
        "occupancy" -> s.occupancy(str)
        "construction" -> s.construction(str)
        "permit" -> s.permit(str)
        "orientation" -> s.orientation(str)
        "kitchen_kind" -> if (str == "american") s.t("Open (American) kitchen", "مطبخ أمريكي") else str
        "ppm2_quoted" -> num?.let { s.n(it) }
        else -> when {
            b != null -> s.yesNo(b)
            num != null -> s.n(num)
            else -> str
        }
    }
}

private fun distKm(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
    val dy = (a.first - b.first) * 111.0
    val dx = (a.second - b.second) * 111.0 * cos(Math.toRadians(a.first))
    return sqrt(dx * dx + dy * dy)
}

fun nearby(c: Card, all: List<Card>, geo: Geo, limit: Int = 12): List<Card> {
    val me = geo.center(c.sub ?: c.hood ?: c.city) ?: return emptyList()
    return all.asSequence().filter { it.id != c.id && it.status != "inactive" && it.gov == c.gov }
        .mapNotNull { o -> geo.center(o.sub ?: o.hood ?: o.city)?.let { o to distKm(me, it) } }
        .filter { it.second <= 3.0 }
        .sortedWith(compareBy({ if (it.first.hood == c.hood) 0 else 1 }, { it.second }))
        .take(limit).map { it.first }.toList()
}

fun similar(c: Card, all: List<Card>, limit: Int = 12): List<Card> = all.filter { o ->
    o.id != c.id && o.status != "inactive" && o.type == c.type && (o.city == c.city) &&
        (c.area == null || o.area == null || kotlin.math.abs(o.area - c.area) <= 0.2 * c.area) &&
        (c.usd == null || o.usd == null || kotlin.math.abs(o.usd - c.usd) <= 0.25 * c.usd)
}.sortedBy { if (it.hood == c.hood) 0 else 1 }.take(limit)

@Composable
fun DetailScreen(vm: MainViewModel, id: String, nav: (String) -> Unit, back: () -> Unit) {
    val s = LocalStr.current
    val ctx = LocalContext.current
    val geo by vm.geo.collectAsState()
    val byId by vm.byId.collectAsState()
    val cards by vm.cards.collectAsState()
    val favs by vm.favorites.collectAsState()
    val cmp by vm.compare.collectAsState()
    val settings by vm.settings.collectAsState()
    val meta by vm.meta.collectAsState()
    val card = byId[id]
    var d by remember { mutableStateOf<PropertyDetail?>(null) }
    var loading by remember { mutableStateOf(true) }
    var viewer by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(id) { loading = true; d = vm.detail(id); loading = false }
    val fav = favs.any { it.id == id }
    val inCmp = cmp.any { it.id == id }
    val isAdmin = !settings?.adminToken.isNullOrBlank()
    val cur = settings?.currency ?: "USD"
    val fx = meta?.fx?.sypNewPerUsd

    Scaffold(topBar = {
        TopAppBar(title = { Text(card?.let { vm.lex.type(it.type, s.ar) } ?: s.t("Property", "العقار"), maxLines = 1) },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
            actions = {
                IconButton(onClick = { card?.let { vm.toggleFavorite(it) } }) {
                    Icon(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null, tint = if (fav) Bad else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { vm.toggleCompare(id) }) {
                    Icon(Icons.Filled.CompareArrows, null, tint = if (inCmp) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = {
                    val link = d?.adList?.firstOrNull { !it.url.isNullOrBlank() }?.url ?: ""
                    val text = listOfNotNull(card?.title, card?.let { com.damascusproperty.app.ui.components.priceLine(it, s, cur, fx) }, link).joinToString("\n")
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                }) { Icon(Icons.Filled.Share, null) }
                if (isAdmin) IconButton(onClick = { nav("adminEdit/$id") }) { Icon(Icons.Filled.Edit, null) }
            })
    }) { pad ->
        val det = d
        if (det == null) {
            Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) {
                if (loading) CircularProgressIndicator()
                else EmptyState(s.t("Could not load this property", "تعذّر تحميل هذا العقار"), s.t("Check the connection and try again.", "تحقق من الاتصال وحاول مجدداً"))
            }
            return@Scaffold
        }
        val f = det.fields
        fun v(k: String) = fieldText(k, f[k]?.v, s, geo, vm.lex)
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 32.dp)) {
            item { Gallery(det.images, onOpen = { viewer = it }) }
            item {
                Column(Modifier.padding(16.dp)) {
                    val price = when {
                        det.price == null -> s.t("Price not stated in the ad", "السعر غير مذكور في الإعلان")
                        det.cur == "SYP" -> s.money(det.sypNew ?: det.price, "SYP")
                        else -> s.money(det.price, det.cur)
                    }
                    Text(price, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    val extras = listOfNotNull(
                        if (det.cur == "SYP" && det.usd != null) "≈ ${s.money(det.usd, "USD")} ${s.t("at the admin rate", "حسب سعر الصرف المحدد")}" else null,
                        if (det.cur == "USD" && cur == "SYP" && fx != null && det.usd != null) "≈ ${s.money(det.usd * fx, "SYP")}" else null,
                        det.ppm2?.let { s.t("$${s.n(it)} per m²", "${s.n(it)}$ للمتر المربع") },
                        if (det.priceNote == "currency_inferred") s.t("Currency inferred: the ad says millions without a currency", "العملة مستنتجة: الإعلان يذكر الملايين دون عملة") else null,
                        f["negotiable"]?.v?.let { if ((it as? JsonPrimitive)?.booleanOrNull == true) s.t("Negotiable", "قابل للتفاوض") else s.t("Fixed price", "السعر نهائي") },
                    )
                    extras.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(s.src(det.priceSrc) + " · " + s.t("asking price, not a completed sale", "سعر مطلوب وليس سعر بيع فعلي"),
                        fontSize = 11.sp, color = Muted)
                    if (det.pmin != null && det.pmax != null && det.pmin != det.pmax) Text(
                        s.t("Advertised between ${s.money(det.pmin, "USD")} and ${s.money(det.pmax, "USD")} on different platforms",
                            "معروض بين ${s.money(det.pmin, "USD")} و ${s.money(det.pmax, "USD")} على منصات مختلفة"),
                        color = Warn, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    if (det.drop != null) Text(s.t("Price dropped by ${s.money(det.drop, "USD")} · ${s.date(det.dropAt)}", "انخفض السعر ${s.money(det.drop, "USD")} · ${s.date(det.dropAt)}"),
                        color = Good, fontSize = 13.sp)
                    else if (det.reducedText == true) Text(s.t("The ad says the price was reduced", "يذكر الإعلان أن السعر خُفّض"), color = Good, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(det.title ?: "", style = MaterialTheme.typography.titleMedium)
                    Text(listOfNotNull(v("sub"), v("hood"), f["city"]?.v?.let { (it as? JsonPrimitive)?.content }?.takeIf { it != "damascus_city" }?.let { geo.name(it, s.ar) }, v("gov"))
                        .distinct().joinToString("، "), color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(top = 2.dp))
                    if (det.locConf == "low" || det.locConf == "none") Text(s.t("Location is uncertain — the ad names only the governorate or an unclear place", "الموقع غير مؤكد — الإعلان يذكر المحافظة فقط أو مكاناً غير واضح"),
                        fontSize = 11.sp, color = Warn)
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Pill(s.t("ID ${det.id}", "المعرف ${det.id}"), Muted)
                        Pill(if (det.status == "active") s.t("Active", "نشط") else s.t("No longer listed (not necessarily sold)", "لم يعد معروضاً (لا يعني أنه بيع)"),
                            if (det.status == "active") Good else Muted)
                        det.completeness?.let { Pill(s.t("Information $it% complete", "اكتمال المعلومات $it%"), MaterialTheme.colorScheme.primary) }
                        if (det.verified.isNotEmpty()) Pill(s.t("${det.verified.size} verified details", "${det.verified.size} معلومات موثّقة"), Good)
                        Pill(s.t("First seen ", "أول ظهور ") + s.date(det.published ?: det.firstSeen), Muted)
                    }
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { nav("map?focus=" + (card?.sub ?: card?.hood ?: card?.city ?: card?.gov ?: "")) }) {
                            Icon(Icons.Filled.Map, null); Text(" " + s.t("Map", "الخريطة"))
                        }
                        val key = card?.hood?.let { "hood:$it" } ?: card?.city?.takeIf { it != "damascus_city" }?.let { "city:$it" } ?: card?.gov?.let { "gov:$it" }
                        if (key != null) OutlinedButton(onClick = { nav("market/$key") }) { Text(s.t("Area market report", "تقرير سوق المنطقة")) }
                    }
                }
            }
            if (det.flags.isNotEmpty()) item {
                Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Bad.copy(alpha = 0.08f))) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Warning, null, tint = Bad); Spacer(Modifier.width(6.dp))
                            Text(s.t("Points to check before contacting", "نقاط للتحقق قبل التواصل"), fontWeight = FontWeight.SemiBold, color = Bad)
                        }
                        det.flags.forEach { Text("• " + s.flag(it), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp)) }
                        Text(s.t("These are automatic hints, not accusations.", "هذه تنبيهات آلية وليست اتهامات."), fontSize = 11.sp, color = Muted)
                    }
                }
            }
            if (det.adList.size > 1 || det.candidates.isNotEmpty()) item {
                Card(Modifier.padding(16.dp).fillMaxWidth().clickable { nav("dups/${det.id}") },
                    colors = CardDefaults.cardColors(containerColor = Warn.copy(alpha = 0.08f))) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.ContentCopy, null, tint = Warn); Spacer(Modifier.width(6.dp))
                            Text(if (det.adList.size > 1) s.t("PROPERTY MATCH DETECTED — ${det.adList.size} ads", "تم اكتشاف تطابق — ${det.adList.size} إعلانات لنفس العقار")
                                else s.t("Possible matches found", "يوجد تطابق محتمل"), fontWeight = FontWeight.SemiBold)
                        }
                        det.adList.forEach { a ->
                            Text("${s.platform(a.platform ?: a.sourceKind)} · ${a.sourceName ?: a.source} — ${a.price?.let { s.money(if (a.cur == "SYP") (a.sypNew ?: it) else it, a.cur) } ?: "—"} · ${s.date(a.published ?: a.firstSeen)}",
                                fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        if (det.candidates.isNotEmpty()) Text(s.t("${det.candidates.size} other listings may be the same property", "${det.candidates.size} إعلانات أخرى قد تكون لنفس العقار"),
                            fontSize = 13.sp, color = Warn, modifier = Modifier.padding(top = 4.dp))
                        Text(s.t("Open the comparison →", "فتح المقارنة ←"), color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            item { FieldSection(s.t("Basic information", "المعلومات الأساسية"), listOf("type", "gov", "city", "hood", "sub"), det, s, geo, vm.lex) }
            item { FieldSection(s.t("Physical specifications", "المواصفات"), listOf("area", "area_net", "land_area", "beds", "baths", "living", "kitchen", "kitchen_kind", "floor", "floor_label", "floors_total", "age", "balconies", "garden", "garage", "elevator", "storage", "furnished"), det, s, geo, vm.lex) }
            item { FieldSection(s.t("Construction and condition", "البناء والحالة"), listOf("occupancy", "finish", "construction", "heating", "cooling", "electricity", "solar", "water", "internet", "view", "lighting", "orientation"), det, s, geo, vm.lex) }
            item {
                FieldSection(s.t("Legal information", "المعلومات القانونية"), listOf("deed", "permit", "legal_notes"), det, s, geo, vm.lex,
                    footer = s.t("Legal details are as stated by the seller unless marked verified. Check the title deed at the Real Estate Directorate before paying anything.",
                        "المعلومات القانونية حسب المعلن ما لم تُعلَّم موثّقة. تحقّق من سند الملكية في مديرية المصالح العقارية قبل دفع أي مبلغ."))
            }
            item { FieldSection(s.t("Financial", "المعلومات المالية"), listOf("negotiable", "ppm2_quoted"), det, s, geo, vm.lex, showEmpty = false) }
            item { ContactSection(det, s) }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SectionHeader(s.t("Price history", "تاريخ السعر"))
                    val pts = det.history.filter { it.usd != null }.map { parseTime(it.at) to it.usd!! }
                    LineChart(listOf(Series("USD", MaterialTheme.colorScheme.primary, pts)), Modifier.fillMaxWidth()) { s.compact(it) }
                    det.history.forEach { h ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text(s.date(h.at), fontSize = 13.sp, modifier = Modifier.weight(0.3f))
                            Text(s.money(if (h.cur == "SYP") h.price else h.price, h.cur), fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.35f))
                            Text(h.source ?: "", fontSize = 12.sp, color = Muted, modifier = Modifier.weight(0.35f), maxLines = 1)
                        }
                    }
                    if (det.history.isEmpty()) Text(s.t("No price was published.", "لم يُنشر سعر."), fontSize = 13.sp, color = Muted)
                }
            }
            item { Description(det, s) }
            if (det.conflicts.isNotEmpty()) item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SectionHeader(s.t("Conflicting information between ads", "معلومات متعارضة بين الإعلانات"))
                    det.conflicts.forEach { c ->
                        Text("• " + s.field(c.field) + ": " + c.values.joinToString("  /  ") { cv ->
                            (fieldText(c.field, cv.v, s, geo, vm.lex) ?: "?") + " (" + (det.adList.firstOrNull { it.id == cv.ad }?.sourceName ?: "") + ")"
                        }, fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
            }
            if (det.missing.isNotEmpty()) item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SectionHeader(s.t("Missing information — ask the seller", "معلومات ناقصة — اسأل المعلن"))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { det.missing.forEach { Pill(s.field(it), Muted) } }
                }
            }
            if (card != null) {
                val near = nearby(card, cards, geo)
                if (near.isNotEmpty()) item {
                    Column { Box(Modifier.padding(horizontal = 16.dp)) { SectionHeader(s.t("Nearby properties", "عقارات قريبة")) }
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(near, key = { it.id }) { c ->
                                Box(Modifier.width(270.dp)) { PropertyCard(c, geo, vm.lex, cur, fx, favs.any { it.id == c.id }, { vm.toggleFavorite(c) }, { nav("property/${c.id}") }) }
                            }
                        }
                    }
                }
                val sim = similar(card, cards)
                if (sim.isNotEmpty()) item {
                    Column { Box(Modifier.padding(horizontal = 16.dp)) { SectionHeader(s.t("Similar properties", "عقارات مشابهة")) }
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(sim, key = { it.id }) { c ->
                                Box(Modifier.width(270.dp)) { PropertyCard(c, geo, vm.lex, cur, fx, favs.any { it.id == c.id }, { vm.toggleFavorite(c) }, { nav("property/${c.id}") }) }
                            }
                        }
                    }
                }
            }
            item {
                TextButton(onClick = {
                    val title = URLEncoder.encode("Report ${det.id}: ${det.title ?: ""}", "UTF-8")
                    val body = URLEncoder.encode("Property: ${det.id}\nLinks:\n" + det.adList.mapNotNull { it.url }.joinToString("\n") + "\n\nWhat is wrong?\n", "UTF-8")
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${BuildConfig.REPO}/issues/new?labels=report&title=$title&body=$body")))
                }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Icon(Icons.Filled.Flag, null); Text(" " + s.t("Report wrong or unauthorized content", "الإبلاغ عن معلومات خاطئة أو محتوى غير مصرّح"))
                }
            }
        }
    }
    viewer?.let { start -> d?.let { ImageViewer(it.images, start) { viewer = null } } }
}

@Composable
fun Gallery(images: List<String>, onOpen: (Int) -> Unit) {
    if (images.isEmpty()) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Home, null, Modifier.size(56.dp), tint = Muted)
        }
        return
    }
    val pager = rememberPagerState { images.size }
    Box {
        HorizontalPager(pager, Modifier.fillMaxWidth().aspectRatio(4f / 3f)) { i ->
            AsyncImage(images[i], null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clickable { onOpen(i) })
        }
        Text("${pager.currentPage + 1}/${images.size}", color = Color.White, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
fun ImageViewer(images: List<String>, start: Int, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val pager = rememberPagerState(initialPage = start) { images.size }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                AsyncImage(images[i], null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) { Text("✕", color = Color.White, fontSize = 20.sp) }
            Text("${pager.currentPage + 1}/${images.size}", color = Color.White, modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp))
        }
    }
}

@Composable
fun FieldSection(title: String, keys: List<String>, d: PropertyDetail, s: Str, geo: Geo, lex: Lexicon, footer: String? = null, showEmpty: Boolean = true) {
    val present = keys.filter { d.fields[it] != null }
    if (present.isEmpty() && !showEmpty) return
    Column(Modifier.padding(horizontal = 16.dp)) {
        SectionHeader(title)
        keys.forEach { k ->
            val fv: FieldVal? = d.fields[k]
            val text = fv?.let { fieldText(k, it.v, s, geo, lex) }
            if (text == null) {
                if (k in listOf("type", "hood", "area", "beds", "baths", "floor", "finish", "deed", "furnished", "elevator")) InfoRow(s.field(k), s.notAvailable)
            } else {
                val color = when (fv.src) { "verified" -> Good; "admin" -> MaterialTheme.colorScheme.primary; "ai" -> Warn; else -> Muted }
                InfoRow(s.field(k), text, s.src(fv.src), color)
            }
        }
        if (footer != null) Text(footer, fontSize = 11.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
fun ContactSection(d: PropertyDetail, s: Str) {
    val ctx = LocalContext.current
    val phones = (d.fields["phones"]?.v as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList()
    val wa = (d.fields["whatsapp"]?.v as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList()
    val tg = (d.fields["telegram"]?.v as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList()
    Column(Modifier.padding(horizontal = 16.dp)) {
        SectionHeader(s.t("Contact details", "معلومات التواصل"))
        listOf("owner", "seller", "agency").forEach { k ->
            d.fields[k]?.let { fv -> InfoRow(s.field(k), (fv.v as? JsonPrimitive)?.content?.let { if (k == "owner") s.owner(it) else it } ?: "", s.src(fv.src)) }
        }
        if (phones.isEmpty() && wa.isEmpty() && tg.isEmpty()) Text(s.t("No public contact number in the ads — use the original ad links below.", "لا يوجد رقم تواصل منشور — استخدم روابط الإعلانات الأصلية أدناه."),
            fontSize = 13.sp, color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            phones.forEach { p ->
                AssistChip(onClick = { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$p"))) }, label = { Text("\u200E" + p) },
                    leadingIcon = { Icon(Icons.Filled.Call, null, Modifier.size(16.dp)) })
            }
            wa.forEach { p ->
                AssistChip(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + p.trimStart('+')))) }, label = { Text("WhatsApp \u200E$p") })
            }
            tg.forEach { h ->
                AssistChip(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/$h"))) }, label = { Text("Telegram @$h") })
            }
        }
        Text(s.t("Original advertisements", "الإعلانات الأصلية"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
        d.adList.forEach { a ->
            if (!a.url.isNullOrBlank()) Row(Modifier.fillMaxWidth().clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(a.url))) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text("${s.platform(a.platform ?: a.sourceKind)} · ${a.sourceName ?: a.source}", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    Text(listOfNotNull(s.date(a.published ?: a.firstSeen), a.lastChecked?.let { s.t("checked ", "آخر فحص ") + s.relative(it) },
                        if (a.status == "removed") s.t("removed from the source", "حُذف من المصدر") else null).joinToString(" · "), fontSize = 11.sp, color = Muted)
                }
            }
        }
    }
}

@Composable
fun Description(d: PropertyDetail, s: Str) {
    var tab by remember { mutableIntStateOf(0) }
    val ad: AdPub? = d.adList.firstOrNull { !it.text.isNullOrBlank() }
    val summary = d.adList.firstNotNullOfOrNull { if (s.ar) it.summaryAr else it.summaryEn }
    val translation = d.adList.firstNotNullOfOrNull { if (s.ar) it.translationAr else it.translationEn }
    Column(Modifier.padding(horizontal = 16.dp)) {
        SectionHeader(s.t("Advertisement text", "نص الإعلان"))
        val tabs = listOfNotNull(s.t("Original", "الأصلي"), summary?.let { s.t("AI summary", "ملخص آلي") }, translation?.let { s.t("AI translation", "ترجمة آلية") })
        if (tabs.size > 1) TabRow(selectedTabIndex = tab.coerceAtMost(tabs.size - 1)) {
            tabs.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, fontSize = 13.sp) }) }
        }
        val body = when (tabs.getOrNull(tab)) {
            s.t("AI summary", "ملخص آلي") -> summary
            s.t("AI translation", "ترجمة آلية") -> translation
            else -> ad?.text
        }
        Text(body ?: s.t("No text available.", "لا يوجد نص."), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        if (tab > 0) Text(s.t("Generated automatically; check against the original ad.", "مولّد آلياً؛ راجعه مع الإعلان الأصلي."), fontSize = 11.sp, color = Warn)
        if (d.adList.size > 1) Text(s.t("Text from: ", "النص من: ") + (ad?.sourceName ?: ""), fontSize = 11.sp, color = Muted)
    }
}
