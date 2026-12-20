/*
 * Adapted from Fieldwatch DeviceDetailText (https://github.com/OffGridPete/Fieldwatch, commit 60c8ecc).
 * Copyright (c) 2026 Off Grid Pete LLC. MIT License; see licenses/MIT-Fieldwatch.txt.
 * Modified for Sotreus: rows only, without the notes; only the structured facts. Find My owner status
 * and the advertisement lines from upstream commit 9e947a0. Wi-Fi claims and BLE details from commit 62df564.
 */
package app.sotreus.intelligence.fieldwatch

/** One thing a radio's advertisement says, for its detail page. */
data class FactRow(val label: String, val value: String)

/**
 * Structured readings include Wi-Fi beacon claims, Bluetooth sensors and services, Remote ID
 * authentication and the French plate, SmartTag, HomeKit, Matter, Amazon Sidewalk, BTHome and
 * Exposure Notification. [masked] hides identifiers. Signature decode fields are separate
 * ([SignatureFieldDecoder]).
 */
object DecodedFacts {
    fun rows(device: Sighting, masked: Boolean, nearby: List<Sighting>? = null): List<FactRow> {
        val facts = device.facts
        val out = ArrayList<FactRow>(8)
        fun add(rows: List<Pair<String, String>>) = rows.forEach { (label, value) -> out += FactRow(label, value) }
        if (device.kind == RadioKind.WIFI) {
            val receiver = facts.wifiObservation
            if (receiver == WifiObservation.EDGE_PROBE) return emptyList()
            // Device and network names in a beacon can identify a household.
            val visible = if (masked) facts.copy(wps = facts.wps?.copy(deviceName = null), ciscoName = null) else facts
            add(RadioFacts.claims(device.name, masked, visible))
            if (nearby != null) {
                ChannelCompany.others(nearby, device)?.let {
                    out += FactRow(LanguageText.text("sotreus.wifi.channel"), ChannelCompany.sentence(it, receiver))
                }
                val others = WifiNameFold.others(nearby.filter { it.facts.wifiObservation == receiver }, device)
                if (others.isNotEmpty()) out += FactRow(LanguageText.text("sotreus.wifi.same"), others.size.toString())
            }
            if (!facts.apRadios.isNullOrEmpty()) {
                val heard = ChannelCompany.heardWifi(nearby.orEmpty(), receiver)
                val heardKey = if (receiver == WifiObservation.EDGE_AP) "sotreus.edge.heard" else "ui.ap.radio.heard"
                for (radio in facts.apRadios) {
                    val shown = if (masked) radio.copy(name = null) else radio
                    val parts = listOfNotNull(
                        MacUtil.screenMac(radio.mac, masked),
                        shown.detail().ifBlank { null },
                        LanguageText.text(heardKey).takeIf { MacUtil.normalize(radio.mac) in heard },
                    )
                    out += FactRow(LanguageText.text("ui.ap.radios"), parts.joinToString(" · "))
                }
            }
        } else if (device.kind == RadioKind.BLE) {
            AdvPayloadDecoder.detailReadings(device, masked).forEach { out += FactRow(it.label, it.value) }
        }
        wifiElements(facts)?.let { out += FactRow(LanguageText.text("sotreus.wifi.elements"), it) }
        device.payloadAuth?.let { auth ->
            out += FactRow(
                LanguageText.text("rid.auth.type"),
                if (auth.type == 0) auth.typeName() else LanguageText.text("sotreus.rid.auth.value", mapOf("type" to auth.typeName())),
            )
        }
        add(FrenchRid.fromFacts(facts).lines(masked))
        OwnerStatus.findMyChips(device).forEach { chip ->
            out += FactRow(LanguageText.text("sotreus.findmy"), chip.reportLabel() + if (chip.note.isBlank()) "" else ". " + chip.note)
        }
        SmartTag.read(device)?.let { tag ->
            tag.state?.let { out += FactRow(LanguageText.text("sotreus.smarttag.state"), it) }
            out += FactRow(LanguageText.text("device.battery"), tag.battery)
            out += FactRow("UWB", tag.uwb)
        }
        facts.homekit?.let { hk ->
            out += FactRow(LanguageText.text("hk.category"), hk.categoryName)
            out += FactRow(LanguageText.text("hk.paired"), LanguageText.text(if (hk.paired) "hk.paired.yes" else "hk.paired.no"))
            out += FactRow(LanguageText.text("hk.deviceid"), MacUtil.screenMac(hk.deviceId, masked))
        }
        facts.matter?.let { matter ->
            out += FactRow(LanguageText.text("matter.mode"), matter.headline())
            add(matter.rows(masked))
        }
        facts.sidewalk?.let { sidewalk ->
            out += FactRow(LanguageText.text("sw.beacon"), sidewalk.headline())
            add(listOf(sidewalk.batteryRow()))
        }
        facts.bthome?.let { bthome ->
            bthome.encryptedLine()?.let { out += FactRow("BTHome", it) }
            add(bthome.objectRows(masked))
        }
        facts.serviceData.firstNotNullOfOrNull { ExposureNotification.label(it) }?.let { label ->
            if (label.rows.isEmpty()) label.fallback?.let { out += FactRow(LanguageText.text("en.label"), it) } else add(label.rows)
        }
        return out.distinct()
    }

    /**
     * How Android received the advertisement: PHY, advertising set, legacy or extended, complete or
     * cut short. Empty for Wi-Fi, and for an Edge advertisement, which carries none of them.
     */
    fun advertisement(device: Sighting): List<FactRow> {
        if (device.kind != RadioKind.BLE) return emptyList()
        val facts = device.facts
        // The PHY names only: the upstream gloss speaks of range.
        val phy = listOfNotNull(facts.primaryPhy, facts.secondaryPhy).filter { it != RadioFacts.PHY_UNUSED }.distinct()
            .takeIf { it.isNotEmpty() }?.let { FactRow(LanguageText.text("ui.radio.phy"), it.joinToString(" / ")) }
        return listOfNotNull(phy) + DeviceExplain.advertisementMeta(facts).map { (label, value) -> FactRow(label, value) }
    }

    /** Names of published Wi-Fi elements in the beacon (WPS, Wi-Fi Direct, EasyMesh…). */
    private fun wifiElements(facts: RadioFacts): String? =
        facts.vendorIes.mapNotNull { VendorIeLabel.element(it)?.substringBefore(". ") }
            .distinct().joinToString(", ").ifBlank { null }
}
