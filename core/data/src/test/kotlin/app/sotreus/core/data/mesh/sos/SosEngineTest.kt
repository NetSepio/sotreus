package app.sotreus.core.data.mesh.sos

import app.sotreus.core.data.mesh.MeshRows
import app.sotreus.edge.fake.FakeEdge
import app.sotreus.edge.link.NdjsonEdgeLink
import app.sotreus.edge.link.config
import app.sotreus.edge.link.meshSend
import app.sotreus.edge.link.meshStatus
import app.sotreus.edge.link.setMode
import app.sotreus.edge.protocol.EdgeEvent
import app.sotreus.edge.protocol.EdgeMode
import app.sotreus.edge.protocol.int
import app.sotreus.edge.protocol.mesh.MeshConfig
import app.sotreus.edge.protocol.mesh.MeshDelivery
import app.sotreus.edge.protocol.mesh.MeshNodeId
import app.sotreus.edge.protocol.mesh.MeshStatus
import app.sotreus.edge.protocol.mesh.MeshText
import app.sotreus.edge.protocol.mesh.SosText
import app.sotreus.edge.protocol.obj
import app.sotreus.edge.protocol.str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The SOS against the fake Edge, over the real link and protocol calls (HANDOFF_V3_MESH.md §6). */
@OptIn(ExperimentalCoroutinesApi::class)
class SosEngineTest {
    // ---- What the phone sends --------------------------------------------------------------------

    @Test fun theCountdownRunsBeforeAnythingIsSent() = sos {
        engine.start(setup())
        assertEquals(SosState.Countdown(5, false, listOf("Base Camp", "Team")), engine.state.value)
        advanceTimeBy(4_900)
        assertEquals(1, (engine.state.value as SosState.Countdown).secondsLeft)
        assertTrue(edge.mesh.sends.isEmpty())
        pass(200)
        assertEquals(listOf(MeshNodeId.format(BASE), "broadcast"), edge.mesh.sends.map { it.str("to") })
        assertEquals("Team's slot", 1, edge.mesh.sends[1].int("channel"))
        val text = edge.mesh.sends[0].str("text")!!
        assertEquals("SOS Broken ankle 12.97160,77.59460 (within 8 m, now)", text)
        assertTrue(MeshText.fits(text))
        assertEquals(1, run().rounds)
        assertEquals(text, run().text)
    }

    @Test fun cancelInTheCountdownSendsNothing() = sos {
        engine.start(setup())
        advanceTimeBy(4_999)
        engine.cancel()
        pass(60_000)
        assertEquals(SosState.Idle, engine.state.value)
        assertTrue(edge.mesh.sends.isEmpty())
    }

    @Test fun aTestRunsTheSameCountdownAndSendsNothing() = sos {
        engine.start(setup(), test = true)
        assertTrue((engine.state.value as SosState.Countdown).test)
        pass(5_100)
        val done = engine.state.value as SosState.Tested
        assertEquals("SOS Broken ankle 12.97160,77.59460 (within 8 m, now)", done.text)
        assertNull(done.block)
        pass(20 * 60_000)
        assertTrue(edge.mesh.sends.isEmpty())
        // Works without an Edge too, and says what would have stopped a real one.
        engine.cancel()
        radio.disconnect()
        engine.start(setup(), test = true)
        pass(5_100)
        assertEquals(SosBlock.NO_EDGE, (engine.state.value as SosState.Tested).block)
    }

    @Test fun aRealSosTakesOverFromATest() = sos {
        engine.start(setup(), test = true)
        pass(3_000)
        engine.start(setup())
        assertEquals(SosState.Countdown(5, false, listOf("Base Camp", "Team")), engine.state.value)
        pass(2_500)
        assertTrue("the test's end does not cut it short", engine.state.value is SosState.Countdown && edge.mesh.sends.isEmpty())
        pass(2_600)
        assertEquals(2, edge.mesh.sends.size)
        // While one is on, another hold changes nothing.
        engine.start(setup())
        pass(10_000)
        assertEquals(2, edge.mesh.sends.size)
    }

    @Test fun withoutALocationItGoesAndCoordinatesFollow() = sos {
        radio.place = null
        send()
        assertEquals("SOS Broken ankle No location", edge.mesh.sends[0].str("text"))
        assertTrue(run().wantsPlace)
        deliverAll()
        pass(60_000)
        assertEquals("nothing new to say yet", 2, edge.mesh.sends.size)
        radio.place = PLACE
        pass(35_000)
        assertEquals(4, edge.mesh.sends.size)
        assertTrue(edge.mesh.sends[2].str("text")!!.contains("12.97160,77.59460"))
        assertFalse(run().wantsPlace)
    }

