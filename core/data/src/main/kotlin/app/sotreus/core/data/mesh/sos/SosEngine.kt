package app.sotreus.core.data.mesh.sos

import app.sotreus.core.data.mesh.MeshRows
import app.sotreus.edge.protocol.mesh.MeshConfig
import app.sotreus.edge.protocol.mesh.MeshDelivery
import app.sotreus.edge.protocol.mesh.MeshStatus
import app.sotreus.edge.protocol.mesh.SosAirtime
import app.sotreus.edge.protocol.mesh.SosText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The Edge as an SOS sees it. */
data class SosLink(val deviceId: String? = null, val connected: Boolean = false, val meshMode: Boolean = false) {
    val ready: Boolean get() = connected && meshMode
    val block: SosBlock? get() = if (!connected) SosBlock.NO_EDGE else if (!meshMode) SosBlock.EDGE_MODE else null
}

/** What the SOS needs from the mesh, so its rules run in tests against the fake Edge. */
interface SosRadio {
    val link: StateFlow<SosLink>
    suspend fun switchToMesh(): Result<Unit>
    /** Read from the Edge now; null when it cannot be reached. */
    suspend fun status(): MeshStatus?
    suspend fun config(): MeshConfig?
    /** Sends to `dm:<node>` or `ch:<index>`; a failure carries the Edge's own error. */
    suspend fun send(conversation: String, text: String): Result<Long>
    fun deliveries(deviceId: String, packets: List<Long>): Flow<Map<Long, MeshDelivery>>
    /** The newest stored message's row. */
    suspend fun lastRow(): Long
    /** Messages received after that row, by whichever path they come. */
    fun received(deviceId: String, afterRow: Long): Flow<List<SosHeard>>
    suspend fun nodeName(deviceId: String, num: Long): String?
    /** This phone's place for the message: a new fix within [timeoutMs], else the last one with its age. */
    suspend fun place(timeoutMs: Long): SosText.Place?
}

interface SosStore {
    val setup: Flow<SosSetup>
    suspend fun saveSetup(setup: SosSetup?)
    suspend fun run(): SosRun?
    suspend fun saveRun(run: SosRun?)
}

