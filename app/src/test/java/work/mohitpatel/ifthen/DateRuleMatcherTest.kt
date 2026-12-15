package work.mohitpatel.ifthen

import work.mohitpatel.ifthen.data.model.LogicalOp
import work.mohitpatel.ifthen.data.model.MatchMode
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.data.model.TriggerCondition
import work.mohitpatel.ifthen.engine.BooleanEvaluator
import work.mohitpatel.ifthen.engine.ConditionStateDelegate
import work.mohitpatel.ifthen.engine.DateRuleMatcher
import work.mohitpatel.ifthen.engine.TriggerEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DateRuleMatcherTest {

    @Test
    fun matchesWeekdaysWeekendsSpecificDaysMonthsAndDates() {
        val friday = LocalDate.of(2026, 12, 25) // 2026-12-25 is a Friday in December
        val sunday = LocalDate.of(2026, 12, 27)
        val monthEnd = LocalDate.of(2026, 2, 28)

        // Weekdays & weekend shortcuts
        assertTrue(DateRuleMatcher.matchesRaw("WEEKDAYS", "", friday))
        assertFalse(DateRuleMatcher.matchesRaw("WEEKDAYS", "", sunday))
        assertTrue(DateRuleMatcher.matchesRaw("WEEKENDS", "", sunday))
        assertFalse(DateRuleMatcher.matchesRaw("WEEKENDS", "", friday))

        // Specific weekday lists
        assertTrue(DateRuleMatcher.matchesRaw("WEEKDAY", "MON,WED,FRI", friday))
        assertFalse(DateRuleMatcher.matchesRaw("WEEKDAY", "MON,WED,THU", friday))
        assertTrue(DateRuleMatcher.matchesRaw("WEEKDAY", "Sunday", sunday))

        // Specific months (name, abbreviation, number)
        assertTrue(DateRuleMatcher.matchesRaw("MONTH", "DEC", friday))
        assertTrue(DateRuleMatcher.matchesRaw("MONTH", "1,6,December", friday))
        assertTrue(DateRuleMatcher.matchesRaw("MONTH", "12", friday))
        assertFalse(DateRuleMatcher.matchesRaw("MONTH", "JAN,FEB", friday))

        // Day of month & LAST
        assertTrue(DateRuleMatcher.matchesRaw("DAY_OF_MONTH", "1,15,25", friday))
        assertFalse(DateRuleMatcher.matchesRaw("DAY_OF_MONTH", "1,15", friday))
        assertTrue(DateRuleMatcher.matchesRaw("DAY_OF_MONTH", "LAST", monthEnd))
        assertFalse(DateRuleMatcher.matchesRaw("DAY_OF_MONTH", "LAST", friday))

        // Exact date & recurring MM-dd
        assertTrue(DateRuleMatcher.matchesRaw("DATE", "2026-12-25", friday))
        assertTrue(DateRuleMatcher.matchesRaw("DATE", "25/12/2026", friday))
        assertTrue(DateRuleMatcher.matchesRaw("DATE", "12-25", friday))
        assertFalse(DateRuleMatcher.matchesRaw("DATE", "2025-12-25", friday))
    }

    @Test
    fun evaluatesCompoundTimeScheduleAndDateConditionViaBooleanEvaluator() {
        val timeCond = TriggerCondition(
            triggerType = TriggerApiType.TIME_SCHEDULE,
            matchMode = MatchMode.EXACT,
            params = mapOf("pattern" to "08:00"),
            joinOpWithPrevious = LogicalOp.AND
        )
        val fridayOnlyCond = TriggerCondition(
            triggerType = TriggerApiType.DATE_WEEKDAY_MONTH,
            matchMode = MatchMode.EXACT,
            params = mapOf("pattern" to "WEEKDAY", "secondary" to "FRI"),
            joinOpWithPrevious = LogicalOp.AND
        )

        var simulatedDate = LocalDate.of(2026, 12, 25) // Friday
        val delegate = object : ConditionStateDelegate {
            override fun checkLiveState(condition: TriggerCondition): Boolean = when (condition.triggerType) {
                TriggerApiType.DATE_WEEKDAY_MONTH -> DateRuleMatcher.matches(condition, simulatedDate)
                else -> false
            }
            override fun hasRecentMatchingEvent(condition: TriggerCondition, windowMs: Long): TriggerEvent? = null
        }

        val alarmEvent = TriggerEvent(TriggerApiType.TIME_SCHEDULE, primaryValue = "08:00")
        assertTrue(BooleanEvaluator.evaluateConditions(listOf(timeCond, fridayOnlyCond), alarmEvent, delegate).matched)

        simulatedDate = LocalDate.of(2026, 12, 27) // Sunday
        assertFalse(BooleanEvaluator.evaluateConditions(listOf(timeCond, fridayOnlyCond), alarmEvent, delegate).matched)

        // Direct DATE_WEEKDAY_MONTH event dispatch with iso_date var
        val standaloneEvent = TriggerEvent(
            type = TriggerApiType.DATE_WEEKDAY_MONTH,
            primaryValue = "2026-12-25",
            vars = mapOf("iso_date" to "2026-12-25")
        )
        assertTrue(BooleanEvaluator.evaluateConditions(listOf(fridayOnlyCond), standaloneEvent, delegate).matched)
    }

    @Test
    fun parsesAndFormatsUnifiedWeekdaySelectionsForCheckboxes() {
        val mwf = DateRuleMatcher.parseSelectedWeekdays("WEEKDAY", "fri, Monday , wed")
        assertTrue(mwf.contains(java.time.DayOfWeek.MONDAY))
        assertTrue(mwf.contains(java.time.DayOfWeek.WEDNESDAY))
        assertTrue(mwf.contains(java.time.DayOfWeek.FRIDAY))
        assertFalse(mwf.contains(java.time.DayOfWeek.SUNDAY))
        org.junit.Assert.assertEquals("MON,WED,FRI", DateRuleMatcher.formatWeekdays(mwf))

        val legacyWeekdays = DateRuleMatcher.parseSelectedWeekdays("WEEKDAYS", "")
        org.junit.Assert.assertEquals("MON,TUE,WED,THU,FRI", DateRuleMatcher.formatWeekdays(legacyWeekdays))

        val legacyWeekends = DateRuleMatcher.parseSelectedWeekdays("WEEKENDS", "")
        org.junit.Assert.assertEquals("SAT,SUN", DateRuleMatcher.formatWeekdays(legacyWeekends))
    }

    @Test
    fun parsesAndFormatsMonthSelectionsForCheckboxes() {
        val months = DateRuleMatcher.parseSelectedMonths("12, june , Jan, sept")
        assertTrue(months.contains(java.time.Month.JANUARY))
        assertTrue(months.contains(java.time.Month.JUNE))
        assertTrue(months.contains(java.time.Month.SEPTEMBER))
        assertTrue(months.contains(java.time.Month.DECEMBER))
        assertFalse(months.contains(java.time.Month.MARCH))
        org.junit.Assert.assertEquals("JAN,JUN,SEP,DEC", DateRuleMatcher.formatMonths(months))

        val formatted = DateRuleMatcher.formatMonths(months)
        assertTrue(DateRuleMatcher.matchesRaw("MONTH", formatted, LocalDate.of(2026, 9, 10)))
        assertFalse(DateRuleMatcher.matchesRaw("MONTH", formatted, LocalDate.of(2026, 10, 10)))
    }
}