    @Test fun aChannelThatMovedIsFollowedAndAReplacedOneIsNeverSentTo() = sos {
        val channels = edge.mesh.config["channels"] as JsonArray
        val other = FakeEdge.obj("name" to "Strangers", "psk" to "default", "position_precision" to 0)
        edge.mesh.mergeConfig(FakeEdge.obj("channels" to JsonArray(listOf(channels[0], other, channels[1]))))
        send(setup(TEAM_TARGET))
        assertEquals(2, edge.mesh.sends.single().int("channel"))

        engine.close()
        edge.mesh.sends.clear()
        edge.mesh.mergeConfig(FakeEdge.obj("channels" to JsonArray(listOf(channels[0], other))))
        send(setup(TEAM_TARGET))
        assertEquals(SosState.Blocked(SosBlock.CHANNELS), engine.state.value)
        assertTrue(edge.mesh.sends.isEmpty())
        // With a node chosen too, the SOS goes to it and the channel says why it did not.
        send(setup())
        assertEquals(SosFailure.CHANNEL_CHANGED, run().recipients[1].failure)
        assertEquals(1, edge.mesh.sends.size)
    }

    // ---- How far it got --------------------------------------------------------------------------

    @Test fun onlyANodeIsEverDelivered() = sos {
        send()
        assertEquals(listOf(SosProgress.SENDING, SosProgress.SENDING), progress())
        val (node, channel) = run().recipients.map { it.packets.single() }
        deliver(node, "sent")
        deliver(channel, "sent")
        assertEquals("a node is not confirmed yet", listOf(SosProgress.SENDING, SosProgress.SENT), progress())
        deliver(node, "delivered")
        deliver(channel, "delivered")
        assertEquals("a channel never says delivered", listOf(SosProgress.DELIVERED, SosProgress.SENT), progress())
    }

    @Test fun aNodeThatNeverConfirmsFailsAndALateConfirmationWins() = sos {
        send()
        val node = run().recipients[0].packets.single()
        deliver(node, "no_ack")
        assertEquals(SosProgress.FAILED to SosFailure.NO_REPLY, run().recipients[0].let { it.progress to it.failure })
        deliver(node, "delivered")
        assertEquals(SosProgress.DELIVERED, progress()[0])
    }

    // ---- Repeats --------------------------------------------------------------------------------

    @Test fun repeatsSlowDownUntilSomeoneReplies() = sos {
        send(setup(BASE_TARGET))
        fun times() = edge.mesh.sends.size
        listOf(2 to 2, 3 to 3, 5 to 4, 10 to 5, 10 to 6).forEach { (minutes, total) ->
            deliverAll()
            pass(minutes * 60_000L - 20_000)
            assertEquals("just before $minutes min", total - 1, times())
            pass(20_000)
            assertEquals("after $minutes min", total, times())
        }
        edge.mesh.receive(BASE, "On my way", to = edge.mesh.nodeNum)
        runCurrent()
        assertEquals("On my way", run().reply?.text)
        assertEquals("BASE", run().reply?.name)
        assertFalse(run().repeating)
        pass(60 * 60_000L)
        assertEquals(6, times())
    }

    @Test fun repeatsWaitWhileTheAirtimeLimitAsks() = sos {
        edge.mesh.dutyCyclePct = 10
        edge.mesh.airUtilTxPct = 6.0
        send()
        assertEquals("the first one is not held", 2, edge.mesh.sends.size)
        deliverAll()
        pass(10 * 60_000L)
        assertEquals(2, edge.mesh.sends.size)
        assertEquals(SosHold.AIRTIME, run().hold)
        edge.mesh.airUtilTxPct = 2.0
        pass(61_000)
        assertEquals(4, edge.mesh.sends.size)
        assertNull(run().hold)
    }

    @Test fun nothingPilesUpBehindAMessageTheEdgeHasNotSentYet() = sos {
        send()
        deliver(run().recipients[0].packets.single(), "sent")
        pass(2 * 60_000L + 10_000)
        assertEquals("only the node again", listOf(MeshNodeId.format(BASE), "broadcast", MeshNodeId.format(BASE)), edge.mesh.sends.map { it.str("to") })
    }

