package work.mohitpatel.ifthen.engine

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.data.security.AppSecurityManager
import java.security.MessageDigest

enum class SimCheckOutcome {
    INITIALIZED,
    UNCHANGED,
    SWAPPED,
    UNAVAILABLE
}

data class SimSwapEvaluation(
    val outcome: SimCheckOutcome,
    val newHash: String = "",
    val previousSummary: String = "",
    val currentSummary: String = ""
)

object SimSwapDetector {

    fun computeFingerprint(slots: List<String>, salt: String): String {
        val canonical = slots.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString("|")
        val bytes = MessageDigest.getInstance("SHA-256").digest("$salt:$canonical".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun evaluateFingerprintChange(
        savedHash: String,
        savedSummary: String,
        currentSlots: List<String>,
        currentSummary: String,
        salt: String
    ): SimSwapEvaluation {
        if (currentSlots.isEmpty()) return SimSwapEvaluation(SimCheckOutcome.UNAVAILABLE)
        val newHash = computeFingerprint(currentSlots, salt)
        return when {
            savedHash.isBlank() -> SimSwapEvaluation(
                outcome = SimCheckOutcome.INITIALIZED,
                newHash = newHash,
                previousSummary = "",
                currentSummary = currentSummary
            )
            savedHash == newHash -> SimSwapEvaluation(
                outcome = SimCheckOutcome.UNCHANGED,
                newHash = newHash,
                previousSummary = savedSummary,
                currentSummary = currentSummary
            )
            else -> SimSwapEvaluation(
                outcome = SimCheckOutcome.SWAPPED,
                newHash = newHash,
                previousSummary = savedSummary,
                currentSummary = currentSummary
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun readActiveSimSlots(context: Context): Pair<List<String>, String> {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return emptyList<String>() to ""

        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return emptyList<String>() to ""
        if (tm.simState != TelephonyManager.SIM_STATE_READY) {
            return emptyList<String>() to ""
        }

        val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
        val subs = runCatching { sm?.activeSubscriptionInfoList }.getOrNull().orEmpty()
        if (subs.isNotEmpty()) {
            val slots = ArrayList<String>(subs.size)
            val labels = ArrayList<String>(subs.size)
            for (info in subs) {
                @Suppress("DEPRECATION")
                val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.mccString.orEmpty() else info.mcc.toString()
                @Suppress("DEPRECATION")
                val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.mncString.orEmpty() else info.mnc.toString()
                val carrier = info.carrierName?.toString().orEmpty().ifBlank { "Carrier" }
                slots.add("sub=${info.subscriptionId}:slot=${info.simSlotIndex}:mcc=$mcc:mnc=$mnc:op=$carrier")
                labels.add("$carrier ($mcc-$mnc, Slot ${info.simSlotIndex + 1})")
            }
            return slots to labels.joinToString(", ")
        }

        val opCode = tm.simOperator.orEmpty()
        val opName = tm.simOperatorName.orEmpty().ifBlank { "SIM" }
        if (opCode.isBlank() && opName == "SIM") return emptyList<String>() to ""
        return listOf("op=$opCode:name=$opName") to "$opName ($opCode)"
    }

    fun ensureBaselineOrDetectSwap(
        context: Context,
        securityManager: AppSecurityManager
    ): SimSwapEvaluation {
        val (slots, summary) = readActiveSimSlots(context)
        val salt = securityManager.getOrCreateSimSalt()
        val eval = evaluateFingerprintChange(
            savedHash = securityManager.simFingerprintHash,
            savedSummary = securityManager.simOperatorSummary,
            currentSlots = slots,
            currentSummary = summary,
            salt = salt
        )
        if (eval.outcome == SimCheckOutcome.INITIALIZED || eval.outcome == SimCheckOutcome.SWAPPED) {
            securityManager.simFingerprintHash = eval.newHash
            securityManager.simOperatorSummary = eval.currentSummary
        }
        return eval
    }

    fun checkAndDispatchIfSwapped(
        app: IfThenApp,
        allowServiceLaunch: Boolean = true,
        onDone: (() -> Unit)? = null
    ): Boolean {
        val eval = ensureBaselineOrDetectSwap(app, app.securityManager)
        if (eval.outcome == SimCheckOutcome.SWAPPED && app.activeIndex.hasTrigger(TriggerApiType.SIM_SWAPPED)) {
            val prev = eval.previousSummary.ifBlank { "Previous SIM" }
            val curr = eval.currentSummary.ifBlank { "New SIM" }
            val desc = "SIM changed: $prev -> $curr"
            val event = TriggerEvent(
                type = TriggerApiType.SIM_SWAPPED,
                primaryValue = desc,
                secondaryValue = curr,
                vars = mapOf(
                    "message" to desc,
                    "title" to "SIM Card Swapped",
                    "sender" to curr
                )
            )
            app.evaluator.dispatchEvent(event, allowServiceLaunch = allowServiceLaunch) {
                onDone?.invoke()
            }
            return true
        }
        onDone?.invoke()
        return false
    }
}
