package com.damascusproperty.app.domain

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.damascusproperty.app.data.Card
import com.damascusproperty.app.ui.Str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Exports a list of properties to Excel (.xlsx) or PDF and shares it. */
object Export {
    private fun dir(ctx: Context) = File(ctx.cacheDir, "exports").apply { mkdirs() }

    private fun rows(cards: List<Card>, geo: Geo, lex: Lexicon, s: Str, fx: Double?): List<List<Any?>> {
        val head = listOf(
            s.t("ID", "المعرف"), s.t("Title", "العنوان"), s.t("Type", "النوع"), s.t("Governorate", "المحافظة"),
            s.t("City", "المدينة"), s.t("Neighborhood", "الحي"), s.t("Asking price", "السعر المطلوب"), s.t("Currency", "العملة"),
            s.t("Price (USD)", "السعر بالدولار"), s.t("Area m²", "المساحة م²"), s.t("USD per m²", "دولار للمتر"),
            s.t("Bedrooms", "غرف النوم"), s.t("Bathrooms", "الحمامات"), s.t("Floor", "الطابق"), s.t("Finishing", "الإكساء"),
            s.t("Deed", "الملكية"), s.t("Advertiser", "المعلن"), s.t("Ads", "الإعلانات"), s.t("Platforms", "المنصات"),
            s.t("Published", "تاريخ النشر"), s.t("Status", "الحالة"),
        )
        val out = mutableListOf<List<Any?>>(head)
        for (c in cards) {
            out += listOf(
                c.id, c.title, lex.type(c.type, s.ar), geo.name(c.gov, s.ar), c.city?.takeIf { it != "damascus_city" }?.let { geo.name(it, s.ar) },
                listOfNotNull(c.hood, c.sub).mapNotNull { geo.name(it, s.ar) }.joinToString(" – "), c.price, c.cur ?: "?",
                c.usd, c.area, c.usd?.let { u -> c.area?.takeIf { it > 0 }?.let { Math.round(u / it).toDouble() } },
                c.beds, c.baths, c.floor, lex.finish(c.finish, s.ar), lex.deed(c.deed, s.ar), c.owner?.let { s.owner(it) },
                c.ads.toDouble(), c.platforms.joinToString(", ") { s.platform(it) }, s.date(c.published ?: c.firstSeen),
                if (c.status == "inactive") s.t("No longer listed", "لم يعد معروضاً") else s.t("Active", "نشط"),
            )
        }
        return out
    }

    private fun esc(v: String) = v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun col(i: Int): String {
        var n = i + 1
        val sb = StringBuilder()
        while (n > 0) { val r = (n - 1) % 26; sb.insert(0, ('A' + r)); n = (n - 1) / 26 }
        return sb.toString()
    }

