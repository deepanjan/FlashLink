package com.flashlink.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetentionPolicyTest {
    @Test
    fun autoDeleteRemovesMessagesOlderThanSevenDays() {
        val now = 10L * 24L * 60L * 60L * 1_000L
        val sevenDays = 7L * 24L * 60L * 60L * 1_000L

        assertTrue(RetentionPolicy.AUTO_DELETE_7_DAYS.shouldDelete(now - sevenDays - 1, now))
        assertFalse(RetentionPolicy.AUTO_DELETE_7_DAYS.shouldDelete(now - sevenDays, now))
        assertFalse(RetentionPolicy.AUTO_DELETE_7_DAYS.shouldDelete(now - 1, now))
    }

    @Test
    fun keepUntilManualNeverExpires() {
        val now = 10L * 24L * 60L * 60L * 1_000L

        assertFalse(RetentionPolicy.KEEP_UNTIL_MANUAL.shouldDelete(0L, now))
    }
}
