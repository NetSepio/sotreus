/*
 * Ported from Fieldwatch (https://github.com/OffGridPete/Fieldwatch, commit 9e947a0).
 * Copyright (c) 2026 Off Grid Pete LLC. MIT License; see licenses/MIT-Fieldwatch.txt.
 * Modified for Sotreus: package renamed; the near/away owner filter tests removed (filters not ported).
 */
package app.sotreus.intelligence.fieldwatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerStatusTest {
    @Test
    fun findMyLongFormSplitsSeenFromAway() {
        val away = findMy("19", "00" + "11".repeat(24))
        val seen = findMy("19", "44" + "11".repeat(24))
        assertEquals(setOf(OwnerClaim.AWAY), OwnerStatus.claims(away))
        assertEquals(setOf(OwnerClaim.NEAR), OwnerStatus.claims(seen))
        val awayChip = away.withLiveDecode(emptyList()).liveDecode.single()
        assertEquals("Owner not seen in the current key window", awayChip.text)
        assertTrue(awayChip.emphasis)
        val seenChip = seen.withLiveDecode(emptyList()).liveDecode.single()
        assertEquals("Owner seen recently", seenChip.text)
        assertFalse(seenChip.emphasis)
    }

    @Test
    fun shortFindMyFormIsNearAndUncertain() {
        val short = findMy("02", "0000")
        assertEquals(setOf(OwnerClaim.NEAR), OwnerStatus.claims(short))
        val chip = short.withLiveDecode(emptyList()).liveDecode.single()
        assertEquals("Often near owner", chip.text)
        assertEquals("This is not certain.", chip.note)
        assertFalse(chip.emphasis)
    }

    @Test
    fun otherFindMyLengthsUseTheSameStatusBit() {
        val away = findMy("03", "000000")
        val seen = findMy("03", "040000")
        assertEquals(setOf(OwnerClaim.AWAY), OwnerStatus.claims(away))
        assertEquals(setOf(OwnerClaim.NEAR), OwnerStatus.claims(seen))
        assertEquals(
            "Owner not seen in the current key window",
            away.withLiveDecode(emptyList()).liveDecode.single().text,
        )
        assertEquals(
            "Owner seen recently",
            seen.withLiveDecode(emptyList()).liveDecode.single().text,
        )
    }

    @Test
    fun applePhoneFindMyIsNotAnOwnerClaim() {
        val phone = findMy("19", "00" + "11".repeat(24)).copy(fleetIds = setOf("fleet-apple-device"))
        assertTrue(OwnerStatus.claims(phone).isEmpty())
        assertTrue(phone.withLiveDecode(emptyList()).liveDecode.isEmpty())
        val named = phone.copy(name = "AirTag")
        assertEquals(setOf(OwnerClaim.AWAY), OwnerStatus.claims(named))
        val accessory = findMy("19", "00" + "11".repeat(24), serviceUuids = listOf("FD44"))
            .copy(fleetIds = setOf("fleet-apple-device"))
        assertEquals(setOf(OwnerClaim.AWAY), OwnerStatus.claims(accessory))
        val continuity = ble().copy(
            facts = RadioFacts(mfgRecords = listOf(MfgRecord(0x004C, "100100" + "1219" + "00" + "11".repeat(24)))),
        )
        assertTrue(OwnerStatus.claims(continuity).isEmpty())
    }

    @Test
    fun dultSmartTagAndFindHubUseTheSameClaims() {
        val nearDult = service("FCB2", "0001")
        val awayDult = service("FCB2", "0000")
        val withOwner = service("FD5A", "14010000112233445566778807")
        val separated = service("FD5A", "11010000112233445566778807")
        val normalHub = service("FEAA", "40" + "AB".repeat(20))
        val awayHub = service("FEAA", "41" + "AB".repeat(20))
        assertEquals(setOf(OwnerClaim.NEAR), OwnerStatus.claims(nearDult))
        assertEquals(setOf(OwnerClaim.AWAY), OwnerStatus.claims(awayDult))
        assertEquals(setOf(OwnerClaim.NEAR), OwnerStatus.claims(withOwner))
        assertEquals(setOf(OwnerClaim.AWAY), OwnerStatus.claims(separated))
        assertTrue(OwnerStatus.claims(normalHub).isEmpty())
        assertEquals(setOf(OwnerClaim.AWAY), OwnerStatus.claims(awayHub))
        assertEquals("With owner", withOwner.withLiveDecode(emptyList()).liveDecode.single().text)
    }



    private fun findMy(length: String, payload: String, serviceUuids: List<String> = emptyList()) =
        ble().copy(
            serviceUuids = serviceUuids,
            facts = RadioFacts(mfgRecords = listOf(MfgRecord(0x004C, "12$length$payload"))),
        )

    private fun service(uuid: String, hex: String) =
        ble().copy(facts = RadioFacts(serviceData = listOf(ServiceDataRecord(uuid, hex))))

    private fun ble() = Sighting(
        key = "BLE:AA:BB:CC:DD:EE:FF",
        kind = RadioKind.BLE,
        mac = "AA:BB:CC:DD:EE:FF",
        name = "",
        rssi = -50,
        rssiMin = -50,
        rssiMax = -50,
        channel = 0,
        frequencyMhz = 0,
        vendor = null,
        randomized = true,
        hiddenSsid = false,
        serviceUuids = emptyList(),
        manufacturerId = null,
        manufacturerDataHex = "",
        rawHex = "",
        extras = "",
        firstSeen = 1L,
        lastSeen = 1L,
        hitCount = 1,
        fleetIds = emptySet(),
        rssiHistory = emptyList(),
        presence = emptyList(),
    )
}
