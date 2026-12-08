package dev.jw.tvhome.search

import org.junit.Assert.assertEquals
import org.junit.Test

class EndpointTest {
    private fun frame(level: Float) = FloatArray(480) { if (it % 2 == 0) level else -level }

    @Test fun stopsAfterSpeechThenSilence() {
        val e = Endpoint()
        repeat(10) { e.feed(frame(0.002f)) }
        assertEquals(Endpoint.State.WAITING, e.state)
        repeat(30) { e.feed(frame(0.2f)) }
        assertEquals(Endpoint.State.SPEAKING, e.state)
        repeat(26) { e.feed(frame(0.002f)) }
        assertEquals(Endpoint.State.SPEAKING, e.state) // 780 ms of quiet: a pause, not the end
        e.feed(frame(0.002f))
        assertEquals(Endpoint.State.DONE, e.state)
    }

    @Test fun givesUpWhenNobodySpeaks() {
        val e = Endpoint()
        repeat(170) { e.feed(frame(0.003f)) }
        assertEquals(Endpoint.State.NOTHING_HEARD, e.state)
    }

    @Test fun capsLongRequests() {
        val e = Endpoint()
        repeat(10) { e.feed(frame(0.002f)) } // people start talking a moment after pressing the button
        repeat(300) { e.feed(frame(0.2f)) }
        assertEquals(Endpoint.State.DONE, e.state)
    }

    @Test fun loudRoomRaisesTheBar() {
        val e = Endpoint()
        repeat(40) { e.feed(frame(0.05f)) } // TV audio in the room
        assertEquals(Endpoint.State.WAITING, e.state)
        e.feed(frame(0.3f))
        assertEquals(Endpoint.State.SPEAKING, e.state)
    }
}
