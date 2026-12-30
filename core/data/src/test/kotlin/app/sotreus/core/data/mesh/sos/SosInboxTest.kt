package app.sotreus.core.data.mesh.sos

import app.sotreus.core.database.entity.MeshMessageEntity
import app.sotreus.edge.protocol.mesh.SosText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SosInboxTest {
    private val now = 1_762_400_000_000L

    private fun msg(id: Long, text: String, atMs: Long = now, outgoing: Boolean = false, reaction: Boolean = false, timed: Boolean = true, seq: Long? = null) =
        MeshMessageEntity("e1", 7, id, 1, 0, "dm:7", text, outgoing, atMs, timed, reaction = reaction, seq = seq)

    private fun SosInbox.sos(vararg rows: MeshMessageEntity) = take(rows.toList(), now).filterIsInstance<SosInbox.Alert.Sos>()

    @Test fun eachSosAlertsOnceAndARepeatAlertsAgain() {
        val inbox = SosInbox()
        val first = msg(1, "SOS No location")
        assertEquals(1, inbox.sos(first).size)
        // The table is read again when anything changes, and the record of the same message follows its event.
        assertEquals(0, inbox.sos(first.copy(seq = 40, timeFromEdge = true)).size)
        assertEquals(listOf(2L), inbox.sos(first, msg(2, "SOS No location")).map { it.message.packetId })
    }

    @Test fun ordinaryTextsReactionsAndOldOnesDoNotAlert() {
        val inbox = SosInbox()
        assertEquals(0, inbox.sos(msg(1, "sos un genio"), msg(2, "No SOS"), msg(3, "SOS", reaction = true), msg(4, "SOS", outgoing = true)).size)
        assertEquals("read long after it was sent", 0, inbox.sos(msg(5, "SOS", atMs = now - 25 * 60 * 60_000L)).size)
        assertEquals("an hour late still matters", 1, inbox.sos(msg(6, "SOS", atMs = now - 60 * 60_000L)).size)
    }

    @Test fun aRecordWithoutAClockSaysItsTimeIsNotKnown() {
        assertTrue(SosInbox().sos(msg(1, "SOS", timed = false, seq = 12)).single().untimed)
        assertFalse("an event is dated from its age", SosInbox().sos(msg(1, "SOS", timed = false)).single().untimed)
    }

    @Test fun safeEndsIt() {
        assertEquals(listOf(9L), SosInbox().take(listOf(msg(9, SosText.SAFE)), now).filterIsInstance<SosInbox.Alert.Ended>().map { it.message.packetId })
    }
}
