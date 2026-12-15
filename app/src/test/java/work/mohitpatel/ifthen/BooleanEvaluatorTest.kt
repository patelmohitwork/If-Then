package work.mohitpatel.ifthen

import work.mohitpatel.ifthen.data.model.LogicalOp
import work.mohitpatel.ifthen.data.model.MatchMode
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.data.model.TriggerCondition
import work.mohitpatel.ifthen.engine.BooleanEvaluator
import work.mohitpatel.ifthen.engine.ConditionStateDelegate
import work.mohitpatel.ifthen.engine.TriggerEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BooleanEvaluatorTest {

    @Test
    fun evaluatesCompoundAndOrClausesWithStandardPrecedence() {
        // (SMS "*LOST*" AND Battery <= 20) OR (Notification "*SOS*" AND Screen OFF)
        val conditions = listOf(
            TriggerCondition(
                triggerType = TriggerApiType.SMS_RECEIVED,
                matchMode = MatchMode.WILDCARD,
                params = mapOf("pattern" to "*LOST*", "secondary" to "*"),
                joinOpWithPrevious = LogicalOp.AND
            ),
            TriggerCondition(
                triggerType = TriggerApiType.BATTERY_LEVEL,
                matchMode = MatchMode.NUMERIC_LE,
                params = mapOf("pattern" to "20"),
                joinOpWithPrevious = LogicalOp.AND
            ),
            TriggerCondition(
                triggerType = TriggerApiType.NOTIFICATION_RECEIVED,
                matchMode = MatchMode.WILDCARD,
                params = mapOf("pattern" to "*SOS*"),
                joinOpWithPrevious = LogicalOp.OR
            ),
            TriggerCondition(
                triggerType = TriggerApiType.SCREEN_STATE,
                matchMode = MatchMode.EXACT,
                params = mapOf("pattern" to "SCREEN_OFF"),
                joinOpWithPrevious = LogicalOp.AND
            )
        )

        var batteryLow = false
        var screenOff = false
        val delegate = object : ConditionStateDelegate {
            override fun checkLiveState(condition: TriggerCondition): Boolean = when (condition.triggerType) {
                TriggerApiType.BATTERY_LEVEL -> batteryLow
                TriggerApiType.SCREEN_STATE -> screenOff
                else -> false
            }
            override fun hasRecentMatchingEvent(condition: TriggerCondition, windowMs: Long): TriggerEvent? = null
        }

        val smsEvent = TriggerEvent(TriggerApiType.SMS_RECEIVED, "help lost phone", "+15550001111")
        assertFalse(BooleanEvaluator.evaluateConditions(conditions, smsEvent, delegate).matched)

        batteryLow = true
        val res1 = BooleanEvaluator.evaluateConditions(conditions, smsEvent, delegate)
        assertTrue(res1.matched)
        assertEquals(listOf("help ", " phone"), res1.captures)

        // Second OR-clause checks screenOff when notification arrives
        batteryLow = false
        val notifEvent = TriggerEvent(TriggerApiType.NOTIFICATION_RECEIVED, "SOS emergency", "com.msg")
        assertFalse(BooleanEvaluator.evaluateConditions(conditions, notifEvent, delegate).matched)
        screenOff = true
        assertTrue(BooleanEvaluator.evaluateConditions(conditions, notifEvent, delegate).matched)
    }
}