/**
 * Sends, repeats and ends an SOS (HANDOFF_V3_MESH.md §6). One at a time. The countdown and the
 * wait for a restarting Edge can be cancelled; from the first message on, only the owner ends it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SosEngine(private val radio: SosRadio, private val store: SosStore, private val scope: CoroutineScope, private val now: () -> Long) {
    private val _state = MutableStateFlow<SosState>(SosState.Idle)
    val state: StateFlow<SosState> = _state.asStateFlow()

    /** The countdown or the wait for the Edge to restart. */
    private var starting: Job? = null
    private var worker: Job? = null
    /** Rounds never overlap, and are never cut off between sending a packet and noting its id. */
    private val sending = Mutex()
    /** The owner or a reply changed the run: look at it again now. */
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Picks up an SOS that was on when the app stopped, and keeps the running one on disk. */
    suspend fun restore() {
        store.run()?.let { saved ->
            // Long dead: show it, but do not start sending again by itself.
            val run = if (saved.repeating && now() - saved.lastSentMs > RESUME_WITHIN_MS) saved.copy(repeating = false) else saved
            synchronized(this) { if (_state.value == SosState.Idle) activate(run) }
        }
        scope.launch { state.map { (it as? SosState.Active)?.run }.distinctUntilChanged().collect { store.saveRun(it) } }
        // "Not sent: no Edge" clears itself once there is one. Sending still takes another hold.
        scope.launch {
            combine(radio.link, state) { l, s -> l.takeIf { it.connected && s == SosState.Blocked(SosBlock.NO_EDGE) } }.filterNotNull().collect { l ->
                synchronized(this@SosEngine) {
                    if (_state.value == SosState.Blocked(SosBlock.NO_EDGE)) _state.value = l.block?.let { SosState.Blocked(it) } ?: SosState.Idle
                }
            }
        }
    }

    // ---- Starting ------------------------------------------------------------------------------

    /** The hold completed. Says at once when it cannot be sent; a [test] never sends. */
    @Synchronized fun start(setup: SosSetup, test: Boolean = false) {
        if (setup.targets.isEmpty() || !_state.value.free) return
        // A real one takes over from a test that is still counting down.
        starting?.cancel()
        if (!test) radio.link.value.block?.let { _state.value = SosState.Blocked(it); return }
        val names = setup.targets.map { it.name }
        _state.value = SosState.Countdown(COUNTDOWN_S, test, names)
        starting = scope.launch {
            coroutineScope {
                val place = async { radio.place(COUNTDOWN_S * 1_000L) }
                for (left in COUNTDOWN_S - 1 downTo 0) {
                    delay(1_000)
                    if (left > 0 && !replace<SosState.Countdown>(SosState.Countdown(left, test, names))) return@coroutineScope
                }
                if (test) {
                    val text = SosText.build(setup.note, place.await())
                    replace<SosState.Countdown>(SosState.Tested(text, names, radio.link.value.block))
                } else if (replace<SosState.Countdown>(SosState.Sending)) {
                    val run = attempt(newRun(setup), place.await())
                    if (!activateIfSent(run)) replace<SosState.Sending>(blockedBy(run))
                }
            }
        }
    }

    /** From "the Edge is in Awareness mode": switches it, waits for the restart, then sends. */
    @Synchronized fun switchAndSend(setup: SosSetup) {
        if ((_state.value as? SosState.Blocked)?.why != SosBlock.EDGE_MODE || setup.targets.isEmpty()) return
        _state.value = SosState.Switching
        starting = scope.launch {
            radio.switchToMesh().onFailure {
                replace<SosState.Switching>(SosState.Blocked(radio.link.value.block ?: SosBlock.MESH, it.message))
                return@launch
            }
            var last: SosState.Blocked? = null
            withTimeoutOrNull(SWITCH_TIMEOUT_MS) {
                // The Edge reports the new mode about 2.5 s before it restarts into it.
                delay(SWITCH_SETTLE_MS)
                while (true) {
                    radio.link.first { it.ready }
                    val place = radio.place(PLACE_TIMEOUT_MS)
                    // Once a packet is out the SOS is on, even if Cancel came a moment later.
                    val sent = withContext(NonCancellable) {
                        if (_state.value != SosState.Switching) return@withContext true
                        val run = attempt(newRun(setup), place)
                        last = blockedBy(run)
                        activateIfSent(run)
                    }
                    if (sent) return@withTimeoutOrNull
                    delay(SWITCH_RETRY_MS)
                }
            }
            replace<SosState.Switching>(last ?: SosState.Blocked(radio.link.value.block ?: SosBlock.NO_EDGE))
        }
    }

    /** Before the first message: nothing was sent. Also closes a "not sent" or a finished test. */
    @Synchronized fun cancel() {
        when (_state.value) {
            is SosState.Countdown, SosState.Switching -> { _state.value = SosState.Idle; starting?.cancel() }
            is SosState.Blocked, is SosState.Tested -> _state.value = SosState.Idle
            else -> Unit
        }
    }

    /** Moves on from [T], unless this start was cancelled meanwhile: the state may then belong to a newer one. */
    private suspend inline fun <reified T : SosState> replace(next: SosState): Boolean {
        val job = currentCoroutineContext()
        return synchronized(this) { (job.isActive && _state.value is T).also { if (it) _state.value = next } }
    }

    private suspend fun newRun(setup: SosSetup) = SosRun(
        deviceId = radio.link.value.deviceId.orEmpty(), startedMs = now(), note = setup.note,
        recipients = setup.targets.map { SosRecipient(it) }, afterRow = radio.lastRow(),
    )

    private fun activateIfSent(run: SosRun): Boolean = run.packets.isNotEmpty().also { if (it) synchronized(this) { activate(run) } }

    private fun blockedBy(run: SosRun): SosState.Blocked {
        radio.link.value.block?.let { return SosState.Blocked(it) }
        val refused = run.recipients.firstOrNull { it.failure == SosFailure.EDGE }
        return if (refused != null) SosState.Blocked(SosBlock.MESH, refused.error) else SosState.Blocked(SosBlock.CHANNELS)
    }

    // ---- While it is on ------------------------------------------------------------------------

    @Synchronized fun stopRepeating() = edit { it.copy(repeating = false, hold = null) }

    /** Sends again and keeps repeating, also after a reply. */
    fun sendAgain() {
        scope.launch {
            val row = radio.lastRow()
            edit { if (it.ended) it else it.copy(repeating = true, reply = null, afterRow = row, nextAtMs = maxOf(now(), it.lastSentMs + MIN_GAP_MS)) }
        }
    }

    /** "I'm safe" to everyone an SOS went to. Waits for the Edge when it is away. */
    @Synchronized fun safe() = edit { run ->
        val list = run.safe ?: run.recipients.filter { it.packets.isNotEmpty() }.map { SosRecipient(it.target) }
        run.copy(repeating = false, hold = null, safe = list.map { if (it.progress == SosProgress.FAILED) SosRecipient(it.target) else it })
    }

    /** Ends it here without a message, or closes one that ended. */
    @Synchronized fun close() {
        if (_state.value !is SosState.Active) return
        worker?.cancel()
        _state.value = SosState.Idle
    }

    /** Erase: the setup and any SOS go. */
    suspend fun erase() {
        synchronized(this) { starting?.cancel(); worker?.cancel(); _state.value = SosState.Idle }
        store.saveSetup(null)
        store.saveRun(null)
    }

    private fun current(): SosRun? = (_state.value as? SosState.Active)?.run

    private fun edit(change: (SosRun) -> SosRun) {
        note(change)
        wake.trySend(Unit)
    }

    /** Changes what is shown without making [work] look again. */
    private fun note(change: (SosRun) -> SosRun) = synchronized(this) {
        current()?.let { _state.value = SosState.Active(change(it)) }
        Unit
    }

    private fun activate(run: SosRun) {
        _state.value = SosState.Active(run)
        worker?.cancel()
        worker = scope.launch {
            launch { watchDeliveries() }
            launch { watchReplies() }
            work()
        }
    }

    private suspend fun watchDeliveries() = state.map { s -> (s as? SosState.Active)?.run?.let { it.deviceId to it.packets } }.distinctUntilChanged()
        .flatMapLatest { it?.let { (id, packets) -> radio.deliveries(id, packets) } ?: emptyFlow() }
        .collect { delivery -> note { it.with(delivery) } }

    private suspend fun watchReplies() = state.mapNotNull { (it as? SosState.Active)?.run }.map { it.deviceId to it.afterRow }.distinctUntilChanged()
        .flatMapLatest { (id, row) -> radio.received(id, row) }
        .collect { heard ->
            val run = current() ?: return@collect
            val m = heard.lastOrNull { SosReplies.isReply(it, run) } ?: return@collect
            val reply = SosReply(m.from, radio.nodeName(run.deviceId, m.from), m.text, m.atMs)
            if (reply != run.reply) edit { it.copy(reply = reply, repeating = false, hold = null) }
        }

    private suspend fun work() {
        while (true) {
            val run = current() ?: return
            when {
                run.safe != null -> if (run.safe.any(::unsent)) sendSafe() else wake.receive()
                run.repeating -> repeatWhenDue(run)
                else -> wake.receive()
            }
        }
    }

    private suspend fun repeatWhenDue(run: SosRun) {
        val t = now()
        val due = t >= run.nextAtMs
        // Coordinates that were missing go out as soon as there is a fix, not only at the next repeat.
        val early = run.wantsPlace && t >= run.lastSentMs + MIN_GAP_MS
        if (!due && !early) {
            val next = if (run.wantsPlace) minOf(run.nextAtMs, run.lastSentMs + MIN_GAP_MS) else run.nextAtMs
            pause((next - t).coerceAtMost(SosAirtime.RECHECK_MS))
            return
        }
        val hold = hold()
        if (hold != null) {
            if (due && run.hold != hold) note { if (it.repeating) it.copy(hold = hold) else it }
            if (hold == SosHold.AIRTIME) pause(SosAirtime.RECHECK_MS)
            else if (radio.link.value.ready) pause(LINK_RETRY_MS)
            else withTimeoutOrNull(SosAirtime.RECHECK_MS) { radio.link.first { it.ready } }
            return
        }
        val place = radio.place(PLACE_TIMEOUT_MS)
        if (!due && (place == null || place.ageMs > SosRun.OLD_FIX_MS)) { pause(MIN_GAP_MS); return }
        val latest = current()?.takeIf { it.repeating } ?: return
        val sent = attempt(latest, place)
        note { cur ->
            // A reply, Stop or I'm safe may have come while it was going out: those stand.
            sent.copy(repeating = cur.repeating, reply = cur.reply, safe = cur.safe, afterRow = cur.afterRow, hold = null)
        }
    }

    private suspend fun hold(): SosHold? {
        val link = radio.link.value
        if (!link.connected) return SosHold.EDGE_AWAY
        if (!link.meshMode) return SosHold.EDGE_MODE
        val status = radio.status() ?: return SosHold.EDGE_AWAY
        return if (SosAirtime.mayRepeat(status)) null else SosHold.AIRTIME
    }

    /** Waits, or until something about the run changed. */
    private suspend fun pause(ms: Long) { withTimeoutOrNull(ms.coerceAtLeast(1)) { wake.receive() } }

    private fun unsent(r: SosRecipient) = r.packets.isEmpty() && r.progress == SosProgress.SENDING

    private suspend fun sendSafe() {
        radio.link.first { it.ready }
        withContext(NonCancellable) {
            sending.withLock {
                val run = current() ?: return@withLock
                val done = deliver(run.safe.orEmpty().filter(::unsent), SosText.SAFE).associateBy { it.target }
                note { cur -> cur.copy(safe = cur.safe?.map { r -> done[r.target] ?: r }) }
            }
        }
        // Lost the link in between: back to waiting for it instead of failing.
        if (!radio.link.value.ready) note { cur -> cur.copy(safe = cur.safe?.map { if (it.packets.isEmpty()) SosRecipient(it.target) else it }) }
    }

    /** One round to every recipient, except those whose last message still waits in the Edge's queue. */
    private suspend fun attempt(run: SosRun, place: SosText.Place?): SosRun = withContext(NonCancellable) {
        sending.withLock {
            val text = SosText.build(run.note, place)
            val (waiting, open) = run.recipients.partition { it.queued }
            val done = (waiting + deliver(open, text)).associateBy { it.target }
            val recipients = run.recipients.map { done.getValue(it.target) }
            val t = now()
            val anySent = recipients.zip(run.recipients).any { (a, b) -> a.packets != b.packets }
            if (!anySent) run.copy(recipients = recipients, lastSentMs = run.lastSentMs, nextAtMs = t + SosAirtime.RECHECK_MS)
            else run.copy(
                recipients = recipients, text = text, placeAgeMs = place?.ageMs, rounds = run.rounds + 1,
                lastSentMs = t, nextAtMs = t + SosAirtime.waitAfter(run.rounds + 1),
            )
        }
    }

    private suspend fun deliver(to: List<SosRecipient>, text: String): List<SosRecipient> {
        // Read again every time: a channel may have moved or gone since setup.
        val config = if (to.any { it.target.isChannel }) radio.config() else null
        return to.map { r ->
            val tag = r.target.channelTag
            val slot = tag?.let { config?.channels?.withIndex()?.firstOrNull { (i, c) -> c.tag(config.preset, i) == it }?.index }
            if (tag != null && slot == null) return@map r.refused(if (config == null) SosFailure.EDGE else SosFailure.CHANNEL_CHANGED)
            radio.send(slot?.let { "ch:$it" } ?: r.target.conversation, text)
                .fold({ r.sent(it, slot) }, { r.refused(SosFailure.EDGE, it.message) })
        }
    }

    companion object {
        const val COUNTDOWN_S = 5
        /** Between two sends the owner asks for, and before coordinates follow a first message without. */
        const val MIN_GAP_MS = 30_000L
        const val SWITCH_SETTLE_MS = 3_500L
        const val SWITCH_RETRY_MS = 3_000L
        /** A restart takes about 15 s; reconnecting can take a while longer. */
        const val SWITCH_TIMEOUT_MS = 90_000L
        const val PLACE_TIMEOUT_MS = 5_000L
        private const val LINK_RETRY_MS = 5_000L
        private const val RESUME_WITHIN_MS = 12 * 60 * 60_000L
    }
}
