package work.mohitpatel.ifthen

import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.engine.StopRuleVerifier
import work.mohitpatel.ifthen.engine.TriggerPasswordVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerPasswordVerifierTest {

    @Test
    fun verifiesBareQuotedAndSymbolPasswordsWithBoundaries() {
        assertTrue(TriggerPasswordVerifier.verify("mySecret9", "HELP LOST mySecret9"))
        assertTrue(TriggerPasswordVerifier.verify("mySecret9", "LOST \"mySecret9\""))
        assertTrue(TriggerPasswordVerifier.verify("MP@3092005", "LOST MP@3092005"))

        // Rejects missing or extended password tokens
        assertFalse(TriggerPasswordVerifier.verify("mySecret9", "HELP LOST"))
        assertFalse(TriggerPasswordVerifier.verify("mySecret9", "LOST mySecret90"))
        assertFalse(TriggerPasswordVerifier.verify("mySecret9", "LOST mysecret9"))
    }

    @Test
    fun redactsPasswordFromMessagesBeforeDisplayOrLogging() {
        val redacted = TriggerPasswordVerifier.redact("mySecret9", "HELP LOST \"mySecret9\" now")
        assertEquals("HELP LOST \"***\" now", redacted)
        assertFalse(redacted.contains("mySecret9"))
    }

    @Test
    fun identifiesIncomingTrafficTriggersCorrectly() {
        assertTrue(TriggerPasswordVerifier.isIncomingTrafficTrigger(TriggerApiType.SMS_RECEIVED))
        assertTrue(TriggerPasswordVerifier.isIncomingTrafficTrigger(TriggerApiType.NOTIFICATION_RECEIVED))
        assertTrue(TriggerPasswordVerifier.isIncomingTrafficTrigger(TriggerApiType.CUSTOM_BROADCAST))
        assertFalse(TriggerPasswordVerifier.isIncomingTrafficTrigger(TriggerApiType.BATTERY_LEVEL))
        assertFalse(TriggerPasswordVerifier.isIncomingTrafficTrigger(TriggerApiType.TIME_SCHEDULE))
    }

    @Test
    fun parsesUpToThreeTrustedContactsAndMatchesNormalizedPhoneNumbers() {
        val contacts = TriggerPasswordVerifier.parseTrustedContacts(
            "+91 98765 43210, 09876543210; +1 (555) 123-4567\n+44 7700 900077, +1 222 333 4444"
        )
        assertEquals(3, contacts.size)
        assertTrue(TriggerPasswordVerifier.isTrustedSender("9876543210", contacts))
        assertTrue(TriggerPasswordVerifier.isTrustedSender("+919876543210", contacts))
        assertTrue(TriggerPasswordVerifier.isTrustedSender("5551234567", contacts))
        assertFalse(TriggerPasswordVerifier.isTrustedSender("+19998887777", contacts))
        assertFalse(TriggerPasswordVerifier.isTrustedSender("123", contacts))
    }

    @Test
    fun stopRuleVerifierChecksPasswordWhenSetAndStopWordWhenUnset() {
        // No password set -> user must type STOP
        assertFalse(StopRuleVerifier.requiresPassword(hasAppPassword = false, hasTriggerPassword = false, hasBiometric = false))
        assertTrue(StopRuleVerifier.verify("stop", hasAppPassword = false, appPasswordVerifier = { false }, triggerPassword = ""))
        assertTrue(StopRuleVerifier.verify(" STOP ", hasAppPassword = false, appPasswordVerifier = { false }, triggerPassword = ""))
        assertFalse(StopRuleVerifier.verify("pause", hasAppPassword = false, appPasswordVerifier = { false }, triggerPassword = ""))

        // Password set -> STOP word alone must be rejected; exact password succeeds
        assertTrue(StopRuleVerifier.requiresPassword(hasAppPassword = true, hasTriggerPassword = false, hasBiometric = false))
        assertFalse(StopRuleVerifier.verify("stop", hasAppPassword = true, appPasswordVerifier = { it == "1234" }, triggerPassword = ""))
        assertTrue(StopRuleVerifier.verify("1234", hasAppPassword = true, appPasswordVerifier = { it == "1234" }, triggerPassword = ""))
        assertTrue(StopRuleVerifier.verify("secret99", hasAppPassword = false, appPasswordVerifier = { false }, triggerPassword = "secret99"))
    }
}
