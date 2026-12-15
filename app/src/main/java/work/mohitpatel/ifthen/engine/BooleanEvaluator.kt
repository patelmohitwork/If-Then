package work.mohitpatel.ifthen.engine

import work.mohitpatel.ifthen.data.model.LogicalOp
import work.mohitpatel.ifthen.data.model.MatchMode
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.data.model.TriggerCondition

data class TriggerEvent(
    val type: TriggerApiType,
    val primaryValue: String = "",
    val secondaryValue: String = "",
    val numericValue: Double? = null,
    val vars: Map<String, String> = emptyMap(),
    val timestamp: Long = System.currentTimeMillis()
)

interface ConditionStateDelegate {
    fun checkLiveState(condition: TriggerCondition): Boolean
    fun hasRecentMatchingEvent(condition: TriggerCondition, windowMs: Long = 15_000L): TriggerEvent?
}

data class EvaluationOutcome(
    val matched: Boolean,
    val captures: List<String> = emptyList(),
    val vars: Map<String, String> = emptyMap()
)

object BooleanEvaluator {

    fun matchConditionAgainstEvent(
        condition: TriggerCondition,
        event: TriggerEvent
    ): WildcardMatcher.MatchResult {
        if (condition.triggerType != event.type) return WildcardMatcher.MatchResult(false)

        if (condition.triggerType == TriggerApiType.DATE_WEEKDAY_MONTH) {
            val targetDate = event.vars["iso_date"]
                ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
                ?: java.time.LocalDate.now()
            return WildcardMatcher.MatchResult(DateRuleMatcher.matches(condition, targetDate))
        }

        val secondaryPattern = condition.secondaryPattern()
        if (secondaryPattern.isNotBlank() && secondaryPattern != "*") {
            val secMatch = WildcardMatcher.matchText(
                pattern = secondaryPattern,
                input = event.secondaryValue,
                mode = MatchMode.WILDCARD
            )
            if (!secMatch.matched) return WildcardMatcher.MatchResult(false)
        }

        val primaryPattern = condition.primaryPattern()
        return when (condition.matchMode) {
            MatchMode.NUMERIC_LT,
            MatchMode.NUMERIC_LE,
            MatchMode.NUMERIC_EQ,
            MatchMode.NUMERIC_GE,
            MatchMode.NUMERIC_GT -> {
                val num = event.numericValue ?: event.primaryValue.toDoubleOrNull()
                if (num != null && WildcardMatcher.matchNumeric(primaryPattern, num, condition.matchMode)) {
                    WildcardMatcher.MatchResult(true)
                } else {
                    WildcardMatcher.MatchResult(false)
                }
            }
            else -> WildcardMatcher.matchText(primaryPattern, event.primaryValue, condition.matchMode)
        }
    }

    /**
     * Splits conditions into OR-separated AND-clauses (`AND` binds tighter than `OR`).
     * Evaluates true if ANY AND-clause has at least one condition matching [event]
     * AND all remaining conditions in that clause satisfied by live state or recent event buffer.
     */
    fun evaluateConditions(
        conditions: List<TriggerCondition>,
        event: TriggerEvent,
        stateDelegate: ConditionStateDelegate
    ): EvaluationOutcome {
        if (conditions.isEmpty()) return EvaluationOutcome(false)

        val clauses = splitIntoAndClauses(conditions)
        for (clause in clauses) {
            var directMatchResult: WildcardMatcher.MatchResult? = null
            var directMatchedIndex = -1
            for (i in clause.indices) {
                val m = matchConditionAgainstEvent(clause[i], event)
                if (m.matched) {
                    directMatchResult = m
                    directMatchedIndex = i
                    break
                }
            }
            if (directMatchResult == null) continue

            var allOthersOk = true
            val mergedVars = LinkedHashMap<String, String>(event.vars)
            for (i in clause.indices) {
                if (i == directMatchedIndex) continue
                val other = clause[i]
                val liveOk = stateDelegate.checkLiveState(other)
                if (!liveOk) {
                    val recent = stateDelegate.hasRecentMatchingEvent(other)
                    if (recent == null) {
                        allOthersOk = false
                        break
                    } else {
                        for ((k, v) in recent.vars) {
                            mergedVars.putIfAbsent(k, v)
                        }
                    }
                }
            }

            if (allOthersOk) {
                return EvaluationOutcome(
                    matched = true,
                    captures = directMatchResult.captures,
                    vars = mergedVars
                )
            }
        }
        return EvaluationOutcome(false)
    }

    fun splitIntoAndClauses(conditions: List<TriggerCondition>): List<List<TriggerCondition>> {
        if (conditions.isEmpty()) return emptyList()
        val clauses = ArrayList<MutableList<TriggerCondition>>()
        var current = ArrayList<TriggerCondition>()
        for (i in conditions.indices) {
            val c = conditions[i]
            if (i > 0 && c.joinOpWithPrevious == LogicalOp.OR) {
                clauses.add(current)
                current = ArrayList()
            }
            current.add(c)
        }
        if (current.isNotEmpty()) clauses.add(current)
        return clauses
    }
}
