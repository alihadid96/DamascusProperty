@file:OptIn(ExperimentalMaterial3Api::class)

package com.damascusproperty.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.damascusproperty.app.data.Card as PCard
import com.damascusproperty.app.domain.Geo
import com.damascusproperty.app.ui.LocalStr
import com.damascusproperty.app.ui.MainViewModel
import com.damascusproperty.app.ui.Str
import com.damascusproperty.app.ui.components.PropertyCard
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import kotlin.math.max
import kotlin.math.sqrt

enum class MapMode { PRICES, DENSITY, HEAT }

data class LocAgg(val id: String, val lat: Double, val lon: Double, val cards: List<PCard>, val medUsd: Double?, val medPpm2: Double?)

private fun median(v: List<Double>): Double? {
    if (v.isEmpty()) return null
    val s = v.sorted(); val m = s.size / 2
    return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2
}

fun aggregate(cards: List<PCard>, geo: Geo): Pair<List<LocAgg>, Int> {
    var off = 0
    val groups = HashMap<String, MutableList<PCard>>()
    for (c in cards) {
        val key = listOfNotNull(c.sub, c.hood, c.city?.takeIf { it != "damascus_city" }).firstOrNull { geo.center(it) != null }
        if (key == null) { off++; continue }
        groups.getOrPut(key) { mutableListOf() }.add(c)
    }
    val out = groups.mapNotNull { (k, l) ->
        val c = geo.center(k) ?: return@mapNotNull null
        LocAgg(k, c.first, c.second, l, median(l.mapNotNull { it.usd }), median(l.mapNotNull { p -> p.usd?.let { u -> p.area?.takeIf { it > 0 }?.let { u / it } } }))
    }
    return out to off
}

private fun labelBitmap(text: String, sub: String?, bg: Int, density: Float): Bitmap {
    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = 12.5f * density; typeface = Typeface.DEFAULT_BOLD }
    val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; alpha = 220; textSize = 10f * density }
    val w = max(tp.measureText(text), sub?.let { sp.measureText(it) } ?: 0f) + 16 * density
    val h = (if (sub != null) 34 else 22) * density + 6 * density
    val bmp = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
    val cv = Canvas(bmp)
    val bgp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg }
    cv.drawRoundRect(RectF(0f, 0f, w, h - 6 * density), 9 * density, 9 * density, bgp)
    val path = android.graphics.Path().apply {
        moveTo(w / 2 - 6 * density, h - 6 * density); lineTo(w / 2, h); lineTo(w / 2 + 6 * density, h - 6 * density); close()
    }
    cv.drawPath(path, bgp)
    cv.drawText(text, 8 * density, 16 * density, tp)
    if (sub != null) cv.drawText(sub, 8 * density, 29 * density, sp)
    return bmp
}

private fun heatColor(t: Double): Int {
    // green (cheap) → yellow → red (expensive)
    val c = t.coerceIn(0.0, 1.0)
    val r = (if (c < 0.5) c * 2 else 1.0) * 220
    val g = (if (c < 0.5) 1.0 else (1 - c) * 2) * 170
    return android.graphics.Color.argb(120, r.toInt() + 20, g.toInt() + 30, 40)
}

