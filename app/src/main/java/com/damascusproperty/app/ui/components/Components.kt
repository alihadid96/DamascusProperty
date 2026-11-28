@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.damascusproperty.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bathtub
import androidx.compose.material.icons.filled.Bed
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SquareFoot
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.damascusproperty.app.data.Card
import com.damascusproperty.app.domain.Geo
import com.damascusproperty.app.domain.Lexicon
import com.damascusproperty.app.domain.LocDef
import com.damascusproperty.app.ui.LocalStr
import com.damascusproperty.app.ui.Str
import com.damascusproperty.app.ui.theme.Bad
import com.damascusproperty.app.ui.theme.Good
import com.damascusproperty.app.ui.theme.Muted
import com.damascusproperty.app.ui.theme.Warn

fun placeText(c: Card, geo: Geo, ar: Boolean): String {
    val parts = mutableListOf<String>()
    c.sub?.let { geo.name(it, ar)?.let(parts::add) }
    c.hood?.let { geo.name(it, ar)?.let(parts::add) }
    if (c.city != null && c.city != "damascus_city") geo.name(c.city, ar)?.let(parts::add)
    c.gov?.let { geo.name(it, ar)?.let(parts::add) }
    return parts.distinct().joinToString(if (ar) "، " else ", ").ifEmpty { if (ar) "الموقع غير محدد" else "Location not set" }
}

/** Price as advertised, plus the converted value when it differs. */
fun priceLine(c: Card, s: Str, currency: String, fx: Double?): String {
    if (c.price == null) return s.t("Price not stated", "السعر غير مذكور")
    val main = when {
        currency == "SYP" && c.cur == "SYP" -> s.money(c.sypNew ?: c.price, "SYP")
        currency == "SYP" && c.usd != null && fx != null -> s.money(c.usd * fx, "SYP")
        c.cur == "USD" -> s.money(c.price, "USD")
        c.cur == "SYP" && c.usd != null -> s.money(c.usd, "USD")
        c.cur == "SYP" -> s.money(c.sypNew ?: c.price, "SYP")
        else -> s.money(c.price, null)
    }
    return main
}

