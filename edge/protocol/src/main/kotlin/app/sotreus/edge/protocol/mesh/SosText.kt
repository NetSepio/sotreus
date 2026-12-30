package app.sotreus.edge.protocol.mesh

import java.util.Locale

/**
 * The text of an SOS (HANDOFF_V3_MESH.md §6). It goes out as an ordinary mesh message, so any
 * Meshtastic node can read it: plain ASCII around the owner's note, coordinates that map apps accept,
 * and how old the fix is. Always within [MeshText.MAX_BYTES]; a long note is cut before the place is.
 */
object SosText {
    /** Where the phone was, and how long before sending. */
    data class Place(val lat: Double, val lon: Double, val accuracyM: Float?, val ageMs: Long)

    /** The longest note: what always leaves room for the longest place. */
    const val NOTE_MAX_BYTES = 120

    /** Ends an SOS. Does not start with SOS, so it raises no new alert. */
    const val SAFE = "I'm safe. SOS ended."

    private const val HEAD = "SOS"
    const val NO_PLACE = "No location"

    fun build(note: String, place: Place?): String {
        val tail = place?.let(::place) ?: NO_PLACE
        val room = MeshText.MAX_BYTES - MeshText.bytes("$HEAD  $tail")
        val clean = MeshText.clip(note.trim().replace(WHITESPACE, " "), minOf(room, NOTE_MAX_BYTES)).trim()
        return listOf(HEAD, clean, tail).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun place(p: Place): String {
        val at = "%.5f,%.5f".format(Locale.ROOT, p.lat, p.lon)
        val within = p.accuracyM?.takeIf { it > 0 }?.let { "within %.0f m, ".format(Locale.ROOT, it.coerceIn(1f, 99_999f)) }.orEmpty()
        return "$at ($within${age(p.ageMs)})"
    }

    private fun age(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        return when {
            s < 10 -> "now"
            s < 60 -> "$s s ago"
            s < 3_600 -> "${s / 60} min ago"
            s < 86_400 -> "${s / 3_600} h ago"
            else -> "${s / 86_400} days ago"
        }
    }

    /**
     * A received text that is an SOS: the word SOS, in capitals, first. "sos" in lower case is an
     * everyday word in some languages, so it does not count.
     */
    fun isSos(text: String): Boolean = SOS_FIRST.containsMatchIn(text)

    private val WHITESPACE = Regex("\\s+")
    private val SOS_FIRST = Regex("^\\s*SOS(?![\\p{L}\\p{N}])")
}

/** When an SOS may repeat (HANDOFF_V3_MESH.md §6): a limited rate, inside the region's airtime rules. */
object SosAirtime {
    private const val MINUTE_MS = 60_000L

    /** The wait after the 1st, 2nd and 3rd time; then [LATER_MS]. */
    private val FIRST_WAITS_MS = listOf(2 * MINUTE_MS, 3 * MINUTE_MS, 5 * MINUTE_MS)
    const val LATER_MS = 10 * MINUTE_MS

    /** How often a held repeat checks the airtime again. */
    const val RECHECK_MS = MINUTE_MS

    private const val BUSY_CHANNEL_PCT = 25.0
    private const val UNLIMITED_DUTY_PCT = 100.0

    fun waitAfter(round: Int): Long = FIRST_WAITS_MS.getOrElse(round - 1) { LATER_MS }

    /**
     * Whether a repeat may go out now: Meshtastic's own rule for periodic sends (channel use at most
     * 25 %, own airtime at most half the region's hourly limit). The first SOS is never held here; the
     * Edge enforces the limit itself, and would queue repeats over it.
     */
    fun mayRepeat(status: MeshStatus): Boolean {
        if (status.politeHold || (status.channelUtilPct ?: 0.0) > BUSY_CHANNEL_PCT) return false
        val duty = status.dutyCyclePct?.takeIf { it < UNLIMITED_DUTY_PCT } ?: return true
        return (status.airUtilTxPct ?: 0.0) <= duty / 2
    }
}
