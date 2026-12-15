package work.mohitpatel.ifthen

import work.mohitpatel.ifthen.data.model.MatchMode
import work.mohitpatel.ifthen.engine.WildcardMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WildcardMatcherTest {

    @Test
    fun globWildcardMatchesAndExtractsCaptures() {
        val res = WildcardMatcher.matchText("FIND * NOW ?", "find phone now 1", MatchMode.WILDCARD)
        assertTrue(res.matched)
        assertEquals(listOf("phone", "1"), res.captures)
    }

    @Test
    fun globWildcardEscapesRegexSpecialChars() {
        val res = WildcardMatcher.matchText("PIN+123.*", "pin+123.abc", MatchMode.WILDCARD)
        assertTrue(res.matched)
        assertFalse(WildcardMatcher.matchText("PIN+123.*", "pin123abc", MatchMode.WILDCARD).matched)
    }

    @Test
    fun numericComparisonsWorkAccurately() {
        assertTrue(WildcardMatcher.matchNumeric("15", 10.0, MatchMode.NUMERIC_LT))
        assertTrue(WildcardMatcher.matchNumeric("15", 15.0, MatchMode.NUMERIC_LE))
        assertFalse(WildcardMatcher.matchNumeric("15", 20.0, MatchMode.NUMERIC_LE))
        assertTrue(WildcardMatcher.matchNumeric("2.4", 2.6, MatchMode.NUMERIC_GE))
    }
}
