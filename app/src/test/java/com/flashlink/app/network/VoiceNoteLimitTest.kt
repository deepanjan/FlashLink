package com.flashlink.app.network

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceNoteLimitTest {
    @Test
    fun aVoiceNoteRunsForTwoMinutesAtMost() {
        assertEquals(120_000L, NetworkConstants.MaxVoiceNoteMs)
    }
}
