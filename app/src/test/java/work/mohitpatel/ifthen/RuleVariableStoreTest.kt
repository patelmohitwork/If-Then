package work.mohitpatel.ifthen

import work.mohitpatel.ifthen.data.db.RuleVariableDelegate
import work.mohitpatel.ifthen.data.db.RuleVariableMatcher
import work.mohitpatel.ifthen.data.model.LogicalOp
import work.mohitpatel.ifthen.data.model.MatchMode
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.data.model.TriggerCondition
import work.mohitpatel.ifthen.engine.BooleanEvaluator
import work.mohitpatel.ifthen.engine.ConditionStateDelegate
import work.mohitpatel.ifthen.engine.TriggerEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleVariableStoreTest {

    @Test
    fun variableMatcherAndCompoundRuleEvaluateStateFlagsAccurately() {
        val memoryVars = LinkedHashMap<String, String>()
        val store = object : RuleVariableDelegate {
            override fun getVariable(key: String): String? = memoryVars[key]
            override fun setVariable(key: String, value: String) {
                if (value.isEmpty()) memoryVars.remove(key) else memoryVars[key] = value
            }
            override fun allVariables(): Map<String, String> = memoryVars.toMap()
        }

        val varCond = TriggerCondition(
            triggerType = TriggerApiType.IF_VARIABLE,
            matchMode = MatchMode.EXACT,
            params = mapOf("pattern" to "true", "secondary" to "lost_mode"),
            joinOpWithPrevious = LogicalOp.AND
        )
        val conditions = listOf(
            TriggerCondition(
                triggerType = TriggerApiType.BATTERY_LEVEL,
                matchMode = MatchMode.NUMERIC_LE,
                params = mapOf("pattern" to "20"),
                joinOpWithPrevious = LogicalOp.AND
            ),
            varCond
        )

        val delegate = object : ConditionStateDelegate {
            override fun checkLiveState(condition: TriggerCondition): Boolean = when (condition.triggerType) {
                TriggerApiType.IF_VARIABLE -> RuleVariableMatcher.matchesCondition(
                    condition,
                    store.getVariable(condition.secondaryPattern())
                )
                else -> false
            }
            override fun hasRecentMatchingEvent(condition: TriggerCondition, windowMs: Long): TriggerEvent? = null
        }

        val batteryEvent = TriggerEvent(TriggerApiType.BATTERY_LEVEL, primaryValue = "12", numericValue = 12.0)

        // Variable not set yet -> rule must NOT fire
        assertFalse(BooleanEvaluator.evaluateConditions(conditions, batteryEvent, delegate).matched)

        // Set persistent flag -> rule MUST fire on low battery
        store.setVariable("lost_mode", "true")
        assertTrue(BooleanEvaluator.evaluateConditions(conditions, batteryEvent, delegate).matched)

        // Numeric condition check on persistent counter variable
        store.setVariable("retry_count", "3")
        val numericCond = TriggerCondition(
            triggerType = TriggerApiType.IF_VARIABLE,
            matchMode = MatchMode.NUMERIC_GE,
            params = mapOf("pattern" to "3", "secondary" to "retry_count")
        )
        assertTrue(RuleVariableMatcher.matchesCondition(numericCond, store.getVariable("retry_count")))
    }
}