    @Test fun stopAndSendAgain() = sos {
        send(setup(BASE_TARGET))
        deliverAll()
        engine.stopRepeating()
        pass(30 * 60_000L)
        assertEquals(1, edge.mesh.sends.size)
        engine.sendAgain()
        pass(1_000)
        assertEquals(2, edge.mesh.sends.size)
        assertTrue(run().repeating)
        // Pressed twice in a row: the second one keeps its distance.
        deliverAll()
        engine.sendAgain()
        pass(20_000)
        assertEquals(2, edge.mesh.sends.size)
        pass(15_000)
        assertEquals(3, edge.mesh.sends.size)
    }

    @Test fun aLostEdgeIsSaidAndTheRepeatGoesWhenItIsBack() = sos {
        send()
        deliverAll()
        radio.disconnect()
        pass(5 * 60_000L)
        assertEquals(SosHold.EDGE_AWAY, run().hold)
        assertEquals(2, edge.mesh.sends.size)
        radio.connect()
        pass(1_000)
        assertEquals(4, edge.mesh.sends.size)
        assertNull(run().hold)
    }

    // ---- Ending ---------------------------------------------------------------------------------

    @Test fun imSafeGoesToEveryoneAndStopsTheRepeats() = sos {
        send()
        deliverAll()
        engine.safe()
        pass(1_000)
        assertEquals(listOf(SosText.SAFE, SosText.SAFE), edge.mesh.sends.drop(2).map { it.str("text") })
        assertTrue(run().ended)
        deliver(run().safe!![0].packets.single(), "delivered")
        assertEquals(SosProgress.DELIVERED, run().safe!![0].progress)
        pass(60 * 60_000L)
        assertEquals(4, edge.mesh.sends.size)
        engine.close()
        assertEquals(SosState.Idle, engine.state.value)
        runCurrent()
        assertNull(store.saved)
    }

    @Test fun imSafeWaitsForTheEdge() = sos {
        send(setup(BASE_TARGET))
        radio.disconnect()
        engine.safe()
        pass(60 * 60_000L)
        assertEquals(1, edge.mesh.sends.size)
        assertEquals(SosProgress.SENDING, run().safe!!.single().progress)
        radio.connect()
        pass(1_000)
        assertEquals(SosText.SAFE, edge.mesh.sends.last().str("text"))
    }

    // ---- When it cannot be sent -----------------------------------------------------------------

    @Test fun withoutAnEdgeItSaysSoAtOnce() = sos {
        radio.disconnect()
        engine.start(setup())
        assertEquals("no countdown first", SosState.Blocked(SosBlock.NO_EDGE), engine.state.value)
        // The Edge coming back clears it, and sends nothing by itself.
        radio.connect()
        pass(60_000)
        assertEquals(SosState.Idle, engine.state.value)
        assertTrue(edge.mesh.sends.isEmpty())
    }

    @Test fun anEdgeLostInTheCountdownIsSaid() = sos {
        engine.start(setup())
        pass(2_000)
        radio.disconnect()
        pass(4_000)
        assertEquals(SosState.Blocked(SosBlock.NO_EDGE), engine.state.value)
    }

    @Test fun inAwarenessModeItSwitchesFirstAndSendsAfterTheRestart() = sos(mode = "awareness") {
        engine.start(setup())
        assertEquals(SosState.Blocked(SosBlock.EDGE_MODE), engine.state.value)
        pass(60_000)
        assertEquals("nothing switches by itself", "awareness", edge.mode)

        engine.switchAndSend(setup())
        pass(2_500)
        assertEquals("mesh", edge.mode)
        radio.disconnect()
        pass(15_000)
        assertEquals(SosState.Switching, engine.state.value)
        assertTrue(edge.mesh.sends.isEmpty())
        radio.connect()
        pass(1_000)
        assertEquals(2, edge.mesh.sends.size)
        assertEquals(1, run().rounds)
    }

    @Test fun cancelWhileTheEdgeRestarts() = sos(mode = "awareness") {
        engine.start(setup())
        engine.switchAndSend(setup())
        pass(2_500)
        radio.disconnect()
        pass(5_000)
        engine.cancel()
        radio.connect()
        pass(120_000)
        assertEquals(SosState.Idle, engine.state.value)
        assertTrue(edge.mesh.sends.isEmpty())
    }

    @Test fun anEdgeThatDoesNotComeBackIsSaid() = sos(mode = "awareness") {
        engine.start(setup())
        engine.switchAndSend(setup())
        pass(2_500)
        radio.disconnect()
        pass(100_000)
        assertEquals(SosState.Blocked(SosBlock.NO_EDGE), engine.state.value)
    }

