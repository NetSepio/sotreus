package app.sotreus.core.data.mesh.sos

import app.sotreus.core.data.mesh.MeshRows
import app.sotreus.edge.protocol.mesh.MeshDelivery
import app.sotreus.edge.protocol.mesh.SosText
import kotlinx.serialization.Serializable

// The SOS (HANDOFF_V3_MESH.md §6). Kept only on this phone, and covered by erase.

/**
 * Who receives an SOS: a node (`dm:<number>`) or a channel (`ch:<index>`). A channel is held by its
 * [channelTag] (name and key, hashed): its slot can come to hold another channel, and the SOS must
 * not follow the slot there.
 */
@Serializable
data class SosTarget(val conversation: String, val name: String, val channelTag: String? = null, val isPublic: Boolean = false) {
    val isChannel: Boolean get() = channelTag != null

    /** The same recipient, wherever a channel now sits. */
    val key: String get() = channelTag ?: conversation
}

/** The owner's choices, made before they are needed. */
@Serializable
data class SosSetup(val targets: List<SosTarget> = emptyList(), val note: String = "") {
    companion object {
        /** Each recipient is a message of its own on a slow radio. */
        const val MAX_TARGETS = 5
    }
}

/** How far a message got. A channel stops at [SENT]: nobody confirms a channel message. */
@Serializable
enum class SosProgress { SENDING, SENT, DELIVERED, FAILED }

@Serializable
enum class SosFailure {
    /** The node never confirmed it. */
    NO_REPLY,
    /** The channel chosen in setup is no longer on the Edge. */
    CHANNEL_CHANGED,
    /** The Edge refused or lost it; [SosRecipient.error] has its words when it gave any. */
    EDGE,
}

@Serializable
data class SosRecipient(
    val target: SosTarget,
    val progress: SosProgress = SosProgress.SENDING,
    val failure: SosFailure? = null,
    val error: String? = null,
    /** Packet ids sent so far, newest last. */
    val packets: List<Long> = emptyList(),
    /** The newest one still waits in the Edge's queue: another would only queue behind it. */
    val queued: Boolean = false,
    /** The newest attempt never became a packet, so no report about an older one replaces its reason. */
    val refused: Boolean = false,
    /** The slot the channel was in when it was last sent to. */
    val channel: Int? = null,
) {
    fun sent(packet: Long, channel: Int?): SosRecipient = copy(
        packets = (packets + packet).takeLast(MAX_PACKETS), queued = true, refused = false, channel = channel, failure = null, error = null,
        progress = if (progress == SosProgress.DELIVERED || progress == SosProgress.SENT) progress else SosProgress.SENDING,
    )

    fun refused(why: SosFailure, error: String? = null): SosRecipient = failed(why).copy(refused = true, error = error)

    private fun failed(why: SosFailure): SosRecipient =
        if (progress == SosProgress.DELIVERED) this else copy(progress = SosProgress.FAILED, failure = why)

    /** Applies what the Edge reported. Once confirmed, a message stays confirmed. */
    fun with(delivery: Map<Long, MeshDelivery>): SosRecipient {
        val last = packets.lastOrNull()?.let(delivery::get)
        val waiting = packets.isNotEmpty() && (last == null || last == MeshDelivery.QUEUED)
        val next = copy(queued = waiting)
        if (target.isChannel) {
            val out = packets.any { delivery[it].let { d -> d != null && d != MeshDelivery.QUEUED && d != MeshDelivery.FAILED } }
            return when {
                refused -> next
                out -> next.copy(progress = SosProgress.SENT, failure = null)
                last == MeshDelivery.FAILED -> next.failed(SosFailure.EDGE)
                else -> next.copy(progress = SosProgress.SENDING, failure = null)
            }
        }
        return when {
            packets.any { delivery[it] == MeshDelivery.DELIVERED } -> next.copy(progress = SosProgress.DELIVERED, failure = null, error = null)
            progress == SosProgress.DELIVERED || refused -> next
            last == MeshDelivery.NO_ACK || last == MeshDelivery.NO_RELAY_HEARD -> next.failed(SosFailure.NO_REPLY)
            last == MeshDelivery.FAILED -> next.failed(SosFailure.EDGE)
            else -> next.copy(progress = SosProgress.SENDING, failure = null)
        }
    }

    private companion object { const val MAX_PACKETS = 20 }
}

