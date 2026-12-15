package work.mohitpatel.ifthen.engine

import work.mohitpatel.ifthen.data.catalog.ApiCatalog
import work.mohitpatel.ifthen.data.model.Rule
import work.mohitpatel.ifthen.data.model.TriggerApiType

/**
 * Compact O(1) lookup index of enabled rules grouped by TriggerApiType.
 * Smart pruning: when an AND-clause pairs an event trigger (e.g., SMS_RECEIVED)
 * with live-checkable state triggers (e.g., BATTERY_LEVEL, SCREEN_STATE),
 * only the event trigger needs a registered listener/index entry — state checks run on-demand.
 */
class ActiveRuleIndex {

    @Volatile
    private var byTrigger: Map<TriggerApiType, List<Rule>> = emptyMap()

    @Volatile
    private var activeTypes: Set<TriggerApiType> = emptySet()

    fun rebuild(allRules: List<Rule>) {
        val map = LinkedHashMap<TriggerApiType, MutableList<Rule>>()
        val types = LinkedHashSet<TriggerApiType>()

        for (rule in allRules) {
            if (!rule.enabled || rule.conditions.isEmpty()) continue
            val registeredForRule = LinkedHashSet<TriggerApiType>()
            val clauses = BooleanEvaluator.splitIntoAndClauses(rule.conditions)
            for (clause in clauses) {
                val eventTriggers = clause.filter { !ApiCatalog.triggerSpec(it.triggerType).supportsLiveStateCheck }
                val targets = if (eventTriggers.isNotEmpty()) eventTriggers else clause
                for (cond in targets) {
                    registeredForRule.add(cond.triggerType)
                }
            }
            for (t in registeredForRule) {
                types.add(t)
                map.getOrPut(t) { ArrayList() }.add(rule)
            }
        }
        byTrigger = map
        activeTypes = types
    }

    fun rulesFor(type: TriggerApiType): List<Rule> = byTrigger[type].orEmpty()

    fun activeTriggerTypes(): Set<TriggerApiType> = activeTypes

    fun hasTrigger(type: TriggerApiType): Boolean = activeTypes.contains(type)

    fun requiresContinuousService(): Boolean =
        activeTypes.any { ApiCatalog.triggerSpec(it).requiresContinuousService }
}