    @Test fun aMeshThatIsNotReadyAnswersInTheEdgesOwnWords() = sos {
        edge.mesh.mergeConfig(FakeEdge.obj("region" to "UNSET"))
        send()
        assertEquals(SosState.Blocked(SosBlock.MESH, "mesh is not running or the LoRa region is not set"), engine.state.value)
    }

    // ---- Kept across restarts of the app ----------------------------------------------------------

    @Test fun anSosOutlivesTheApp() = sos {
        send(setup(BASE_TARGET))
        deliverAll()
        val kept = store.saved!!
        assertEquals("survives storage", kept, Json.decodeFromString<SosRun>(Json.encodeToString(SosRun.serializer(), kept)))
        engine.close()
        runCurrent()

        store.saved = kept
        val next = SosEngine(radio, store, backgroundScope) { currentTime }
        backgroundScope.launch { next.restore() }
        pass(2 * 60_000L + 10_000)
        assertEquals(2, edge.mesh.sends.size)

        next.close()
        runCurrent()
        store.saved = kept.copy(lastSentMs = currentTime - 13 * 60 * 60_000L)
        val late = SosEngine(radio, store, backgroundScope) { currentTime }
        backgroundScope.launch { late.restore() }
        pass(60 * 60_000L)
        assertEquals("an old one is shown, not sent again", 2, edge.mesh.sends.size)
        assertFalse((late.state.value as SosState.Active).run.repeating)
    }

    @Test fun eraseRemovesTheSetupAndTheSos() = sos {
        store.setup.value = setup()
        send()
        backgroundScope.launch { engine.erase() }
        pass(10 * 60_000L)
        assertEquals(SosState.Idle, engine.state.value)
        assertEquals(SosSetup(), store.setup.value)
        assertNull(store.saved)
        assertEquals(2, edge.mesh.sends.size)
    }

    // ---- What counts as an answer -----------------------------------------------------------------

    @Test fun onlyAnAnswerStopsTheRepeats() {
        val public = SosTarget("ch:0", "LongFast", "t0", isPublic = true)
        fun run(vararg t: Pair<SosTarget, Int?>) = SosRun("e1", 1_000_000, "", t.map { (x, slot) -> SosRecipient(x).sent(70, slot) })
        fun heard(conv: String, text: String = "ok", replyId: Long? = null, reaction: Boolean = false, atMs: Long = 1_060_000) = SosHeard(conv, 9, text, atMs, replyId, reaction)
        val node = run(BASE_TARGET to null)
        assertTrue(SosReplies.isReply(heard("dm:$BASE"), node))
        assertFalse("another node's message", SosReplies.isReply(heard("dm:9"), node))
        assertFalse("sent before it", SosReplies.isReply(heard("dm:$BASE", atMs = 500_000), node))
        assertFalse("an SOS of their own", SosReplies.isReply(heard("dm:$BASE", "SOS No location"), node))
        val team = run(TEAM_TARGET to 1)
        assertTrue(SosReplies.isReply(heard("ch:1"), team))
        assertFalse("another channel", SosReplies.isReply(heard("ch:0"), team))
        assertTrue("anyone on it may write directly", SosReplies.isReply(heard("dm:9"), team))
        val everyone = run(public to 0)
        assertFalse("other talk on a public channel", SosReplies.isReply(heard("ch:0"), everyone))
        assertTrue(SosReplies.isReply(heard("ch:0", replyId = 70), everyone))
        assertTrue("a reaction to it", SosReplies.isReply(heard("ch:0", "👍", replyId = 70, reaction = true), everyone))
        assertFalse("a reaction to something else", SosReplies.isReply(heard("ch:1", "👍", replyId = 5, reaction = true), team))
    }

    // ---- Fixture --------------------------------------------------------------------------------

    private class Fixture(val test: TestScope, val edge: FakeEdge, val radio: FakeRadio, val store: FakeStore, val engine: SosEngine) {
        val backgroundScope: CoroutineScope get() = test.backgroundScope
        val currentTime: Long get() = test.currentTime
        fun runCurrent() = test.runCurrent()
        fun advanceTimeBy(ms: Long) = test.advanceTimeBy(ms)
        fun pass(ms: Long) { test.advanceTimeBy(ms); test.runCurrent() }
        fun run() = (engine.state.value as SosState.Active).run
        fun progress() = run().recipients.map { it.progress }
        fun setup(vararg targets: SosTarget = arrayOf(BASE_TARGET, TEAM_TARGET)) = SosSetup(targets.toList(), "Broken ankle")
        fun send(setup: SosSetup = setup()) { engine.start(setup); pass(5_100) }
        fun deliver(packet: Long, status: String) { edge.mesh.deliver(packet, status); runCurrent() }
        fun deliverAll() = run().packets.forEach { deliver(it, "sent") }
    }

