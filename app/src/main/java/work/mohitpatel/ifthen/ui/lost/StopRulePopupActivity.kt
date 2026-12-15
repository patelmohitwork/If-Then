package work.mohitpatel.ifthen.ui.lost

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.google.android.material.textfield.TextInputLayout
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.databinding.ActivityStopRulePopupBinding
import work.mohitpatel.ifthen.engine.StopRuleVerifier

class StopRulePopupActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStopRulePopupBinding
    private lateinit var app: IfThenApp
    private var ruleId: String = ""
    private var ruleName: String = "Active Rule"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        binding = ActivityStopRulePopupBinding.inflate(layoutInflater)
        setContentView(binding.root)
        app = application as IfThenApp

        bindIntent(intent)
        setupButtons()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        bindIntent(intent)
    }

    private fun bindIntent(intent: Intent) {
        ruleId = intent.getStringExtra(EXTRA_RULE_ID).orEmpty()
        val resolvedName = ruleId.takeIf { it.isNotBlank() }?.let { app.repository.getRule(it)?.name }
        ruleName = resolvedName ?: intent.getStringExtra(EXTRA_RULE_NAME).orEmpty().ifBlank { "Automation Rule" }

        binding.tvStopPopupTitle.text = "Stop & Pause Rule"
        binding.tvStopRuleName.text = "Rule \"$ruleName\" is running"
        binding.tilStopVerify.error = null
        binding.etStopVerify.setText("")

        val sec = app.securityManager
        val hasAppPw = sec.hasPin()
        val hasTriggerPw = sec.hasTriggerPassword()
        val hasBio = sec.isBiometricEnabled && BiometricManager.from(this)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

        if (StopRuleVerifier.requiresPassword(hasAppPw, hasTriggerPw, hasBio)) {
            binding.tvStopInstruction.text =
                "Enter your password to stop \"$ruleName\" and pause the rule."
            binding.tilStopVerify.hint = when {
                hasAppPw && hasTriggerPw -> "App Password or Trigger Password"
                hasAppPw -> "App Password"
                hasTriggerPw -> "Trigger Password"
                else -> "Security Password"
            }
            binding.tilStopVerify.endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
            binding.etStopVerify.inputType =
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            binding.btnStopBiometric.visibility = if (hasBio) View.VISIBLE else View.GONE
        } else {
            binding.tvStopInstruction.text =
                "No password is set. Type STOP below to stop \"$ruleName\" and pause the rule."
            binding.tilStopVerify.hint = "Type STOP"
            binding.tilStopVerify.endIconMode = TextInputLayout.END_ICON_NONE
            binding.etStopVerify.inputType = InputType.TYPE_CLASS_TEXT
            binding.btnStopBiometric.visibility = View.GONE
        }
    }

    private fun setupButtons() {
        binding.btnCancelStop.setOnClickListener { finish() }

        binding.btnStopBiometric.setOnClickListener {
            val executor = ContextCompat.getMainExecutor(this)
            val prompt = BiometricPrompt(
                this,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        performStopAndPause()
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Stop & Pause \"$ruleName\"")
                .setSubtitle("Authenticate to stop and pause this rule")
                .setNegativeButtonText("Use Password")
                .build()
            prompt.authenticate(info)
        }

        binding.btnConfirmStop.setOnClickListener {
            val sec = app.securityManager
            val input = binding.etStopVerify.text?.toString().orEmpty()
            val hasAppPw = sec.hasPin()
            val hasTriggerPw = sec.hasTriggerPassword()
            val valid = StopRuleVerifier.verify(
                input = input,
                hasAppPassword = hasAppPw,
                appPasswordVerifier = { sec.verifyPin(it) },
                triggerPassword = sec.getTriggerPassword()
            )
            if (valid) {
                performStopAndPause()
            } else {
                binding.tilStopVerify.error = if (hasAppPw || hasTriggerPw) {
                    "Incorrect password"
                } else {
                    "Write STOP to confirm"
                }
            }
        }
    }

    private fun performStopAndPause() {
        app.evaluator.stopAndPauseRule(ruleId, ruleName)
        Toast.makeText(this, "Stopped & paused \"$ruleName\"", Toast.LENGTH_SHORT).show()
        finish()
    }

    companion object {
        const val EXTRA_RULE_ID = "extra_stop_rule_id"
        const val EXTRA_RULE_NAME = "extra_stop_rule_name"
    }
}
