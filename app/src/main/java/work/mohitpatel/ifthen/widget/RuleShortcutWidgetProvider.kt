package work.mohitpatel.ifthen.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import android.widget.Toast
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.catalog.ApiCatalog

class RuleShortcutWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (widgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, widgetId)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = prefs(context).edit()
        for (id in appWidgetIds) {
            prefs.remove("$KEY_PREFIX$id")
        }
        prefs.apply()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_RUN_WIDGET_RULE -> {
                val widgetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID
                )
                val ruleId = intent.getStringExtra(EXTRA_RULE_ID)
                    ?: getBoundRuleId(context, widgetId)
                    ?: return
                val app = context.applicationContext as? IfThenApp ?: return
                val rule = app.repository.getRule(ruleId)
                if (rule == null) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(context, "Linked rule was deleted", Toast.LENGTH_SHORT).show()
                    }
                    return
                }
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(context, "Running \"${rule.name}\"...", Toast.LENGTH_SHORT).show()
                }
                val pending = goAsync()
                app.evaluator.executeRuleManual(rule, sourceLabel = "Widget Tap") {
                    runCatching { pending.finish() }
                }
            }
            ACTION_WIDGET_PINNED -> {
                val widgetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID
                )
                val ruleId = intent.getStringExtra(EXTRA_RULE_ID) ?: return
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    bindRuleToWidget(context, widgetId, ruleId)
                    updateWidget(context, AppWidgetManager.getInstance(context), widgetId)
                }
            }
        }
    }

    companion object {
        const val ACTION_RUN_WIDGET_RULE = "work.mohitpatel.ifthen.widget.ACTION_RUN_WIDGET_RULE"
        const val ACTION_WIDGET_PINNED = "work.mohitpatel.ifthen.widget.ACTION_WIDGET_PINNED"
        const val EXTRA_RULE_ID = "extra_rule_id"
        private const val PREFS_NAME = "ifthen_widget_prefs"
        private const val KEY_PREFIX = "widget_rule_"

        private fun prefs(context: Context) =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        fun bindRuleToWidget(context: Context, appWidgetId: Int, ruleId: String) {
            prefs(context).edit().putString("$KEY_PREFIX$appWidgetId", ruleId).apply()
        }

        fun getBoundRuleId(context: Context, appWidgetId: Int): String? {
            if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return null
            return prefs(context).getString("$KEY_PREFIX$appWidgetId", null)
        }

        fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val app = context.applicationContext as? IfThenApp
            val ruleId = getBoundRuleId(context, appWidgetId)
            val rule = if (ruleId != null) app?.repository?.getRule(ruleId) else null

            val views = RemoteViews(context.packageName, R.layout.widget_rule_shortcut)
            if (rule != null) {
                views.setTextViewText(R.id.tvWidgetRuleTitle, rule.name)
                val actionCount = rule.actions.size
                val subtitle = if (actionCount == 1) {
                    "Tap • ${ApiCatalog.actionSpec(rule.actions.first().actionType).title}"
                } else {
                    "Tap • $actionCount THEN actions"
                }
                views.setTextViewText(R.id.tvWidgetSubtitle, subtitle)

                val clickIntent = Intent(context, RuleShortcutWidgetProvider::class.java).apply {
                    action = ACTION_RUN_WIDGET_RULE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    putExtra(EXTRA_RULE_ID, rule.id)
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    appWidgetId + 10_000,
                    clickIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widgetRoot, pi)
            } else {
                views.setTextViewText(R.id.tvWidgetRuleTitle, "Tap to Link Rule")
                views.setTextViewText(R.id.tvWidgetSubtitle, "Not configured")
                val cfgIntent = Intent(context, RuleWidgetConfigureActivity::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val pi = PendingIntent.getActivity(
                    context,
                    appWidgetId + 20_000,
                    cfgIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widgetRoot, pi)
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun refreshAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RuleShortcutWidgetProvider::class.java))
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }

        fun requestPinRuleWidget(context: Context, ruleId: String): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, RuleShortcutWidgetProvider::class.java)
            val callbackIntent = Intent(context, RuleShortcutWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_PINNED
                putExtra(EXTRA_RULE_ID, ruleId)
            }
            val successCallback = PendingIntent.getBroadcast(
                context,
                (ruleId.hashCode() and 0x7FFFFFFF),
                callbackIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            return manager.requestPinAppWidget(provider, Bundle(), successCallback)
        }
    }
}