    private fun sos(mode: String = "mesh", block: suspend Fixture.() -> Unit) = runTest {
        val edge = FakeEdge(phoneNowMs = { currentTime }).also { it.mode = mode }
        edge.mesh.nodes[BASE] = FakeEdge.obj("num" to BASE, "short_name" to "BASE", "has_public_key" to true)
        val radio = FakeRadio(edge, backgroundScope)
        val store = FakeStore()
        val engine = SosEngine(radio, store, backgroundScope) { currentTime }
        backgroundScope.launch { engine.restore() }
        runCurrent()
        Fixture(this, edge, radio, store, engine).block()
    }

    private class FakeStore : SosStore {
        override val setup = MutableStateFlow(SosSetup())
        var saved: SosRun? = null
        override suspend fun saveSetup(setup: SosSetup?) { this.setup.value = setup ?: SosSetup() }
        override suspend fun run() = saved
        override suspend fun saveRun(run: SosRun?) { saved = run }
    }

    /** The phone's side of the link, as [MeshSosRadio] does it, with lists in place of the database. */
    private class FakeRadio(private val edge: FakeEdge, scope: CoroutineScope) : SosRadio {
        private val l = NdjsonEdgeLink(edge, scope)
        private val delivery = MutableStateFlow<Map<Long, MeshDelivery>>(emptyMap())
        private val heard = MutableStateFlow<List<SosHeard>>(emptyList())
        var place: SosText.Place? = PLACE
        override val link = MutableStateFlow(SosLink("e1", true, edge.mode == "mesh"))

        init {
            scope.launch {
                l.events.collect { ev ->
                    when (ev) {
                        is EdgeEvent.MeshTx -> delivery.update { m -> m + (ev.packetId to (m[ev.packetId]?.advance(ev.delivery) ?: ev.delivery)) }
                        is EdgeEvent.MeshRx -> ev.message.let { m ->
                            heard.update { it + SosHeard(MeshRows.conversation(m.from, m.to, m.channel, m.outgoing), m.from, m.text, edge.nowForTest(), m.replyId, m.reaction) }
                        }
                        else -> Unit
                    }
                }
            }
        }

        private fun FakeEdge.nowForTest() = uptimeMs() + bootAtMs
        fun disconnect() { edge.drop(); link.update { it.copy(connected = false) } }
        fun connect() { edge.reconnect(); link.update { it.copy(connected = true, meshMode = edge.mode == "mesh") } }

        private suspend fun <T> onLink(block: suspend (NdjsonEdgeLink) -> T): Result<T> = runCatching { check(link.value.connected) { "Connect to your Edge to send" }; block(l) }

        override suspend fun switchToMesh() = onLink { it.setMode(EdgeMode.MESH); link.update { s -> s.copy(meshMode = true) } }
        override suspend fun status(): MeshStatus? = onLink { it.meshStatus() }.getOrNull()
        override suspend fun config(): MeshConfig? = onLink { MeshConfig.parse(it.config().raw.obj("mesh")) }.getOrNull()
        override suspend fun send(conversation: String, text: String) = onLink {
            it.meshSend(text, MeshRows.peerOf(conversation) ?: MeshNodeId.BROADCAST, MeshRows.channelOf(conversation) ?: 0)
        }
        override fun deliveries(deviceId: String, packets: List<Long>): Flow<Map<Long, MeshDelivery>> = delivery.map { m -> packets.associateWith { m[it] ?: MeshDelivery.QUEUED } }
        override suspend fun lastRow() = heard.value.size.toLong()
        override fun received(deviceId: String, afterRow: Long) = heard.map { it.drop(afterRow.toInt()) }
        override suspend fun nodeName(deviceId: String, num: Long) = edge.mesh.nodes[num]?.str("short_name")
        override suspend fun place(timeoutMs: Long) = place
    }

    private companion object {
        const val BASE = 0xA1B2C3D4L
        val PLACE = SosText.Place(12.9716, 77.5946, 8f, 0)
        val BASE_TARGET = SosTarget("dm:$BASE", "Base Camp")
        val TEAM_TARGET = SosTarget("ch:1", "Team", MeshConfig.parse(FakeEdge().mesh.config)!!.let { it.channels[1].tag(it.preset, 1) })
    }
}
