package com.mattaatta.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingRetryPolicyTest {
    @Test
    fun coercesIntervalAndMaxAttemptsToAllowedRanges() {
        assertEquals(PendingRetryPolicy.MIN_INTERVAL_MINUTES, PendingRetryPolicy.coerceInterval(1))
        assertEquals(PendingRetryPolicy.MAX_INTERVAL_MINUTES, PendingRetryPolicy.coerceInterval(120))
        assertEquals(20, PendingRetryPolicy.coerceInterval(20))

        assertEquals(PendingRetryPolicy.MIN_MAX_ATTEMPTS, PendingRetryPolicy.coerceMaxAttempts(0))
        assertEquals(PendingRetryPolicy.MAX_MAX_ATTEMPTS, PendingRetryPolicy.coerceMaxAttempts(50))
        assertEquals(4, PendingRetryPolicy.coerceMaxAttempts(4))
    }

    @Test
    fun shouldRetryOnlyUndeliveredOperatorMessagesBelowMaxAttempts() {
        assertTrue(PendingRetryPolicy.shouldRetry(sentByOperator = true, delivered = false, currentAttempts = 0, maxAttempts = 3))
        assertTrue(PendingRetryPolicy.shouldRetry(sentByOperator = true, delivered = false, currentAttempts = 2, maxAttempts = 3))
        assertFalse(PendingRetryPolicy.shouldRetry(sentByOperator = true, delivered = false, currentAttempts = 3, maxAttempts = 3))
        assertFalse(PendingRetryPolicy.shouldRetry(sentByOperator = true, delivered = true, currentAttempts = 0, maxAttempts = 3))
        assertFalse(PendingRetryPolicy.shouldRetry(sentByOperator = false, delivered = false, currentAttempts = 0, maxAttempts = 3))
    }
}
