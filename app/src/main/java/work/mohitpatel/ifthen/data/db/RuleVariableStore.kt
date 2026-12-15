package work.mohitpatel.ifthen.data.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import work.mohitpatel.ifthen.data.model.MatchMode
import work.mohitpatel.ifthen.data.model.TriggerCondition
import work.mohitpatel.ifthen.engine.WildcardMatcher

interface RuleVariableDelegate {
    fun getVariable(key: String): String?
    fun setVariable(key: String, value: String)
    fun allVariables(): Map<String, String>
}

object RuleVariableMatcher {
    fun matchesCondition(condition: TriggerCondition, actualValue: String?): Boolean {
        val expected = condition.primaryPattern()
        val actual = actualValue.orEmpty()
        return when (condition.matchMode) {
            MatchMode.NUMERIC_LT,
            MatchMode.NUMERIC_LE,
            MatchMode.NUMERIC_EQ,
            MatchMode.NUMERIC_GE,
            MatchMode.NUMERIC_GT -> {
                val num = actual.toDoubleOrNull() ?: return false
                WildcardMatcher.matchNumeric(expected, num, condition.matchMode)
            }
            else -> WildcardMatcher.matchText(expected, actual, condition.matchMode).matched
        }
    }
}

class RuleVariableStore(private val dbHelper: IfThenDatabaseHelper) : RuleVariableDelegate {

    private val lock = Any()

    override fun getVariable(key: String): String? {
        val clean = key.trim()
        if (clean.isEmpty()) return null
        synchronized(lock) {
            val db = dbHelper.readableDatabase
            db.rawQuery(
                "SELECT var_value FROM rule_variables WHERE var_key=? LIMIT 1",
                arrayOf(clean)
            ).use { c ->
                return if (c.moveToFirst()) c.getString(0) else null
            }
        }
    }

    override fun setVariable(key: String, value: String) {
        val clean = key.trim()
        if (clean.isEmpty()) return
        synchronized(lock) {
            val db = dbHelper.writableDatabase
            if (value.isEmpty()) {
                db.delete("rule_variables", "var_key=?", arrayOf(clean))
            } else {
                val cv = ContentValues().apply {
                    put("var_key", clean)
                    put("var_value", value)
                    put("updated_at", System.currentTimeMillis())
                }
                db.insertWithOnConflict("rule_variables", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
        }
    }

    override fun allVariables(): Map<String, String> {
        synchronized(lock) {
            val map = LinkedHashMap<String, String>()
            val db = dbHelper.readableDatabase
            db.rawQuery(
                "SELECT var_key, var_value FROM rule_variables ORDER BY var_key ASC",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    map[c.getString(0)] = c.getString(1)
                }
            }
            return map
        }
    }
}