@Serializable
data class SosReply(val from: Long, val name: String?, val text: String, val atMs: Long)

/** Why a repeat waits. */
@Serializable
enum class SosHold { EDGE_AWAY, EDGE_MODE, AIRTIME }

/** One SOS from the first send until the owner closes it. */
@Serializable
data class SosRun(
    val deviceId: String,
    val startedMs: Long,
    val note: String,
    val recipients: List<SosRecipient>,
    val text: String = "",
    /** The fix's age when it was sent; null when it went out without coordinates. */
    val placeAgeMs: Long? = null,
    val rounds: Int = 0,
    val lastSentMs: Long = 0,
    val repeating: Boolean = true,
    val nextAtMs: Long = 0,
    val hold: SosHold? = null,
    /** Replies are messages stored after this row. */
    val afterRow: Long = 0,
    val reply: SosReply? = null,
    /** Set once the owner said "I'm safe": how that message is getting on. */
    val safe: List<SosRecipient>? = null,
) {
    val ended: Boolean get() = safe != null
    val packets: List<Long> get() = (recipients + safe.orEmpty()).flatMap { it.packets }.distinct()

    /** Sent without a usable place: coordinates follow as soon as there is a fix. */
    val wantsPlace: Boolean get() = placeAgeMs == null || placeAgeMs > OLD_FIX_MS

    fun with(delivery: Map<Long, MeshDelivery>): SosRun =
        copy(recipients = recipients.map { it.with(delivery) }, safe = safe?.map { it.with(delivery) })

    companion object { const val OLD_FIX_MS = 2 * 60_000L }
}

/** Why an SOS cannot go out now. */
enum class SosBlock {
    NO_EDGE,
    /** The Edge is in Awareness mode, which cannot send on the mesh. */
    EDGE_MODE,
    /** The Edge refused, e.g. no region set: its own words are shown. */
    MESH,
    /** None of the chosen channels is on the Edge any more. */
    CHANNELS,
}

sealed interface SosState {
    /** A new SOS can start from here: nothing real is counting down, on its way or on. */
    val free: Boolean get() = this is Idle || this is Blocked || this is Tested || (this is Countdown && test)

    data object Idle : SosState
    data class Countdown(val secondsLeft: Int, val test: Boolean, val names: List<String>) : SosState
    /** The countdown is over; the first message is on its way to the Edge. Too late to cancel. */
    data object Sending : SosState
    data class Blocked(val why: SosBlock, val error: String? = null) : SosState
    /** The Edge restarts into Mesh mode; the SOS goes out once it is back. */
    data object Switching : SosState
    /** A test ended: what would have been sent, and what would have stopped it. Nothing was sent. */
    data class Tested(val text: String, val names: List<String>, val block: SosBlock?) : SosState
    data class Active(val run: SosRun) : SosState
}

/** A message received during an SOS, as [SosReplies] needs it. */
data class SosHeard(val conversation: String, val from: Long, val text: String, val atMs: Long, val replyId: Long?, val reaction: Boolean)

/** Which received messages answer an SOS, so its repeats can stop. */
object SosReplies {
    /** The Edge's clock and this phone's may differ a little. */
    private const val CLOCK_SLACK_MS = 2 * 60_000L

    /**
     * A reply or reaction to one of its messages; a direct message from a node that got it, or from
     * anyone when it went to a channel; or a message on a private channel it went to. Other talk on a
     * public channel is not an answer, and neither is someone else's SOS.
     */
    fun isReply(m: SosHeard, run: SosRun): Boolean {
        if (m.atMs < run.startedMs - CLOCK_SLACK_MS || SosText.isSos(m.text)) return false
        if (m.replyId != null && m.replyId in run.packets) return true
        if (m.reaction) return false
        if (MeshRows.peerOf(m.conversation) != null) {
            return run.recipients.any { it.packets.isNotEmpty() && (it.target.isChannel || it.target.conversation == m.conversation) }
        }
        val channel = MeshRows.channelOf(m.conversation)
        return run.recipients.any { it.target.isChannel && !it.target.isPublic && it.channel == channel && it.packets.isNotEmpty() }
    }
}
