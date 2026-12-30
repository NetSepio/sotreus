package app.sotreus.edge.protocol.mesh

import app.sotreus.edge.protocol.EdgeJson
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MeshSlotsTest {
    private fun config(region: String, preset: String = "LONG_FAST", slot: Int = 0, name: String = "", extra: String = "") = MeshConfig.parse(
        EdgeJson.parseToJsonElement("""{"region":"$region","preset":"$preset","channel_num":$slot,"channels":[{"name":"$name","psk":"default"}]$extra}""") as JsonObject,
    )!!

    private fun slots(region: String, preset: String = "LONG_FAST", slot: Int = 0, name: String = "") = MeshSlots.of(config(region, preset, slot, name))!!

    private fun assertSlot(slot: Int, count: Int, mhz: Double, s: MeshSlots) {
        assertEquals(slot, s.inUse)
        assertEquals(count, s.count)
        assertEquals(mhz, s.frequencyMhz(s.inUse), 1e-6)
    }

    /** Slots 20 and 45 in the US are the ones Meshtastic and its communities publish. */
    @Test fun automaticIsTheSlotMeshtasticUses() {
        assertSlot(20, 104, 906.875, slots("US"))
        assertSlot(45, 104, 913.125, slots("US", "MEDIUM_FAST"))
        assertSlot(1, 1, 869.525, slots("EU_868"))
        assertSlot(4, 8, 865.875, slots("IN"))
        assertSlot(5, 8, 866.125, slots("IN", "MEDIUM_FAST"))
    }

    @Test fun aNamedMainChannelMovesTheAutomaticSlot() {
        val s = slots("US", name = "Team")
        assertNull(s.chosen)
        assertEquals(20, s.usual)
        assertEquals(slots("US", "MEDIUM_FAST", name = "Team").automatic, s.automatic)
        assert(s.inUse != s.usual)
    }

    @Test fun aChosenSlotStaysAndWrapsAsOnTheEdge() {
        assertSlot(45, 104, 913.125, slots("US", slot = 45))
        assertEquals("the automatic one is still known", 20, slots("US", slot = 45).automatic)
        assertSlot(5, 8, 866.125, slots("IN", slot = 45))
    }

    @Test fun aPresetTooWideForTheBandCountsAsLongFast() {
        val s = slots("EU_868", "SHORT_TURBO")
        assertEquals("LONG_FAST", s.preset)
        assertSlot(1, 1, 869.525, s)
        assertEquals("SHORT_TURBO", slots("US", "SHORT_TURBO").preset)
    }

    @Test fun nothingIsClaimedForWhatTheAppDoesNotKnow() {
        assertNull(MeshSlots.of(config("UNSET")))
        assertNull(MeshSlots.of(config("EU_866")))
        assertNull(MeshSlots.of(config("US", "NARROW_FAST")))
    }

    @Test fun aSetFrequencyIsRead() {
        assertNull(config("US").overrideMhz)
        assertNull(config("US", extra = ""","lora":{"override_freq_mhz":0}""").overrideMhz)
        assertEquals(915.0, config("US", extra = ""","lora":{"override_freq_mhz":915}""").overrideMhz!!, 0.0)
    }

    @Test fun longModerateKeepsMeshtasticsShortName() = assertEquals("LongMod", MeshNames.channelForPreset("LONG_MODERATE"))
}
