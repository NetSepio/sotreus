package app.sotreus.core.data.mesh.sos

import android.content.Context
import android.os.PowerManager
import android.util.Log
import app.sotreus.core.data.di.ApplicationScope
import app.sotreus.core.data.edge.EdgeRepository
import app.sotreus.core.data.mesh.MeshHub
import app.sotreus.core.data.mesh.MeshNotifier
import app.sotreus.core.data.pipeline.PhoneLocation
import app.sotreus.core.data.service.EdgeLinkService
import app.sotreus.core.data.settings.SettingsRepository
import app.sotreus.core.database.dao.MeshDao
import app.sotreus.edge.protocol.EdgeMode
import app.sotreus.edge.protocol.mesh.MeshConfig
import app.sotreus.edge.protocol.mesh.MeshDelivery
import app.sotreus.edge.protocol.mesh.MeshStatus
import app.sotreus.edge.protocol.mesh.SosText
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** [SosRadio] over the mesh hub, its message table and this phone's location. */
@Singleton
class MeshSosRadio @Inject constructor(
    private val mesh: MeshHub,
    private val edge: EdgeRepository,
    private val dao: MeshDao,
    private val location: PhoneLocation,
    @ApplicationScope scope: CoroutineScope,
) : SosRadio {
    override val link: StateFlow<SosLink> = mesh.state.map { SosLink(it.deviceId, it.connected, it.meshMode) }.stateIn(scope, SharingStarted.Eagerly, SosLink())

    override suspend fun switchToMesh(): Result<Unit> = edge.setMode(EdgeMode.MESH).map { }
    override suspend fun status(): MeshStatus? = mesh.readStatus()
    override suspend fun config(): MeshConfig? = mesh.readConfig()
    override suspend fun send(conversation: String, text: String): Result<Long> = mesh.send(conversation, text)

    override fun deliveries(deviceId: String, packets: List<Long>): Flow<Map<Long, MeshDelivery>> =
        dao.observeDeliveries(deviceId, packets).map { rows -> rows.mapNotNull { r -> MeshDelivery.of(r.delivery)?.let { r.packetId to it } }.toMap() }

    override suspend fun lastRow(): Long = dao.lastMessageRow()

    override fun received(deviceId: String, afterRow: Long): Flow<List<SosHeard>> = dao.observeReceivedAfter(afterRow).map { rows ->
        rows.filter { it.deviceId == deviceId }.map { SosHeard(it.conversation, it.fromNode, it.text, it.atMs, it.replyId, it.reaction) }
    }

    override suspend fun nodeName(deviceId: String, num: Long): String? = dao.node(deviceId, num)?.let { it.longName ?: it.shortName }

    override suspend fun place(timeoutMs: Long): SosText.Place? = location.bestNow(timeoutMs)?.let {
        SosText.Place(it.lat, it.lon, it.accuracyM, (System.currentTimeMillis() - it.atMs).coerceAtLeast(0))
    }
}

@Singleton
class SettingsSosStore @Inject constructor(private val settings: SettingsRepository) : SosStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    override val setup: Flow<SosSetup> = settings.sosSetupJson.map { s -> s?.let { runCatching { json.decodeFromString<SosSetup>(it) }.getOrNull() } ?: SosSetup() }.distinctUntilChanged()
    override suspend fun saveSetup(setup: SosSetup?) = settings.setSosSetupJson(setup?.let { json.encodeToString(SosSetup.serializer(), it) })
    override suspend fun run(): SosRun? = settings.sosRunJson()?.let { runCatching { json.decodeFromString<SosRun>(it) }.getOrNull() }
    override suspend fun saveRun(run: SosRun?) = settings.setSosRunJson(run?.let { json.encodeToString(SosRun.serializer(), it) })
}

/**
 * The SOS for the whole app (HANDOFF_V3_MESH.md §6): the owner's own, which goes on with the screen
 * off, and the alert for one that is received.
 */
@Singleton
class SosHub @Inject constructor(
    @ApplicationContext private val context: Context,
    private val radio: MeshSosRadio,
    private val store: SettingsSosStore,
    private val dao: MeshDao,
    private val mesh: MeshHub,
    private val notifier: MeshNotifier,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val engine = SosEngine(radio, store, scope) { System.currentTimeMillis() }
    val state: StateFlow<SosState> = engine.state
    val link: StateFlow<SosLink> = radio.link
    val setup: StateFlow<SosSetup> = store.setup.stateIn(scope, SharingStarted.Eagerly, SosSetup())

    private var started = false

    @Synchronized fun start() {
        if (started) return
        started = true
        scope.launch { engine.restore() }
        scope.launch { keepAwake() }
        scope.launch { runCatching { alertReceived() }.onFailure { Log.w(TAG, "received SOS", it) } }
    }

    fun begin(test: Boolean = false) = engine.start(setup.value, test)
    fun switchAndSend() = engine.switchAndSend(setup.value)
    fun cancel() = engine.cancel()
    fun stopRepeating() = engine.stopRepeating()
    fun sendAgain() = engine.sendAgain()
    fun safe() = engine.safe()
    fun close() = engine.close()
    suspend fun saveSetup(setup: SosSetup) = store.saveSetup(setup)
    suspend fun erase() = engine.erase()

    /**
     * Where an SOS would say this phone is, for setup and the ready screen. Asks for location only
     * while one of them is open, and is ready for the message by the time it is sent.
     */
    fun places(): Flow<SosText.Place?> = flow { while (true) { emit(radio.place(SosEngine.PLACE_TIMEOUT_MS)); delay(PLACE_EVERY_MS) } }

    /** Repeats and "I'm safe" have to go out on time with the screen off, under the link service. */
    private suspend fun keepAwake() {
        val lock = context.getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sotreus:sos")?.apply { setReferenceCounted(false) }
        try {
            state.map { s -> (s as? SosState.Active)?.run?.let { run -> run.repeating || run.safe?.any { it.packets.isEmpty() && it.progress == SosProgress.SENDING } == true } ?: ((s is SosState.Countdown && !s.test) || s is SosState.Switching || s is SosState.Sending) }
                .distinctUntilChanged()
                .collect { busy ->
                    EdgeLinkService.sos.value = busy
                    if (busy) lock?.acquire(MAX_AWAKE_MS) else if (lock?.isHeld == true) lock.release()
                }
        } finally {
            if (lock?.isHeld == true) lock.release()
        }
    }

    /**
     * Watches the message table rather than the Edge's events: a message can also arrive in
     * `mesh_messages` after a reconnect, or as a record in a sync.
     */
    private suspend fun alertReceived() {
        val inbox = SosInbox()
        dao.observeSosAfter(dao.lastMessageRow()).collect { rows ->
            inbox.take(rows, System.currentTimeMillis()).forEach { alert ->
                val m = alert.message
                val name = dao.node(m.deviceId, m.fromNode)?.let { it.longName ?: it.shortName }
                when (alert) {
                    is SosInbox.Alert.Sos -> notifier.sos(m, name, mesh.channelName(m.conversation), alert.untimed)
                    is SosInbox.Alert.Ended -> notifier.sosEnded(m, name)
                }
            }
        }
    }

    private companion object {
        const val TAG = "SotreusSos"
        const val PLACE_EVERY_MS = 10_000L
        /** A lock Android would drop by itself if this app ever failed to. */
        const val MAX_AWAKE_MS = 24 * 60 * 60_000L
    }
}