    suspend fun xlsx(ctx: Context, cards: List<Card>, geo: Geo, lex: Lexicon, s: Str, fx: Double?): File = withContext(Dispatchers.IO) {
        val data = rows(cards, geo, lex, s, fx)
        val sheet = StringBuilder("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        if (s.ar) sheet.append("""<sheetViews><sheetView rightToLeft="1" workbookViewId="0"/></sheetViews>""")
        sheet.append("<sheetData>")
        data.forEachIndexed { r, row ->
            sheet.append("<row r=\"${r + 1}\">")
            row.forEachIndexed { c, v ->
                val ref = "${col(c)}${r + 1}"
                when (v) {
                    null -> {}
                    is Number -> sheet.append("<c r=\"$ref\"><v>${v.toDouble().let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }}</v></c>")
                    else -> sheet.append("<c r=\"$ref\" t=\"inlineStr\"${if (r == 0) " s=\"1\"" else ""}><is><t>${esc(v.toString())}</t></is></c>")
                }
            }
            sheet.append("</row>")
        }
        sheet.append("</sheetData></worksheet>")
        val f = File(dir(ctx), "damascus-properties-${System.currentTimeMillis() / 1000}.xlsx")
        ZipOutputStream(FileOutputStream(f)).use { z ->
            fun put(name: String, body: String) { z.putNextEntry(ZipEntry(name)); z.write(body.toByteArray(Charsets.UTF_8)); z.closeEntry() }
            put("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>""")
            put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            put("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Properties" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            put("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            put("xl/styles.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border/></borders><cellStyleXfs count="1"><xf/></cellStyleXfs><cellXfs count="2"><xf/><xf fontId="1" applyFont="1"/></cellXfs></styleSheet>""")
            put("xl/worksheets/sheet1.xml", sheet.toString())
        }
        f
    }

    suspend fun pdf(ctx: Context, title: String, cards: List<Card>, geo: Geo, lex: Lexicon, s: Str, currency: String, fx: Double?): File = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        val w = 595; val h = 842; val m = 36
        val titleP = TextPaint().apply { isAntiAlias = true; textSize = 16f; isFakeBoldText = true; color = Color.rgb(19, 41, 75) }
        val bodyP = TextPaint().apply { isAntiAlias = true; textSize = 10f; color = Color.rgb(30, 30, 30) }
        val smallP = TextPaint().apply { isAntiAlias = true; textSize = 8.5f; color = Color.rgb(90, 90, 90) }
        val line = Paint().apply { color = Color.rgb(220, 220, 220); strokeWidth = 0.8f }
        val align = if (s.ar) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
        fun layout(text: String, p: TextPaint) = StaticLayout.Builder.obtain(text, 0, text.length, p, w - 2 * m).setAlignment(align).build()
        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create())
        var y = m.toFloat()
        fun draw(l: StaticLayout) {
            if (y + l.height > h - m) {
                doc.finishPage(page); pageNo++
                page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create()); y = m.toFloat()
            }
            page.canvas.save(); page.canvas.translate(m.toFloat(), y); l.draw(page.canvas); page.canvas.restore()
            y += l.height
        }
        draw(layout(s.t("Damascus Property Intelligence — ", "دليل عقارات دمشق — ") + title, titleP))
        draw(layout(s.t("${cards.size} properties · advertised asking prices, not completed sales · ", "${cards.size} عقار · أسعار مطلوبة في الإعلانات وليست أسعار بيع فعلية · ") + s.date(java.time.Instant.now().toString()), smallP))
        y += 8
        for (c in cards.take(500)) {
            val price = when {
                c.price == null -> s.t("Price not stated", "السعر غير مذكور")
                currency == "SYP" && c.cur == "SYP" -> s.money(c.sypNew ?: c.price, "SYP")
                c.usd != null -> s.money(c.usd, "USD")
                else -> s.money(c.price, c.cur)
            }
            val place = listOfNotNull(c.sub, c.hood, c.city?.takeIf { it != "damascus_city" }, c.gov).mapNotNull { geo.name(it, s.ar) }.distinct().joinToString("، ")
            val specs = listOfNotNull(
                lex.type(c.type, s.ar), c.area?.let { "${s.n(it)} ${s.t("m²", "م²")}" },
                c.beds?.let { s.t("${s.n(it)} bedrooms", "${s.n(it)} غرف نوم") }, c.baths?.let { s.t("${s.n(it)} baths", "${s.n(it)} حمامات") },
                c.floor?.let { s.floor(it) }, lex.finish(c.finish, s.ar), lex.deed(c.deed, s.ar),
            ).joinToString(" · ")
            draw(layout("$price — ${c.title ?: ""}", bodyP.apply { isFakeBoldText = true }))
            bodyP.isFakeBoldText = false
            draw(layout("$place\n$specs\n${s.t("Ads", "الإعلانات")}: ${c.ads} (${c.platforms.joinToString(", ") { s.platform(it) }}) · ${s.date(c.published ?: c.firstSeen)} · ${c.id}", smallP))
            y += 5
            page.canvas.drawLine(m.toFloat(), y, (w - m).toFloat(), y, line)
            y += 7
        }
        doc.finishPage(page)
        val f = File(dir(ctx), "damascus-properties-${System.currentTimeMillis() / 1000}.pdf")
        FileOutputStream(f).use { doc.writeTo(it) }
        doc.close()
        f
    }

    fun share(ctx: Context, f: File) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val type = if (f.name.endsWith(".pdf")) "application/pdf" else "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        val i = Intent(Intent.ACTION_SEND).apply {
            setType(type); putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, f.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
