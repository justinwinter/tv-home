package dev.jw.tvhome.search

import org.junit.Assert.assertEquals
import org.junit.Test

class ProvidersTest {
    @Test fun dropsTrackingParameters() {
        assertEquals(
            "https://play.hbomax.com/video/watch/abc",
            Providers.withoutTracking("https://play.hbomax.com/video/watch/abc?utm_source=universal_search"),
        )
        assertEquals(
            "https://x.com/p?a=1&b=2",
            Providers.withoutTracking("https://x.com/p?utm_source=s&a=1&utm_medium=m&b=2"),
        )
    }

    @Test fun primeAndMaxGetAlternateHosts() {
        val prime = Providers.byKey("prime")!!
        assertEquals(
            listOf(
                "https://watch.amazon.com/detail?gti=amzn1.dv.gti.x",
                "https://app.primevideo.com/detail?gti=amzn1.dv.gti.x",
            ),
            Providers.linkCandidates(prime, "https://watch.amazon.com/detail?gti=amzn1.dv.gti.x"),
        )
    }

    @Test fun catalogNamesMapToApps() {
        assertEquals("netflix", Providers.forCatalogName("netflixbasicwithads")?.key)
        assertEquals("peacock", Providers.forCatalogName("peacocktvpremium")?.key)
        assertEquals(null, Providers.forCatalogName("amazonparamountplus"))
    }
}