@Composable
fun MapScreen(vm: MainViewModel, focus: String?, nav: (String) -> Unit) {
    val s = LocalStr.current
    val ctx = LocalContext.current
    val results by vm.results.collectAsState()
    val geo by vm.geo.collectAsState()
    val favs by vm.favorites.collectAsState()
    val settings by vm.settings.collectAsState()
    val meta by vm.meta.collectAsState()
    val cur = settings?.currency ?: "USD"
    var mode by remember { mutableStateOf(MapMode.PRICES) }
    var selected by remember { mutableStateOf<String?>(focus?.takeIf { it.isNotBlank() }) }
    val list = results ?: emptyList()
    val (aggs, offMap) = remember(list, geo) { aggregate(list, geo) }
    val density = ctx.resources.displayMetrics.density
    val navy = MaterialTheme.colorScheme.primary.toArgb()
    val green = MaterialTheme.colorScheme.secondary.toArgb()

    val map = remember {
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            minZoomLevel = 8.0
            maxZoomLevel = 18.0
            setScrollableAreaLimitDouble(BoundingBox(34.75, 38.95, 32.55, 35.55))
            controller.setZoom(11.0)
            controller.setCenter(GeoPoint(33.51, 36.29))
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) map.onResume()
            if (e == Lifecycle.Event.ON_PAUSE) map.onPause()
        }
        owner.lifecycle.addObserver(obs)
        map.onResume()
        onDispose { owner.lifecycle.removeObserver(obs); map.onPause() }
    }
    LaunchedEffect(focus, geo) {
        val f = focus?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        geo.center(f)?.let { (la, lo) ->
            map.controller.setZoom(if (geo.locs[f]?.kind == "area") 15.0 else if (geo.govs.containsKey(f)) 11.0 else 14.0)
            map.controller.setCenter(GeoPoint(la, lo))
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { map }, modifier = Modifier.fillMaxSize(), update = { mv ->
            mv.overlays.clear()
            val maxN = aggs.maxOfOrNull { it.cards.size } ?: 1
            val ppms = aggs.mapNotNull { it.medPpm2 }.sorted()
            fun rank(v: Double?): Double = if (v == null || ppms.size < 2) 0.5 else ppms.indexOfFirst { it >= v }.coerceAtLeast(0).toDouble() / (ppms.size - 1)
            for (a in aggs) {
                val p = GeoPoint(a.lat, a.lon)
                if (mode != MapMode.PRICES) {
                    val radius = if (mode == MapMode.DENSITY) 250 + 1100 * sqrt(a.cards.size.toDouble() / maxN) else 700.0
                    val poly = Polygon(mv).apply {
                        points = Polygon.pointsAsCircle(p, radius)
                        fillPaint.color = if (mode == MapMode.DENSITY) android.graphics.Color.argb(90, 19, 41, 75) else heatColor(rank(a.medPpm2))
                        outlinePaint.color = android.graphics.Color.argb(160, 255, 255, 255)
                        outlinePaint.strokeWidth = 2f
                        setOnClickListener { _, _, _ -> selected = a.id; true }
                    }
                    mv.overlays.add(poly)
                }
                val name = geo.name(a.id, s.ar) ?: a.id
                val text = when (mode) {
                    MapMode.PRICES -> a.medUsd?.let { s.compact(it) } ?: "${a.cards.size}"
                    MapMode.DENSITY -> "${a.cards.size}"
                    MapMode.HEAT -> a.medPpm2?.let { "$" + s.n(it) + "/m²" } ?: "—"
                }
                val m = Marker(mv).apply {
                    position = p
                    icon = BitmapDrawable(ctx.resources, labelBitmap(text, "$name · ${a.cards.size}", if (a.id == selected) green else navy, density))
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    setOnMarkerClickListener { _, _ -> selected = a.id; true }
                    infoWindow = null
                }
                mv.overlays.add(m)
            }
            // properties whose advertiser published exact coordinates
            for (c in list.filter { it.lat != null && it.lon != null }.take(300)) {
                mv.overlays.add(Marker(mv).apply {
                    position = GeoPoint(c.lat!!, c.lon!!)
                    icon = BitmapDrawable(ctx.resources, labelBitmap(c.usd?.let { s.compact(it) } ?: "•", null, green, density))
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    setOnMarkerClickListener { _, _ -> nav("property/${c.id}"); true }
                    infoWindow = null
                })
            }
            mv.invalidate()
        })
        Column(Modifier.align(Alignment.TopCenter).padding(10.dp)) {
            Row(Modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)).padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(mode == MapMode.PRICES, { mode = MapMode.PRICES }, label = { Text(s.t("Prices", "الأسعار")) })
                FilterChip(mode == MapMode.DENSITY, { mode = MapMode.DENSITY }, label = { Text(s.t("Density", "الكثافة")) })
                FilterChip(mode == MapMode.HEAT, { mode = MapMode.HEAT }, label = { Text(s.t("Price/m² heat", "حرارة سعر المتر")) })
            }
            Text(s.t("${list.size} properties · markers sit at neighborhood centres, not exact addresses", "${list.size} عقار · العلامات في مراكز الأحياء وليست عناوين دقيقة") +
                if (offMap > 0) s.t(" · $offMap without a mapped place", " · $offMap دون موقع على الخريطة") else "",
                fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)).padding(horizontal = 8.dp, vertical = 3.dp))
            if (mode == MapMode.HEAT) Row(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(s.t("cheaper", "أرخص"), fontSize = 11.sp)
                listOf(0.0, 0.25, 0.5, 0.75, 1.0).forEach { t ->
                    Box(Modifier.padding(horizontal = 2.dp).size(16.dp, 10.dp).background(Color(heatColor(t)).copy(alpha = 0.9f)))
                }
                Text(s.t("more expensive", "أغلى"), fontSize = 11.sp)
            }
        }
        val sel = aggs.firstOrNull { it.id == selected }
        if (sel != null) Card(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp), shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(vertical = 10.dp)) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(geo.name(sel.id, s.ar) ?: sel.id, fontWeight = FontWeight.Bold)
                        Text(s.t("${sel.cards.size} properties · median ${s.compact(sel.medUsd)}", "${sel.cards.size} عقار · الوسيط ${s.compact(sel.medUsd)}") +
                            (sel.medPpm2?.let { " · $" + s.n(it) + s.t("/m²", "/م²") } ?: ""), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { selected = null }) { Text("✕") }
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sel.cards.take(25), key = { it.id }) { c ->
                        Box(Modifier.width(250.dp)) {
                            PropertyCard(c, geo, vm.lex, cur, meta?.fx?.sypNewPerUsd, favs.any { it.id == c.id }, { vm.toggleFavorite(c) }, { nav("property/${c.id}") }, compact = true)
                        }
                    }
                }
                Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val f = vm.search.value.filters
                        vm.setFilters(f.copy(gov = geo.govOf(sel.id), locs = setOf(sel.id))); nav("search")
                    }) { Text(s.t("List all", "عرض الكل")) }
                    val near = nearestLocs(sel, aggs).take(2).map { it.id }
                    if (near.isNotEmpty()) OutlinedButton(onClick = { nav("compare?locs=" + (listOf(sel.id) + near).joinToString(",")) }) {
                        Text(s.t("Compare nearby", "قارن مع المجاور"))
                    }
                }
            }
        }
    }
}

private fun nearestLocs(a: LocAgg, all: List<LocAgg>): List<LocAgg> = all.filter { it.id != a.id }
    .sortedBy { val dy = it.lat - a.lat; val dx = (it.lon - a.lon) * 0.84; dx * dx + dy * dy }
