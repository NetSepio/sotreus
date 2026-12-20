/*
 * Ported from Fieldwatch (https://github.com/OffGridPete/Fieldwatch, commit 62df564).
 * Copyright (c) 2026 Off Grid Pete LLC. MIT License; see licenses/MIT-Fieldwatch.txt.
 * Modified for Sotreus: package renamed.
 */
package app.sotreus.intelligence.fieldwatch

/**
 * How many other access points the same receiver heard on this channel.
 * Frequency is the match, because channel 1 exists on 2.4 GHz and on 6 GHz.
 * A missing frequency is not matched on the channel number alone.
 */
object ChannelCompany {
    /** Null when this radio is not Wi-Fi, or it has no channel and no frequency. */
    fun others(devices: List<Sighting>, device: Sighting): Int? {
        if (device.kind != RadioKind.WIFI || device.facts.wifiObservation == WifiObservation.EDGE_PROBE) return null
        if (device.channel <= 0 && device.frequencyMhz <= 0) return null
        var count = 0
        for (other in devices) {
            if (other.kind != RadioKind.WIFI || other.key == device.key || other.facts.wifiObservation != device.facts.wifiObservation) continue
            if (sameChannel(device, other)) count++
        }
        return count
    }

    fun sentence(count: Int, receiver: WifiObservation = WifiObservation.PHONE_AP): String {
        val prefix = if (receiver == WifiObservation.EDGE_AP) "sotreus.edge.channel" else "ui.wifi.channel"
        return when (count) {
            0 -> LanguageText.text("$prefix.none")
            1 -> LanguageText.text("$prefix.other")
            else -> LanguageText.text("$prefix.others", mapOf("n" to count.toString()))
        }
    }

    /** Only access points heard by this receiver can confirm an address named in a beacon. */
    fun heardWifi(devices: List<Sighting>, receiver: WifiObservation): Set<String> = devices.mapNotNullTo(HashSet()) { row ->
        if (row.kind == RadioKind.WIFI && receiver != WifiObservation.EDGE_PROBE && row.facts.wifiObservation == receiver) {
            MacUtil.normalize(row.mac)
        } else null
    }

    private fun sameChannel(a: Sighting, b: Sighting): Boolean {
        val left = a.frequencyMhz
        val right = b.frequencyMhz
        if (left > 0 && right > 0) return left == right
        if (left > 0 || right > 0) return false
        return a.channel > 0 && a.channel == b.channel
    }
}
