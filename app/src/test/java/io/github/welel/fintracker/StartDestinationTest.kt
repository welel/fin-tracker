package io.github.welel.fintracker

import org.junit.Assert.assertEquals
import org.junit.Test

class StartDestinationTest {
    @Test
    fun appStartsAtWelcome() {
        assertEquals("welcome", START_DESTINATION)
    }
}
