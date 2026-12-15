package work.mohitpatel.ifthen.data

import android.content.ContentValues
import work.mohitpatel.ifthen.data.db.IfThenDatabaseHelper
import work.mohitpatel.ifthen.data.model.ExecutionLog
import work.mohitpatel.ifthen.data.model.Rule
import work.mohitpatel.ifthen.data.model.RuleJsonSerializer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class RuleRepository(
    private val dbHelper: IfThenDatabaseHelper,
    private val onRulesChanged: (List<Rule>) -> Unit
) {
    private val lock = Any()
    private val _rules = MutableStateFlow<List<Rule>>(emptyList())
    val rules: StateFlow<List<Rule>> = _rules.asStateFlow()

    private val _logs = MutableStateFlow<List<ExecutionLog>>(emptyList())
    val logs: StateFlow<List<ExecutionLog>> = _logs.asStateFlow()

    init {
        reloadAll()
    }

    fun reloadAll() {
        synchronized(lock) {
            val loadedRules = queryRulesLocked()
            val loadedLogs = queryLogsLocked()
            _rules.value = loadedRules
            _logs.value = loadedLogs
            onRulesChanged(loadedRules)
        }
    }

    fun getRule(id: String): Rule? = _rules.value.firstOrNull { it.id == id }

    fun saveRule(rule: Rule) {
        synchronized(lock) {
            val db = dbHelper.writableDatabase
            val now = System.currentTimeMillis()
            val updated = rule.copy(updatedAt = now)
            val cv = ContentValues().apply {
                put("id", updated.id)
                put("name", updated.name)
                put("enabled", if (updated.enabled) 1 else 0)
                put("cooldown_sec", updated.cooldownSec)
                put("last_triggered_at", updated.lastTriggeredAt)
                put("require_trigger_password", if (updated.requireTriggerPassword) 1 else 0)
                put("conditions_json", RuleJsonSerializer.conditionsToJson(updated.conditions))
                put("actions_json", RuleJsonSerializer.actionsToJson(updated.actions))
                put("created_at", updated.createdAt)
                put("updated_at", updated.updatedAt)
            }
            db.insertWithOnConflict("rules", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
            val list = queryRulesLocked()
            _rules.value = list
            onRulesChanged(list)
        }
    }

    fun setRuleEnabled(ruleId: String, enabled: Boolean) {
        synchronized(lock) {
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply {
                put("enabled", if (enabled) 1 else 0)
                put("updated_at", System.currentTimeMillis())
            }
            db.update("rules", cv, "id=?", arrayOf(ruleId))
            val list = queryRulesLocked()
            _rules.value = list
            onRulesChanged(list)
        }
    }

    fun deleteRule(ruleId: String) {
        synchronized(lock) {
            val db = dbHelper.writableDatabase
            db.delete("rules", "id=?", arrayOf(ruleId))
            val list = queryRulesLocked()
            _rules.value = list
            onRulesChanged(list)
        }
    }

    fun markTriggered(ruleId: String, timestamp: Long) {
        synchronized(lock) {
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply {
                put("last_triggered_at", timestamp)
            }
            db.update("rules", cv, "id=?", arrayOf(ruleId))
            val list = queryRulesLocked()
            _rules.value = list
        }
    }

    fun appendLog(log: ExecutionLog) {
        synchronized(lock) {
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply {
                put("rule_id", log.ruleId)
                put("rule_name", log.ruleName)
                put("trigger_summary", log.triggerSummary)
                put("actions_summary", log.actionsSummary)
                put("success", if (log.success) 1 else 0)
                put("detail", log.detail)
                put("executed_at", log.executedAt)
            }
            db.insert("execution_logs", null, cv)
            db.execSQL(
                "DELETE FROM execution_logs WHERE id NOT IN (SELECT id FROM execution_logs ORDER BY executed_at DESC LIMIT 200)"
            )
            _logs.value = queryLogsLocked()
        }
    }

    fun clearLogs() {
        synchronized(lock) {
            dbHelper.writableDatabase.delete("execution_logs", null, null)
            _logs.value = emptyList()
        }
    }

    fun importRules(imported: List<Rule>): Int {
        synchronized(lock) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                for (r in imported) {
                    val cv = ContentValues().apply {
                        put("id", r.id)
                        put("name", r.name)
                        put("enabled", if (r.enabled) 1 else 0)
                        put("cooldown_sec", r.cooldownSec)
                        put("last_triggered_at", r.lastTriggeredAt)
                        put("require_trigger_password", if (r.requireTriggerPassword) 1 else 0)
                        put("conditions_json", RuleJsonSerializer.conditionsToJson(r.conditions))
                        put("actions_json", RuleJsonSerializer.actionsToJson(r.actions))
                        put("created_at", r.createdAt)
                        put("updated_at", System.currentTimeMillis())
                    }
                    db.insertWithOnConflict("rules", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            val list = queryRulesLocked()
            _rules.value = list
            onRulesChanged(list)
            return imported.size
        }
    }

    private fun queryRulesLocked(): List<Rule> {
        val db = dbHelper.readableDatabase
        val result = ArrayList<Rule>()
        db.rawQuery(
            "SELECT id, name, enabled, cooldown_sec, last_triggered_at, require_trigger_password, conditions_json, actions_json, created_at, updated_at FROM rules ORDER BY updated_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    Rule(
                        id = c.getString(0),
                        name = c.getString(1),
                        enabled = c.getInt(2) == 1,
                        cooldownSec = c.getInt(3),
                        lastTriggeredAt = c.getLong(4),
                        requireTriggerPassword = c.getInt(5) == 1,
                        conditions = RuleJsonSerializer.conditionsFromJson(c.getString(6)),
                        actions = RuleJsonSerializer.actionsFromJson(c.getString(7)),
                        createdAt = c.getLong(8),
                        updatedAt = c.getLong(9)
                    )
                )
            }
        }
        return result
    }

    private fun queryLogsLocked(): List<ExecutionLog> {
        val db = dbHelper.readableDatabase
        val result = ArrayList<ExecutionLog>()
        db.rawQuery(
            "SELECT id, rule_id, rule_name, trigger_summary, actions_summary, success, detail, executed_at FROM execution_logs ORDER BY executed_at DESC LIMIT 200",
            null
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    ExecutionLog(
                        id = c.getLong(0),
                        ruleId = c.getString(1),
                        ruleName = c.getString(2),
                        triggerSummary = c.getString(3),
                        actionsSummary = c.getString(4),
                        success = c.getInt(5) == 1,
                        detail = c.getString(6),
                        executedAt = c.getLong(7)
                    )
                )
            }
        }
        return result
    }
}
