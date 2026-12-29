package com.digitalpostcard

import com.digitalpostcard.data.PostcardReceipt
import com.digitalpostcard.data.ReceiptStateMachine
import com.digitalpostcard.data.ReceiptStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReceiptStateMachineTest {

    @Test
    fun monotonicTransitionsSucceed() {
        var state = ReceiptStateMachine.createQueued("pc-1", "DELHI", "INDIA", 100L)
        assertEquals(ReceiptStatus.QUEUED, state.status)

        state = ReceiptStateMachine.applyUpdate(state, "pc-1", ReceiptStatus.UPLOADED, 105L)
        assertEquals(ReceiptStatus.UPLOADED, state.status)
        assertEquals(105L, state.updatedAt)

        state = ReceiptStateMachine.applyUpdate(state, "pc-1", ReceiptStatus.DELIVERED, 110L)
        assertEquals(ReceiptStatus.DELIVERED, state.status)
        assertEquals(110L, state.updatedAt)

        state = ReceiptStateMachine.applyUpdate(state, "pc-1", ReceiptStatus.SEEN, 120L)
        assertEquals(ReceiptStatus.SEEN, state.status)
        assertEquals(120L, state.updatedAt)
        assertNull(state.lastError)
    }

    @Test
    fun regressionsAreIgnored() {
        val seen = PostcardReceipt(
            postcardId = "pc-1",
            title = "DELHI",
            subtitle = "INDIA",
            status = ReceiptStatus.SEEN,
            updatedAt = 200L
        )
        val afterDelivered = ReceiptStateMachine.applyUpdate(
            seen, "pc-1", ReceiptStatus.DELIVERED, 210L
        )
        assertEquals(ReceiptStatus.SEEN, afterDelivered.status)
        assertEquals(200L, afterDelivered.updatedAt)

        val afterUploaded = ReceiptStateMachine.applyUpdate(
            seen, "pc-1", ReceiptStatus.UPLOADED, 220L
        )
        assertEquals(ReceiptStatus.SEEN, afterUploaded.status)
    }

    @Test
    fun stalePostcardIdUpdatesAreIgnored() {
        val active = ReceiptStateMachine.createQueued("pc-200", "GOA", "INDIA", 500L)
        val result = ReceiptStateMachine.applyUpdate(
            active, "pc-100", ReceiptStatus.SEEN, 999L
        )
        assertEquals("pc-200", result.postcardId)
        assertEquals(ReceiptStatus.QUEUED, result.status)
        assertEquals(500L, result.updatedAt)
    }

    @Test
    fun freshInstallHydratesFromRemoteStatus() {
        val empty = PostcardReceipt()
        val hydrated = ReceiptStateMachine.applyUpdate(
            empty, "pc-99", ReceiptStatus.DELIVERED, 300L
        )
        assertEquals("pc-99", hydrated.postcardId)
        assertEquals(ReceiptStatus.DELIVERED, hydrated.status)
        assertEquals(300L, hydrated.updatedAt)
    }
}
