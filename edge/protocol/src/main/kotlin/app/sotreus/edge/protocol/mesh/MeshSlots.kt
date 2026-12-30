package app.sotreus.edge.protocol.mesh

import kotlin.math.floor

/**
 * The frequency slots of the Edge's region and preset (`config.mesh.channel_num`). Nodes hear each
 * other only on the same slot. The Edge reports names, not frequencies, so the bands are listed here
 * as in its firmware (Meshtastic 2.7), and the slot is worked out the same way. Slots count from 1.
 */
class MeshSlots private constructor(
    private val startMhz: Double,
    private val widthMhz: Double,
    val count: Int,
    /** The slot the main channel's name gives. */
    val automatic: Int,
    /** The slot of a mesh that left the main channel's name blank: where most nodes on this preset are. */
    val usual: Int,
    /** The owner's choice, as the Edge applies it; null while automatic. */
    val chosen: Int?,
    /** The preset in use: `LONG_FAST` when the one set is too wide for the region. */
    val preset: String,
) {
    val inUse: Int get() = chosen ?: automatic

    fun frequencyMhz(slot: Int): Double = startMhz + widthMhz / 2 + (slot - 1) * widthMhz

    companion object {
        private const val FALLBACK = "LONG_FAST"

        private val BANDS_MHZ = mapOf(
            "US" to (902.0 to 928.0), "EU_433" to (433.0 to 434.0), "EU_868" to (869.4 to 869.65), "CN" to (470.0 to 510.0),
            "JP" to (920.5 to 923.5), "ANZ" to (915.0 to 928.0), "KR" to (920.0 to 923.0), "TW" to (920.0 to 925.0),
            "RU" to (868.7 to 869.2), "IN" to (865.0 to 867.0), "NZ_865" to (864.0 to 868.0), "TH" to (920.0 to 925.0),
            "UA_433" to (433.0 to 434.7), "UA_868" to (868.0 to 868.6), "MY_433" to (433.0 to 435.0), "MY_919" to (919.0 to 924.0),
            "SG_923" to (917.0 to 925.0), "PH_433" to (433.0 to 434.7), "PH_868" to (868.0 to 869.4), "PH_915" to (915.0 to 918.0),
            "ANZ_433" to (433.05 to 434.79), "KZ_433" to (433.075 to 434.775), "KZ_863" to (863.0 to 868.0), "NP_865" to (865.0 to 868.0),
            "BR_902" to (902.0 to 907.5),
        )

        private val WIDTHS_KHZ = mapOf(
            "LONG_FAST" to 250, "LONG_SLOW" to 125, "LONG_MODERATE" to 125, "LONG_TURBO" to 500, "MEDIUM_SLOW" to 250,
            "MEDIUM_FAST" to 250, "SHORT_SLOW" to 250, "SHORT_FAST" to 250, "SHORT_TURBO" to 500,
        )

        /** Null without a region, or when this app does not know its band or the preset: then no frequency is claimed. */
        fun of(config: MeshConfig): MeshSlots? {
            val (start, end) = BANDS_MHZ[config.region] ?: return null
            val set = WIDTHS_KHZ[config.preset] ?: return null
            // A band exactly as wide as the preset fits (EU_868 and Long Fast): allow for rounding.
            val fits = end - start >= set / 1000.0 - ROUNDING
            val preset = if (fits) config.preset else FALLBACK
            val width = WIDTHS_KHZ.getValue(preset) / 1000.0
            val count = floor((end - start) / width + ROUNDING).toInt().coerceAtLeast(1)
            fun slotOf(name: String) = (djb2(name) % count).toInt() + 1
            val usual = MeshNames.channelForPreset(preset)
            return MeshSlots(
                start, width, count,
                automatic = slotOf(config.channels.firstOrNull()?.name?.ifEmpty { null } ?: usual), usual = slotOf(usual),
                // A number past the last slot wraps round, as on the Edge.
                chosen = config.slot.takeIf { it > 0 }?.let { (it - 1) % count + 1 },
                preset = preset,
            )
        }

        private const val ROUNDING = 1e-6

        private fun djb2(s: String): Long = s.encodeToByteArray().fold(5381L) { h, b -> (h * 33 + (b.toInt() and 0xFF)) and 0xFFFFFFFFL }
    }
}
