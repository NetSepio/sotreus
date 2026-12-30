package app.sotreus.edge.protocol.mesh

import app.sotreus.edge.fake.FakeEdge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SosTextTest {
    private val place = SosText.Place(12.9716, 77.5946, 8f, 2 * 60_000L)

    @Test fun startsWithSosThenNotePlaceAndAge() {
        assertEquals("SOS Broken ankle 12.97160,77.59460 (within 8 m, 2 min ago)", SosText.build("Broken ankle", place))
        assertEquals("SOS 12.97160,77.59460 (now)", SosText.build("  ", place.copy(accuracyM = null, ageMs = 0)))
    }

    @Test fun saysWhenThereIsNoLocation() {
        assertEquals("SOS Broken ankle No location", SosText.build("Broken ankle", null))
        assertEquals("SOS No location", SosText.build("", null))
    }

    @Test fun ageIsNeverMadeFresher() {
        fun age(ms: Long) = SosText.build("", place.copy(accuracyM = null, ageMs = ms)).substringAfter('(').removeSuffix(")")
        assertEquals("now", age(9_999))
        assertEquals("10 s ago", age(10_000))
        assertEquals("59 min ago", age(3_599_000))
        assertEquals("3 h ago", age(3 * 3_600_000L))
        assertEquals("2 days ago", age(2 * 86_400_000L))
    }

    @Test fun aLongNoteIsCutBeforeThePlace() {
        val worst = SosText.Place(-12.9716, -177.5946, 99_999f, 59 * 60_000L)
        listOf("a".repeat(400), "é".repeat(300), "🆘".repeat(120)).forEach { note ->
            val text = SosText.build(note, worst)
            assertTrue("${MeshText.bytes(text)} bytes", MeshText.fits(text))
            assertTrue(text.endsWith("-12.97160,-177.59460 (within 99999 m, 59 min ago)"))
            assertFalse(text.contains('\uFFFD'))
        }
    }

    @Test fun aNoteOnSeveralLinesBecomesOne() {
        assertEquals("SOS Broken ankle need help No location", SosText.build("Broken ankle\n\n  need help", null))
    }

    @Test fun recognisesAnSosAndNothingElse() {
        listOf("SOS", "SOS No location", " SOS: help", "SOS!", SosText.build("x", place)).forEach { assertTrue(it, SosText.isSos(it)) }
        listOf("sos un genio", "Sos", "SOSUA beach", "SOS2", "No SOS needed", SosText.SAFE, "").forEach { assertFalse(it, SosText.isSos(it)) }
    }

    @Test fun waitsGrowThenStay() {
        assertEquals(listOf(2, 3, 5, 10, 10), (1..5).map { (SosAirtime.waitAfter(it) / 60_000).toInt() })
    }

    @Test fun repeatsStayInsideTheAirtimeRules() {
        fun status(vararg f: Pair<String, Any?>) = MeshStatus.parse(FakeEdge.obj(*f))
        assertTrue(SosAirtime.mayRepeat(status("running" to true, "channel_util_pct" to 4.1, "air_util_tx_pct" to 0.8)))
        assertFalse(SosAirtime.mayRepeat(status("polite_hold" to true)))
        assertFalse(SosAirtime.mayRepeat(status("channel_util_pct" to 25.1)))
        assertTrue(SosAirtime.mayRepeat(status("duty_cycle_pct" to 10, "air_util_tx_pct" to 5.0)))
        assertFalse(SosAirtime.mayRepeat(status("duty_cycle_pct" to 10, "air_util_tx_pct" to 5.1)))
        assertTrue("no limit in this region", SosAirtime.mayRepeat(status("duty_cycle_pct" to 100, "air_util_tx_pct" to 60.0)))
    }

    @Test fun knowsWhichChannelsAnyoneCanRead() {
        fun ch(psk: String) = MeshChannel("Team", psk, 13)
        listOf("default", "none", "simple1", "simple10", "base64:AQ==").forEach { assertTrue(it, ch(it).isPublic) }
        assertFalse(ch("base64:q83vASNFZ4mrze8BI0VniQ==").isPublic)
    }

    @Test fun aChannelTagFollowsItsNameAndKeyNotItsSlot() {
        val team = MeshChannel("Team", "base64:q83vASNFZ4mrze8BI0VniQ==", 19)
        assertEquals(team.tag("LONG_FAST", 1), team.copy(positionPrecision = 13).tag("LONG_FAST", 3))
        assertNotEquals(team.tag("LONG_FAST", 1), team.copy(psk = "default").tag("LONG_FAST", 1))
        assertNotEquals(team.tag("LONG_FAST", 1), team.copy(name = "Crew").tag("LONG_FAST", 1))
        assertFalse(team.tag("LONG_FAST", 1).contains("q83v"))
    }
}
