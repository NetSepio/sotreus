/*
 * Ported from Fieldwatch (https://github.com/OffGridPete/Fieldwatch, commit 9e947a0).
 * Copyright (c) 2026 Off Grid Pete LLC. MIT License; see licenses/MIT-Fieldwatch.txt.
 * Modified for Sotreus: package renamed; Sotreus imports; the PHY test from upstream BleAdParserTest.
 */
package app.sotreus.sensing.radio

import android.bluetooth.le.ScanResult
import app.sotreus.intelligence.fieldwatch.DeviceExplain
import app.sotreus.intelligence.fieldwatch.RadioFacts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BleAdMetaTest {
    @Test
    fun setIdZeroIsKeptAndNotPresentIsAbsent() {
        assertNull(BleAdParser.advertisingSid(ScanResult.SID_NOT_PRESENT))
        assertEquals(0, BleAdParser.advertisingSid(0))
        assertEquals(15, BleAdParser.advertisingSid(15))
    }

    @Test
    fun completeAndCutShortStayDistinct() {
        assertEquals(false, BleAdParser.advertisementCutShort(ScanResult.DATA_COMPLETE))
        assertEquals(true, BleAdParser.advertisementCutShort(ScanResult.DATA_TRUNCATED))
        assertNull(BleAdParser.advertisementCutShort(1))
    }

    @Test
    fun metaLinesOmitUnknownAndShowSetZero() {
        val lines = DeviceExplain.advertisementMeta(
            RadioFacts(
                advertisingSid = 0,
                legacyAdvertising = false,
                advertisementCutShort = true,
            ),
        )
        assertEquals(
            listOf(
                "Advertising set" to "0",
                "Advertising type" to "Extended",
                "Advertisement data" to "Cut short",
            ),
            lines,
        )
        assertEquals(emptyList<Pair<String, String>>(), DeviceExplain.advertisementMeta(RadioFacts()))
        assertEquals(
            emptyList<Pair<String, String>>(),
            DeviceExplain.advertisementMeta(
                RadioFacts(
                    elapsedNs = "1",
                    scanRecordPresent = false,
                    periodicIntervalRaw = 81,
                ),
            ),
        )
    }

    @Test
    fun unusedPhyStaysDistinctFromANamedPhy() {
        assertEquals(RadioFacts.PHY_UNUSED, BleAdParser.phyName(ScanResult.PHY_UNUSED))
        assertEquals("LE 1M", BleAdParser.phyName(1))
        assertEquals("LE 2M", BleAdParser.phyName(2))
        assertEquals("LE Coded", BleAdParser.phyName(3))
    }
}
