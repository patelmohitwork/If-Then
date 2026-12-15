package work.mohitpatel.ifthen.engine

import work.mohitpatel.ifthen.data.model.MatchMode

object WildcardMatcher {

    data class MatchResult(
        val matched: Boolean,
        val captures: List<String> = emptyList()
    )

    fun matchText(
        pattern: String,
        input: String,
        mode: MatchMode,
        ignoreCase: Boolean = true
    ): MatchResult {
        if (mode == MatchMode.ANY) {
            return MatchResult(true)
        }
        val cleanPattern = pattern.trim()
        if (cleanPattern.isEmpty() || cleanPattern == "*") {
            return MatchResult(true, if (cleanPattern == "*") listOf(input) else emptyList())
        }

        return when (mode) {
            MatchMode.WILDCARD -> {
                val regex = wildcardToRegex(cleanPattern, ignoreCase)
                val match = regex.matchEntire(input)
                if (match != null) {
                    MatchResult(true, match.groupValues.drop(1))
                } else {
                    MatchResult(false)
                }
            }
            MatchMode.CONTAINS -> {
                MatchResult(input.contains(cleanPattern, ignoreCase = ignoreCase))
            }
            MatchMode.EXACT -> {
                MatchResult(input.equals(cleanPattern, ignoreCase = ignoreCase))
            }
            MatchMode.STARTS_WITH -> {
                MatchResult(input.startsWith(cleanPattern, ignoreCase = ignoreCase))
            }
            MatchMode.REGEX -> {
                try {
                    val options = buildSet {
                        add(RegexOption.DOT_MATCHES_ALL)
                        if (ignoreCase) add(RegexOption.IGNORE_CASE)
                    }
                    val regex = Regex(cleanPattern, options)
                    val match = regex.find(input)
                    if (match != null) {
                        MatchResult(true, match.groupValues.drop(1))
                    } else {
                        MatchResult(false)
                    }
                } catch (_: IllegalArgumentException) {
                    MatchResult(false)
                }
            }
            MatchMode.NUMERIC_LT,
            MatchMode.NUMERIC_LE,
            MatchMode.NUMERIC_EQ,
            MatchMode.NUMERIC_GE,
            MatchMode.NUMERIC_GT -> {
                val inputNum = input.toDoubleOrNull() ?: return MatchResult(false)
                MatchResult(matchNumeric(cleanPattern, inputNum, mode))
            }
            MatchMode.ANY -> MatchResult(true)
        }
    }

    fun matchNumeric(pattern: String, value: Double, mode: MatchMode): Boolean {
        val target = pattern.trim().toDoubleOrNull() ?: return false
        return when (mode) {
            MatchMode.NUMERIC_LT -> value < target
            MatchMode.NUMERIC_LE -> value <= target
            MatchMode.NUMERIC_EQ -> kotlin.math.abs(value - target) < 0.0001
            MatchMode.NUMERIC_GE -> value >= target
            MatchMode.NUMERIC_GT -> value > target
            else -> value == target
        }
    }

    fun wildcardToRegex(wildcard: String, ignoreCase: Boolean = true): Regex {
        val sb = StringBuilder("^")
        var i = 0
        while (i < wildcard.length) {
            when (val ch = wildcard[i]) {
                '*' -> sb.append("(.*?)")
                '?' -> sb.append("(.)")
                '\\', '.', '+', '(', ')', '[', ']', '{', '}', '^', '$', '|' -> {
                    sb.append('\\').append(ch)
                }
                else -> sb.append(ch)
            }
            i++
        }
        sb.append('$')
        val options = buildSet {
            add(RegexOption.DOT_MATCHES_ALL)
            if (ignoreCase) add(RegexOption.IGNORE_CASE)
        }
        return Regex(sb.toString(), options)
    }
}
