package dev.jw.tvhome.night

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundPanelTest {
    @Test fun `only audio devices are listed, connected first, the remote is dropped`() {
        val rows = SoundPanel.audioDevices(
            listOf(
                PairedDevice("Remote", audio = false, connected = true),
                PairedDevice("Zed buds", audio = true, connected = false),
                PairedDevice("Alpha buds", audio = true, connected = false),
                PairedDevice("Soundbar", audio = true, connected = true),
            ),
        )
        assertEquals(listOf("Soundbar", "Alpha buds", "Zed buds"), rows.map { it.name })
    }

    @Test fun `where sound goes is named from the first output`() {
        assertEquals("TV speakers", SoundPanel.whereSoundGoes(listOf(SoundPanel.Output.TV_SPEAKERS), null))
        assertEquals("Bluetooth: Buds", SoundPanel.whereSoundGoes(listOf(SoundPanel.Output.BLUETOOTH), "Buds"))
        assertEquals("Bluetooth", SoundPanel.whereSoundGoes(listOf(SoundPanel.Output.BLUETOOTH), null))
        assertEquals("Unknown", SoundPanel.whereSoundGoes(emptyList(), null))
    }

    @Test fun `AirPlay is described by what was actually seen`() {
        assertEquals("AirPlay is on: Living Room", AirPlayText.headline(AirPlayStatus(true, "Living Room", true)))
        assertTrue("did not see it" in AirPlayText.headline(AirPlayStatus(true, "Living Room", false)))
        assertTrue("could not check" in AirPlayText.headline(AirPlayStatus(true, "Living Room", null)))
        assertEquals("AirPlay is not available on this TV", AirPlayText.headline(AirPlayStatus(false, null, null)))
    }

    @Test fun `only this TV's own advertised name counts`() {
        assertTrue(AirPlayText.isThisTv("Living Room", "Living Room"))
        assertTrue(AirPlayText.isThisTv("living room (2)", "Living Room"))
        assertFalse(AirPlayText.isThisTv("Kitchen HomePod", "Living Room"))
        assertFalse(AirPlayText.isThisTv("Living Room", null))
    }
}
