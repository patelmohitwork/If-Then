package work.mohitpatel.ifthen

import android.app.Application
import android.content.ComponentCallbacks2
import androidx.appcompat.app.AppCompatDelegate
import work.mohitpatel.ifthen.data.RuleRepository
import work.mohitpatel.ifthen.data.db.CellTowerStore
import work.mohitpatel.ifthen.data.db.IfThenDatabaseHelper
import work.mohitpatel.ifthen.data.db.RuleVariableStore
import work.mohitpatel.ifthen.data.security.AppSecurityManager
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.engine.ActionRunner
import work.mohitpatel.ifthen.engine.ActiveRuleIndex
import work.mohitpatel.ifthen.engine.CellTowerTriangulator
import work.mohitpatel.ifthen.engine.ConditionStateChecker
import work.mohitpatel.ifthen.engine.EngineCoordinator
import work.mohitpatel.ifthen.engine.RuleEvaluator
import work.mohitpatel.ifthen.engine.TriggerEvent
import work.mohitpatel.ifthen.widget.RuleShortcutWidgetProvider

class IfThenApp : Application() {

    val dbHelper: IfThenDatabaseHelper by lazy { IfThenDatabaseHelper(this) }
    val securityManager: AppSecurityManager by lazy { AppSecurityManager(this) }
    val towerStore: CellTowerStore by lazy { CellTowerStore(dbHelper) }
    val variableStore: RuleVariableStore by lazy { RuleVariableStore(dbHelper) }
    val activeIndex: ActiveRuleIndex by lazy { ActiveRuleIndex() }
    val stateChecker: ConditionStateChecker by lazy { ConditionStateChecker(this, variableStore) }

    val coordinator: EngineCoordinator by lazy {
        EngineCoordinator(this, securityManager, activeIndex)
    }

    val repository: RuleRepository by lazy {
        RuleRepository(dbHelper) { updatedRules ->
            coordinator.syncEngineState(updatedRules)
            runCatching { RuleShortcutWidgetProvider.refreshAllWidgets(this) }
        }
    }

    val triangulator: CellTowerTriangulator by lazy {
        CellTowerTriangulator(
            context = this,
            towerStore = towerStore,
            tokenProvider = { securityManager.cellApiToken },
            regionProvider = { securityManager.cellApiRegion }
        )
    }

    val actionRunner: ActionRunner by lazy {
        ActionRunner(this, stateChecker, triangulator, variableStore).apply {
            onVariableUpdated = { key, value ->
                evaluator.dispatchEvent(
                    TriggerEvent(
                        type = TriggerApiType.IF_VARIABLE,
                        primaryValue = value,
                        secondaryValue = key,
                        numericValue = value.toDoubleOrNull(),
                        vars = mapOf(
                            "var_key" to key,
                            "var_value" to value,
                            "message" to "$key=$value"
                        )
                    )
                )
            }
        }
    }

    val evaluator: RuleEvaluator by lazy {
        RuleEvaluator(
            context = this,
            repository = repository,
            securityManager = securityManager,
            activeIndex = activeIndex,
            stateChecker = stateChecker,
            actionRunner = actionRunner
        )
    }

    override fun onCreate() {
        super.onCreate()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        // Initialize index and sync active manifest components lazily
        repository
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            // Keep only compiled index; release transient database cursor caches if needed
            System.gc()
        }
    }
}