@Composable
fun Pill(text: String, color: Color = MaterialTheme.colorScheme.secondary, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Row(
        Modifier.clip(RoundedCornerShape(7.dp)).background(color.copy(alpha = 0.11f)).padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(12.dp), tint = color); Spacer(Modifier.width(3.dp)) }
        Text(text, color = color, fontSize = 11.sp, maxLines = 1, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun Spec(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(3.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun PropertyCard(
    c: Card, geo: Geo, lex: Lexicon, currency: String, fx: Double?, favorite: Boolean,
    onFavorite: () -> Unit, onClick: () -> Unit, compact: Boolean = false,
) {
    val s = LocalStr.current
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column {
            if (!compact) Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant)) {
                if (c.img != null) AsyncImage(model = c.img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Filled.Home, null, Modifier.align(Alignment.Center).size(42.dp), tint = Muted)
                Row(Modifier.align(Alignment.TopStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (c.ads > 1) Pill(s.t("${c.ads} ads", "${c.ads} إعلانات"), Color.White)
                    if (c.status == "inactive") Pill(s.t("No longer listed", "لم يعد معروضاً"), Color.White)
                }
                IconButton(onClick = onFavorite, modifier = Modifier.align(Alignment.TopEnd)) {
                    Icon(if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null,
                        tint = if (favorite) Bad else Color.White)
                }
                if (c.imgs != null && c.imgs > 1) Text("📷 ${c.imgs}", color = Color.White, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(priceLine(c, s, currency, fx), style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (compact) IconButton(onClick = onFavorite) {
                        Icon(if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null, tint = if (favorite) Bad else Muted)
                    }
                }
                val ppm = c.usd?.let { u -> c.area?.takeIf { it > 0 }?.let { u / it } }
                if (ppm != null || (c.pmin != null && c.pmax != null && c.pmin != c.pmax)) {
                    Text(listOfNotNull(
                        ppm?.let { s.t("$${s.n(it)}/m²", "${s.n(it)}$ للمتر") },
                        if (c.pmin != null && c.pmax != null && c.pmin != c.pmax) s.t("Other ads: ${s.compact(c.pmin)}–${s.compact(c.pmax)}", "إعلانات أخرى: ${s.compact(c.pmin)}–${s.compact(c.pmax)}") else null,
                    ).joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                Text(c.title ?: (lex.type(c.type, s.ar) ?: s.t("Property", "عقار")), style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(Icons.Filled.LocationOn, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.secondary)
                    Text(placeText(c, geo, s.ar), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    c.area?.let { Spec(Icons.Filled.SquareFoot, "${s.n(it)} ${s.t("m²", "م²")}") }
                    c.beds?.let { Spec(Icons.Filled.Bed, s.n(it)) }
                    c.baths?.let { Spec(Icons.Filled.Bathtub, s.n(it)) }
                    c.floor?.let { Text(s.floor(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    lex.type(c.type, s.ar)?.let { Pill(it, MaterialTheme.colorScheme.primary) }
                    if (c.drop != null || c.reducedText == true) Pill(
                        if (c.drop != null) s.t("Price down ${s.compact(c.drop)}", "انخفض ${s.compact(c.drop)}") else s.t("Price reduced", "تم تخفيض السعر"),
                        Good, Icons.Filled.TrendingDown)
                    if ((c.cand ?: 0) > 0) Pill(s.t("Possible duplicate", "تكرار محتمل"), Warn, Icons.Filled.ContentCopy)
                    lex.finish(c.finish, s.ar)?.let { Pill(it) }
                    lex.deed(c.deed, s.ar)?.let { Pill(it) }
                    if (c.owner == "owner") Pill(s.owner("owner"), Good)
                    if (c.verified.isNotEmpty()) Pill(s.t("Verified details", "معلومات موثّقة"), Good)
                    if (c.flags.isNotEmpty()) Pill(s.t("Check carefully", "تحقق بعناية"), Bad, Icons.Filled.Warning)
                    Pill(c.platforms.joinToString(" + ") { s.platform(it) } + " · " + s.relative(c.published ?: c.firstSeen), Muted)
                }
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun SearchField(
    value: String, onChange: (String) -> Unit, placeholder: String,
    modifier: Modifier = Modifier, focusRequester: FocusRequester? = null, onSubmit: () -> Unit = {},
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Clear, null) } },
        shape = RoundedCornerShape(28.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        ),
        modifier = modifier.fillMaxWidth().let { m -> if (focusRequester != null) m.focusRequester(focusRequester) else m },
    )
}

@Composable
fun <T> ChoiceChips(options: List<T>, selected: Set<T>, label: (T) -> String, onToggle: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(selected = o in selected, onClick = { onToggle(o) }, label = { Text(label(o)) }) }
    }
}

@Composable
fun EmptyState(title: String, body: String? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🏠", fontSize = 40.sp)
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp))
            if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, sub: String? = null, color: Color = MaterialTheme.colorScheme.primary) {
    Card(modifier, shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value, style = MaterialTheme.typography.titleLarge, color = color, maxLines = 1)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}

@Composable
fun InfoRow(label: String, value: String, note: String? = null, noteColor: Color = Muted) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.42f))
        Column(Modifier.weight(0.58f)) {
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (note != null) Text(note, fontSize = 11.sp, color = noteColor)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** Searchable multi-level location picker (governorate → town → neighborhood → area). */
@Composable
fun LocationPicker(
    geo: Geo, gov: String?, selected: Set<String>, multi: Boolean = true,
    onDone: (gov: String?, locs: Set<String>) -> Unit, onDismiss: () -> Unit,
) {
    val s = LocalStr.current
    var g by remember { mutableStateOf(gov ?: selected.firstOrNull()?.let { geo.govOf(it) } ?: "damascus") }
    var sel by remember { mutableStateOf(selected) }
    var q by remember { mutableStateOf("") }
    var open by remember { mutableStateOf(setOf<String>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onDone(g, sel) }) { Text(s.t("Apply", "تطبيق")) } },
        dismissButton = {
            Row {
                TextButton(onClick = { sel = emptySet() }) { Text(s.t("Clear", "مسح")) }
                TextButton(onClick = onDismiss) { Text(s.t("Cancel", "إلغاء")) }
            }
        },
        title = { Text(s.t("Choose locations", "اختر المواقع")) },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("damascus", "rural").forEach { id ->
                        FilterChip(selected = g == id, onClick = { if (g != id) { g = id; sel = emptySet() } },
                            label = { Text(geo.name(id, s.ar) ?: id) })
                    }
                }
                OutlinedTextField(q, { q = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    placeholder = { Text(s.t("Search: Mezzeh, جرمانا, Kafarsouseh…", "ابحث: المزة، Jaramana، كفر سوسة…")) },
                    leadingIcon = { Icon(Icons.Filled.Search, null) })
                val items: List<Pair<LocDef, Int>> = if (q.isNotBlank()) geo.search(q, g).map { it to 0 } else {
                    val out = mutableListOf<Pair<LocDef, Int>>()
                    fun add(l: LocDef, depth: Int) {
                        out.add(l to depth)
                        if (l.id in open) geo.childrenOf(l.id).forEach { add(it, depth + 1) }
                    }
                    geo.topLevel(g).forEach { add(it, 0) }
                    out
                }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(items, key = { it.first.id }) { (l, depth) ->
                        val kids = geo.childrenOf(l.id).isNotEmpty()
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                sel = if (multi) (if (l.id in sel) sel - l.id else sel + l.id) else setOf(l.id)
                            }.padding(start = (depth * 18).dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = l.id in sel, onCheckedChange = {
                                sel = if (multi) (if (l.id in sel) sel - l.id else sel + l.id) else setOf(l.id)
                            })
                            Column(Modifier.weight(1f)) {
                                Text(if (s.ar) l.ar else l.en, style = MaterialTheme.typography.bodyMedium)
                                val grp = l.group?.let { geo.groups[it] }?.let { if (s.ar) it.ar else it.en }
                                val par = l.parent?.takeIf { it != "damascus_city" }?.let { geo.name(it, s.ar) }
                                Text(listOfNotNull(if (s.ar) l.en else l.ar, par, if (depth == 0 && q.isBlank()) null else grp).joinToString(" · "),
                                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (kids && q.isBlank()) IconButton(onClick = { open = if (l.id in open) open - l.id else open + l.id }) {
                                Icon(if (l.id in open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null)
                            }
                        }
                    }
                }
            }
        },
    )
}
