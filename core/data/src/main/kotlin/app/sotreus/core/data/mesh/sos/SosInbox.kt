package app.sotreus.core.data.mesh.sos

import app.sotreus.core.database.entity.MeshMessageEntity
import app.sotreus.edge.protocol.mesh.SosText

/**
 * Picks out of the received messages those that raise the SOS alert, each once. A sender who repeats
 * their SOS alerts again; the same message arriving twice (event, then record) does not. Muting a
 * conversation does not count here, and neither does having it open: an SOS always alerts.
 */
internal class SosInbox {
    sealed interface Alert {
        val message: MeshMessageEntity

        /** [untimed]: the Edge had no clock, so when it was sent is not known. */
        data class Sos(override val message: MeshMessageEntity, val untimed: Boolean) : Alert

        /** The sender ended theirs with "I'm safe". */
        data class Ended(override val message: MeshMessageEntity) : Alert
    }

    private val seen = HashSet<Pair<Long, Long>>()

    fun take(rows: List<MeshMessageEntity>, nowMs: Long): List<Alert> = rows.mapNotNull { m ->
        if (m.outgoing || m.reaction || !seen.add(m.fromNode to m.packetId)) return@mapNotNull null
        when {
            // Read from the Edge's memory long after: it stays in the conversation, without an alarm.
            nowMs - m.atMs > MAX_AGE_MS -> null
            SosText.isSos(m.text) -> Alert.Sos(m, untimed = !m.timeFromEdge && m.seq != null)
            m.text.trim() == SosText.SAFE -> Alert.Ended(m)
            else -> null
        }
    }

    companion object { const val MAX_AGE_MS = 24 * 60 * 60_000L }
}
