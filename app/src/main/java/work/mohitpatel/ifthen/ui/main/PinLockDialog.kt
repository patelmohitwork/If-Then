package work.mohitpatel.ifthen.ui.main

import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import work.mohitpatel.ifthen.data.security.AppSecurityManager
import work.mohitpatel.ifthen.databinding.DialogPinLockBinding
import work.mohitpatel.ifthen.engine.TriggerPasswordVerifier

object PinLockDialog {

    fun showSetup(
        activity: FragmentActivity,
        security: AppSecurityManager,
        onSaved: (() -> Unit)? = null
    ) {
        val binding = DialogPinLockBinding.inflate(LayoutInflater.from(activity))
        binding.tvPinTitle.text = "App & Trigger Security"
        binding.layoutTriggerPwSection.visibility = View.VISIBLE
        binding.layoutTrustedSection.visibility = View.VISIBLE
        binding.tvAppLockSectionTitle.visibility = View.VISIBLE

        val hadAppPin = security.hasPin()
        val hadTriggerPw = security.hasTriggerPassword()
        val existingAppPin = security.getAppPin()

        binding.etTriggerPassword.setText(security.getTriggerPassword())
        binding.switchRequireOnIncoming.isChecked = security.requirePasswordOnIncomingTraffic
        binding.etTrustedContacts.setText(security.trustedContacts.joinToString(", "))
        binding.switchTrustedBypassPw.isChecked = security.allowTrustedBypassPassword
        binding.switchTrustedAutoBackup.isChecked = security.autoSendBackupToTrusted
        binding.etPin.setText(existingAppPin)
        if (hadAppPin && existingAppPin.isEmpty()) {
            binding.tilPin.hint = "App Password active (enter new to change)"
        }
        binding.switchBiometric.isChecked = security.isBiometricEnabled

        val canBio = BiometricManager.from(activity)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        binding.switchBiometric.visibility = if (canBio) View.VISIBLE else View.GONE

        fun refreshRemoveButtons() {
            binding.btnRemoveTriggerPassword.visibility =
                if (security.hasTriggerPassword()) View.VISIBLE else View.GONE
            binding.btnRemoveAppPassword.visibility =
                if (security.isAppLockActive()) View.VISIBLE else View.GONE
        }
        refreshRemoveButtons()

        binding.btnRemoveTriggerPassword.setOnClickListener {
            MaterialAlertDialogBuilder(activity)
                .setTitle("Remove Trigger Password?")
                .setMessage("Warning: If you remove the Trigger Password, anyone who sends SMS or notifications matching your rule keywords will be able to trigger your rules.\n\nRemove Trigger Password?")
                .setNegativeButton("Keep Password", null)
                .setPositiveButton("Yes, Remove") { _, _ ->
                    security.clearTriggerPassword()
                    binding.etTriggerPassword.setText("")
                    refreshRemoveButtons()
                    Toast.makeText(activity, "Trigger Password removed", Toast.LENGTH_SHORT).show()
                    onSaved?.invoke()
                }
                .show()
        }

        binding.btnRemoveAppPassword.setOnClickListener {
            MaterialAlertDialogBuilder(activity)
                .setTitle("Remove App Password?")
                .setMessage("Warning: If you remove the App Lock Password, anyone with your unlocked phone can open If Then, edit or delete rules, view your Trigger Password, and stop running alerts without authentication.\n\nAre you sure you want to remove the App Password?")
                .setNegativeButton("Keep Password", null)
                .setPositiveButton("Yes, Remove") { _, _ ->
                    security.clearPin()
                    binding.etPin.setText("")
                    binding.switchBiometric.isChecked = false
                    refreshRemoveButtons()
                    Toast.makeText(activity, "App Password removed", Toast.LENGTH_SHORT).show()
                    onSaved?.invoke()
                }
                .show()
        }

        val builder = MaterialAlertDialogBuilder(activity)
            .setView(binding.root)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save Security") { _, _ ->
                security.requirePasswordOnIncomingTraffic = binding.switchRequireOnIncoming.isChecked
                security.trustedContacts = TriggerPasswordVerifier.parseTrustedContacts(
                    binding.etTrustedContacts.text?.toString().orEmpty()
                )
                security.allowTrustedBypassPassword = binding.switchTrustedBypassPw.isChecked
                security.autoSendBackupToTrusted = binding.switchTrustedAutoBackup.isChecked

                val triggerPw = binding.etTriggerPassword.text?.toString().orEmpty().trim()
                val pinInput = binding.etPin.text?.toString().orEmpty().trim()

                val clearingTriggerPw = triggerPw.isBlank() && hadTriggerPw && security.hasTriggerPassword()
                if (triggerPw.isNotBlank()) {
                    security.setTriggerPassword(triggerPw)
                }

                if (pinInput.isNotEmpty()) {
                    if (pinInput.length < 4) {
                        Toast.makeText(activity, "App Password must be at least 4 characters", Toast.LENGTH_SHORT).show()
                    } else {
                        security.setPin(pinInput)
                        security.isBiometricEnabled = canBio && binding.switchBiometric.isChecked
                        if (!clearingTriggerPw) {
                            Toast.makeText(activity, "Security settings & App Password saved", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else if (hadAppPin && security.hasPin() && existingAppPin.isNotEmpty()) {
                    // User explicitly cleared an existing visible App Password -> ask before removing
                    MaterialAlertDialogBuilder(activity)
                        .setTitle("Remove App Password?")
                        .setMessage("You cleared the App Password field. Removing it lets anyone open If Then and view/stop rules without a password.\n\nRemove App Password?")
                        .setNegativeButton("Keep Previous Password") { _, _ ->
                            security.isBiometricEnabled = canBio && binding.switchBiometric.isChecked
                            onSaved?.invoke()
                        }
                        .setPositiveButton("Yes, Remove") { _, _ ->
                            security.clearPin()
                            Toast.makeText(activity, "App Password removed", Toast.LENGTH_SHORT).show()
                            onSaved?.invoke()
                        }
                        .show()
                } else if (security.hasPin()) {
                    security.isBiometricEnabled = canBio && binding.switchBiometric.isChecked
                }

                if (clearingTriggerPw) {
                    MaterialAlertDialogBuilder(activity)
                        .setTitle("Remove Trigger Password?")
                        .setMessage("Warning: Removing your Trigger Password allows any SMS/notification matching your keywords to trigger rules.\n\nRemove Trigger Password?")
                        .setNegativeButton("Keep Trigger Password", null)
                        .setPositiveButton("Yes, Remove") { _, _ ->
                            security.clearTriggerPassword()
                            Toast.makeText(activity, "Trigger Password removed", Toast.LENGTH_SHORT).show()
                            onSaved?.invoke()
                        }
                        .show()
                }
                onSaved?.invoke()
            }

        if (security.isAppLockActive() || security.hasTriggerPassword() || security.trustedContacts.isNotEmpty()) {
            builder.setNeutralButton("Clear All") { _, _ ->
                MaterialAlertDialogBuilder(activity)
                    .setTitle("Clear All Security Settings?")
                    .setMessage("Warning: This will remove your App Lock Password, Incoming Trigger Password, and Trusted Emergency Contacts.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Yes, Clear All") { _, _ ->
                        security.clearPin()
                        security.clearTriggerPassword()
                        security.trustedContacts = emptyList()
                        security.allowTrustedBypassPassword = false
                        Toast.makeText(activity, "All security settings cleared", Toast.LENGTH_SHORT).show()
                        onSaved?.invoke()
                    }
                    .show()
            }
        }
        builder.show()
    }

    fun requireUnlock(
        activity: FragmentActivity,
        security: AppSecurityManager,
        onUnlocked: () -> Unit
    ) {
        if (!security.isAppLockActive()) {
            onUnlocked()
            return
        }

        if (security.isBiometricEnabled) {
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onUnlocked()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        showPinEntry(activity, security, onUnlocked)
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock If Then")
                .setSubtitle("Authenticate to access automation rules")
                .setNegativeButtonText("Use PIN")
                .build()
            prompt.authenticate(info)
        } else {
            showPinEntry(activity, security, onUnlocked)
        }
    }

    private fun showPinEntry(
        activity: FragmentActivity,
        security: AppSecurityManager,
        onUnlocked: () -> Unit
    ) {
        val binding = DialogPinLockBinding.inflate(LayoutInflater.from(activity))
        binding.tvPinTitle.text = "Enter App Password"
        binding.tvPinDesc.text = "App Password protection is enabled to prevent rule tampering."
        binding.layoutTriggerPwSection.visibility = View.GONE
        binding.layoutTrustedSection.visibility = View.GONE
        binding.btnRemoveAppPassword.visibility = View.GONE
        binding.btnRemoveTriggerPassword.visibility = View.GONE
        binding.tvAppLockSectionTitle.visibility = View.GONE
        binding.switchBiometric.visibility = View.GONE

        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(binding.root)
            .setCancelable(false)
            .setNegativeButton("Exit") { _, _ -> activity.finish() }
            .setPositiveButton("Unlock", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pin = binding.etPin.text?.toString().orEmpty().trim()
                if (security.verifyPin(pin)) {
                    dialog.dismiss()
                    onUnlocked()
                } else {
                    binding.etPin.error = "Incorrect password"
                }
            }
        }
        dialog.show()
    }
}
