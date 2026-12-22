package com.ramesh.sms.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LatestSmsIndexTest {

    @Test
    fun equivalentNumberThreadsShareTheNewestMessage() {
        val index = LatestSmsIndex(
            mapOf(
                10L to "09121234567",
                20L to "+98 912 123 4567"
            )
        )

        index.consider("+989121234567", 200L, "newest")
        index.consider("0912 123 4567", 100L, "older")

        assertTrue(index.isComplete)
        assertEquals(
            mapOf(
                10L to LatestSms(200L, "newest"),
                20L to LatestSms(200L, "newest")
            ),
            index.result()
        )
    }

    @Test
    fun unrelatedNumbersNeverShareMessages() {
        val index = LatestSmsIndex(
            mapOf(
                10L to "09121234567",
                20L to "09129876543"
            )
        )

        index.consider("09121234567", 300L, "first")
        index.consider("09129876543", 200L, "second")

        assertEquals(LatestSms(300L, "first"), index.result()[10L])
        assertEquals(LatestSms(200L, "second"), index.result()[20L])
    }

    @Test
    fun ignoresMessagesOutsideListedCanonicalAddresses() {
        val index = LatestSmsIndex(mapOf(10L to "09121234567"))

        index.consider("09129876543", 500L, "unrelated")

        assertFalse(index.isComplete)
        assertTrue(index.result().isEmpty())
    }
}
