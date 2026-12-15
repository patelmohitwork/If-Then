package work.mohitpatel.ifthen.ui.editor

import android.content.Context
import android.view.LayoutInflater
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.catalog.ActionApiSpec
import work.mohitpatel.ifthen.data.catalog.ApiDocs
import work.mohitpatel.ifthen.data.catalog.TriggerApiSpec
import work.mohitpatel.ifthen.databinding.DialogApiInfoBinding

object ApiInfoDialog {

    fun showTrigger(context: Context, spec: TriggerApiSpec) {
        val doc = ApiDocs.forTrigger(spec)
        showCustom(
            context = context,
            iconRes = spec.iconRes,
            title = spec.title,
            badgeText = "IF Trigger • ${spec.category.label}",
            isThen = false,
            whatItDoes = doc.whatItDoes,
            howCalled = doc.howItIsCalled,
            howToUse = doc.howToUse
        )
    }

    fun showAction(context: Context, spec: ActionApiSpec) {
        val doc = ApiDocs.forAction(spec)
        showCustom(
            context = context,
            iconRes = spec.iconRes,
            title = spec.title,
            badgeText = "THEN Action • ${spec.category.label}",
            isThen = true,
            whatItDoes = doc.whatItDoes,
            howCalled = doc.howItIsCalled,
            howToUse = doc.howToUse
        )
    }

    fun showIfSectionInfo(context: Context) {
        showCustom(
            context = context,
            iconRes = R.drawable.ic_bolt,
            title = "How IF Triggers Work",
            badgeText = "IF Block Guide",
            isThen = false,
            whatItDoes = "The IF block defines WHEN your rule activates. You can add one trigger or combine multiple triggers using AND / OR pills.",
            howCalled = "Event triggers (SMS, Calls, Boot, Alarms) wake the app via Android BroadcastReceivers with no persistent foreground service running while idle. Paired AND conditions (Battery, Screen, Wi-Fi, Time) are checked on-demand.",
            howToUse = "1. Pick an API from the IF list below.\n2. Choose Match Mode (Wildcard * / ?, Contains, Exact, Regex, or Numeric).\n3. Tap the green AND / amber OR pill between multiple conditions to switch logic."
        )
    }

    fun showThenSectionInfo(context: Context) {
        showCustom(
            context = context,
            iconRes = R.drawable.ic_play,
            title = "How THEN Actions, Loops & OR Fallbacks Work",
            badgeText = "THEN Block Guide",
            isThen = true,
            whatItDoes = "The THEN block runs Android actions in sequence (#1, #2, #3...) whenever your IF block matches and passes any Trigger Password check.",
            howCalled = "Short-lived ActionExecutionService / coroutines run each action safely on Android 8–16, releasing GPS, Camera Torch, MediaPlayer, and TTS immediately afterward.",
            howToUse = "• AND (Also run): Always executes alongside the previous step.\n• OR (Fallback): Runs ONLY if the previous action failed (e.g. Webhook OR Send SMS).\n• FOR Loop / Repeat (×N): Add 'FOR Loop' or set 'Times (1–100)' inside any action to run it multiple times.\n• Wildcards: Insert {sender}, {maps_link}, {lat}, {lng}, {battery}, {loop_index}."
        )
    }

    private fun showCustom(
        context: Context,
        iconRes: Int,
        title: String,
        badgeText: String,
        isThen: Boolean,
        whatItDoes: String,
        howCalled: String,
        howToUse: String
    ) {
        val dialog = BottomSheetDialog(context)
        val binding = DialogApiInfoBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        binding.ivInfoIcon.setImageResource(iconRes)
        binding.ivInfoIcon.setColorFilter(
            ContextCompat.getColor(context, if (isThen) R.color.then_badge_text else R.color.primary_blue)
        )
        binding.tvInfoTitle.text = title
        binding.tvInfoBadge.text = badgeText
        binding.tvInfoBadge.setBackgroundResource(if (isThen) R.drawable.bg_pill_then else R.drawable.bg_pill_if)
        binding.tvInfoBadge.setTextColor(
            ContextCompat.getColor(context, if (isThen) R.color.then_badge_text else R.color.if_badge_text)
        )

        binding.tvInfoWhat.text = whatItDoes
        binding.tvInfoHowCalled.text = howCalled
        binding.tvInfoHowToUse.text = howToUse

        binding.btnCloseInfo.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }
}
