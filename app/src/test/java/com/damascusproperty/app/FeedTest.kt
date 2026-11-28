package com.damascusproperty.app

import com.damascusproperty.app.data.CardsFeed
import com.damascusproperty.app.data.DataStats
import com.damascusproperty.app.data.Market
import com.damascusproperty.app.data.Meta
import com.damascusproperty.app.data.PropertyDetail
import com.damascusproperty.app.data.Review
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Test

/** Decodes real feed files published by the collector (copied into test resources). */
class FeedTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true; isLenient = true }
    private fun res(name: String) = javaClass.classLoader!!.getResource("feed/$name")!!.readText()

    @Test fun cards() {
        val f = json.decodeFromString(CardsFeed.serializer(), res("properties.json"))
        assertTrue(f.items.isNotEmpty())
        assertTrue(f.items.any { it.ads > 1 })
    }

    @Test fun detail() {
        val d = json.decodeFromString(PropertyDetail.serializer(), res("detail.json"))
        assertTrue(d.adList.size > 1 && d.fields.isNotEmpty())
    }

    @Test fun others() {
        assertTrue(json.decodeFromString(Market.serializer(), res("market.json")).locs.isNotEmpty())
        assertTrue(json.decodeFromString(Meta.serializer(), res("meta.json")).sources.isNotEmpty())
        json.decodeFromString(Review.serializer(), res("review.json"))
        assertTrue(json.decodeFromString(DataStats.serializer(), res("stats.json")).properties > 0)
    }
}
