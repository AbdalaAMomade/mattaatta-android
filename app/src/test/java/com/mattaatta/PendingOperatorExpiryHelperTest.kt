package com.mattaatta

import com.mattaatta.model.OperatorUser
import com.mattaatta.worker.PendingOperatorExpiryHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingOperatorExpiryHelperTest {

    @Test
    fun clampMinutes_enforcesRangeOneToFifteen() {
        assertEquals(1, PendingOperatorExpiryHelper.clampMinutes(0))
        assertEquals(1, PendingOperatorExpiryHelper.clampMinutes(-5))
        assertEquals(10, PendingOperatorExpiryHelper.clampMinutes(10))
        assertEquals(15, PendingOperatorExpiryHelper.clampMinutes(15))
        assertEquals(15, PendingOperatorExpiryHelper.clampMinutes(16))
        assertEquals(15, PendingOperatorExpiryHelper.clampMinutes(60))
    }

    @Test
    fun isPending_ignoresSuperAuthorizedAndInactive() {
        assertTrue(
            PendingOperatorExpiryHelper.isPending(
                OperatorUser(uid = "1", isSuperOperator = false, authorized = false, active = true)
            )
        )
        assertFalse(
            PendingOperatorExpiryHelper.isPending(
                OperatorUser(uid = "2", isSuperOperator = true, authorized = false, active = true)
            )
        )
        assertFalse(
            PendingOperatorExpiryHelper.isPending(
                OperatorUser(uid = "3", isSuperOperator = false, authorized = true, active = true)
            )
        )
        assertFalse(
            PendingOperatorExpiryHelper.isPending(
                OperatorUser(uid = "4", isSuperOperator = false, authorized = false, active = false)
            )
        )
    }

    @Test
    fun isExpired_respectsCreatedAtAndBoundary() {
        val now = 1_700_000_000_000L
        val ttlMs = 15 * 60_000L

        // Legacy record without timestamp is ignored
        assertFalse(
            PendingOperatorExpiryHelper.isExpired(
                OperatorUser(uid = "legacy", createdAt = 0L, authorized = false, active = true),
                now,
                15
            )
        )
        // Still valid
        assertFalse(
            PendingOperatorExpiryHelper.isExpired(
                OperatorUser(uid = "fresh", createdAt = now - ttlMs + 1L, authorized = false, active = true),
                now,
                15
            )
        )
        // Exactly at boundary
        assertTrue(
            PendingOperatorExpiryHelper.isExpired(
                OperatorUser(uid = "edge", createdAt = now - ttlMs, authorized = false, active = true),
                now,
                15
            )
        )
        // Past boundary
        assertTrue(
            PendingOperatorExpiryHelper.isExpired(
                OperatorUser(uid = "old", createdAt = now - ttlMs - 10_000L, authorized = false, active = true),
                now,
                15
            )
        )
    }

    @Test
    fun remainingMinutes_roundsUpAndReturnsZeroWhenExpired() {
        val now = 1_700_000_000_000L
        val opFresh = OperatorUser(uid = "a", createdAt = now - 5 * 60_000L, authorized = false, active = true)
        assertEquals(10, PendingOperatorExpiryHelper.remainingMinutes(opFresh, now, 15))

        val opPartial = OperatorUser(uid = "b", createdAt = now - (14 * 60_000L + 30_000L), authorized = false, active = true)
        assertEquals(1, PendingOperatorExpiryHelper.remainingMinutes(opPartial, now, 15))

        val opExpired = OperatorUser(uid = "c", createdAt = now - 16 * 60_000L, authorized = false, active = true)
        assertEquals(0, PendingOperatorExpiryHelper.remainingMinutes(opExpired, now, 15))

        val opAuthorized = OperatorUser(uid = "d", createdAt = now - 16 * 60_000L, authorized = true, active = true)
        assertNull(PendingOperatorExpiryHelper.remainingMinutes(opAuthorized, now, 15))
    }

    @Test
    fun computeNextExpiryDelayMs_returnsEarliestRemainingOrNull() {
        val now = 1_700_000_000_000L
        assertNull(PendingOperatorExpiryHelper.computeNextExpiryDelayMs(emptyList(), now, 15))

        val ops = listOf(
            OperatorUser(uid = "a", createdAt = now - 3 * 60_000L, authorized = false, active = true),
            OperatorUser(uid = "b", createdAt = now - 10 * 60_000L, authorized = false, active = true),
            OperatorUser(uid = "c", createdAt = now - 14 * 60_000L, authorized = true, active = true)
        )
        assertEquals(5 * 60_000L, PendingOperatorExpiryHelper.computeNextExpiryDelayMs(ops, now, 15))
    }
}
