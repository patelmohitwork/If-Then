package work.mohitpatel.ifthen.data

import work.mohitpatel.ifthen.data.model.Rule
import work.mohitpatel.ifthen.data.model.RuleJsonSerializer

object RuleBackupManager {
    fun exportJson(rules: List<Rule>): String = RuleJsonSerializer.rulesToJson(rules)
    fun parseJson(json: String): List<Rule> = RuleJsonSerializer.rulesFromJson(json)
}
