package com.mattaatta

import com.mattaatta.gateway.SmsGatewayConfig
import com.mattaatta.gateway.SmsGatewayManager
import com.mattaatta.gateway.SmsGatewayProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsGatewayConfigTest {

    @Test
    fun isProviderConfigured_validatesAllThreeProviders() {
        val empty = SmsGatewayConfig()
        assertFalse(empty.isProviderConfigured(SmsGatewayProvider.TWILIO))
        assertFalse(empty.isProviderConfigured(SmsGatewayProvider.VONAGE))
        assertFalse(empty.isProviderConfigured(SmsGatewayProvider.MESSAGE_BIRD))
        assertFalse(empty.isActiveConfigured())

        val twilioReady = empty.copy(
            activeProvider = SmsGatewayProvider.TWILIO,
            twilioAccountSid = "AC123",
            twilioAuthToken = "secret",
            twilioFrom = "+15005550006"
        )
        assertTrue(twilioReady.isProviderConfigured(SmsGatewayProvider.TWILIO))
        assertFalse(twilioReady.isProviderConfigured(SmsGatewayProvider.VONAGE))
        assertTrue(twilioReady.isActiveConfigured())

        val vonageReady = empty.copy(
            activeProvider = SmsGatewayProvider.VONAGE,
            vonageApiKey = "key",
            vonageApiSecret = "sec",
            vonageFrom = "Mattaatta"
        )
        assertTrue(vonageReady.isProviderConfigured(SmsGatewayProvider.VONAGE))
        assertTrue(vonageReady.isActiveConfigured())

        val mbReady = empty.copy(
            activeProvider = SmsGatewayProvider.MESSAGE_BIRD,
            messageBirdApiKey = "live_key",
            messageBirdOriginator = "Mattaatta"
        )
        assertTrue(mbReady.isProviderConfigured(SmsGatewayProvider.MESSAGE_BIRD))
        assertTrue(mbReady.isActiveConfigured())
    }

    @Test
    fun normalizePhoneNumber_handlesE164AndMozLocal() {
        assertEquals("+258841234567", SmsGatewayManager.normalizePhoneNumber("84 123 4567"))
        assertEquals("+258821184402", SmsGatewayManager.normalizePhoneNumber("00258 82-118-4402"))
        assertEquals("+351912345678", SmsGatewayManager.normalizePhoneNumber("+351 912 345 678"))
    }
}
