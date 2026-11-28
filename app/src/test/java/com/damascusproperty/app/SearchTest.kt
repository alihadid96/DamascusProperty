package com.damascusproperty.app

import com.damascusproperty.app.data.Card
import com.damascusproperty.app.domain.Filters
import com.damascusproperty.app.domain.Geo
import com.damascusproperty.app.domain.Lexicon
import com.damascusproperty.app.domain.SearchEngine
import com.damascusproperty.app.domain.SearchSpec
import com.damascusproperty.app.domain.SortMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SearchTest {
    private val geo = Geo.parse(File("../shared/geo.json").readText())
    private val lex = Lexicon.parse(File("../shared/lexicon.json").readText())
    private val engine = SearchEngine(geo, lex)

    private fun c(id: String, gov: String, city: String?, hood: String?, usd: Double?, area: Double? = 100.0, type: String = "apartment", title: String = "شقة للبيع") =
        Card(id = id, gov = gov, city = city, hood = hood, usd = usd, price = usd, cur = "USD", area = area, type = type, title = title,
            published = "2026-11-2${id.last()}T10:00:00+00:00", beds = 2.0)

    private val all = listOf(
        c("1", "rural", "jaramana", "jaramana_wahda", 60000.0),
        c("2", "rural", "zamalka", null, 45000.0),
        c("3", "damascus", "damascus_city", "mezzeh", 150000.0, title = "شقة للبيع في المزة"),
        c("4", "rural", "douma", null, 70000.0),
        c("5", "rural", "douma", null, 30000.0, type = "land"),
        c("6", "rural", "ein_tarma", null, 90000.0),
    )

    @Test fun geographicFilterIsStrict() {
        val r = engine.search(all, SearchSpec(filters = Filters(gov = "rural", locs = setOf("douma"), types = setOf("apartment"), minPrice = 40000.0, maxPrice = 80000.0)), null)
        assertEquals(listOf("4"), r.map { it.id })
    }

    @Test fun parentTownIncludesNeighborhoods() {
        val r = engine.search(all, SearchSpec(filters = Filters(locs = setOf("jaramana"))), null)
        assertEquals(listOf("1"), r.map { it.id })
    }

    @Test fun multipleCities() {
        val r = engine.search(all, SearchSpec(filters = Filters(gov = "rural", locs = setOf("jaramana", "zamalka", "ein_tarma")), sort = SortMode.PRICE_ASC), null)
        assertEquals(listOf("2", "1", "6"), r.map { it.id })
    }

    @Test fun textSearchUsesPlaceSpellings() {
        assertEquals(listOf("3"), engine.search(all, SearchSpec(query = "Mazzeh"), null).map { it.id })
        assertEquals(listOf("3"), engine.search(all, SearchSpec(query = "apartment mezze"), null).map { it.id })
        assertTrue(engine.search(all, SearchSpec(query = "ارض دوما"), null).map { it.id } == listOf("5"))
    }

    @Test fun locationSearchFindsAlternativeSpellings() {
        assertEquals("kafr_sousa", geo.search("Kafarsouseh").first().id)
        assertEquals("kafr_sousa", geo.search("كفر سوسه").first().id)
        assertEquals("jaramana", geo.search("Jaramana").first().id)
    }
}
