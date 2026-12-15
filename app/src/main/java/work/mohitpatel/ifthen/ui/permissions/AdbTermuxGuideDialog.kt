package work.mohitpatel.ifthen.ui.permissions

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.LayoutInflater
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.databinding.DialogAdbTermuxGuideBinding

object AdbTermuxGuideDialog {

    fun show(context: Context, onStatusRefreshed: () -> Unit) {
        val dialog = BottomSheetDialog(context)
        val binding = DialogAdbTermuxGuideBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        fun updateBadge() {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_SECURE_SETTINGS
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                binding.tvGuideGrantBadge.text = "GRANTED"
                binding.tvGuideGrantBadge.setBackgroundResource(R.drawable.bg_pill_and)
                binding.tvGuideGrantBadge.setTextColor(ContextCompat.getColor(context, R.color.and_pill_text))
            } else {
                binding.tvGuideGrantBadge.text = "NOT GRANTED"
                binding.tvGuideGrantBadge.setBackgroundResource(R.drawable.bg_pill_or)
                binding.tvGuideGrantBadge.setTextColor(ContextCompat.getColor(context, R.color.or_pill_text))
            }
        }

        fun copyText(label: String, text: CharSequence) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
        }

        updateBadge()

        binding.btnOpenTermuxGithub.setOnClickListener {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/termux/termux-app/releases"))
                )
            }
        }

        binding.btnOpenDevOptions.setOnClickListener {
            openDeveloperOrAboutSettings(context)
        }

        binding.btnCopyInstallAdb.setOnClickListener {
            copyText("Termux ADB install command", binding.tvCmdInstallAdb.text)
        }
        binding.btnCopyPair.setOnClickListener {
            copyText("ADB pair template", binding.tvCmdPair.text)
        }
        binding.btnCopyConnect.setOnClickListener {
            copyText("ADB connect template", binding.tvCmdConnect.text)
        }
        binding.btnCopyGrant.setOnClickListener {
            copyText("ADB grant command", binding.tvCmdGrant.text)
        }
        binding.btnCopyVerify.setOnClickListener {
            copyText("ADB verify command", binding.tvCmdVerify.text)
        }

        binding.btnCheckStatus.setOnClickListener {
            updateBadge()
            onStatusRefreshed()
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_SECURE_SETTINGS
            ) == PackageManager.PERMISSION_GRANTED
            Toast.makeText(
                context,
                if (granted) "WRITE_SECURE_SETTINGS is GRANTED!" else "Not granted yet — run the command in Termux",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.btnCloseGuide.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    fun openDeveloperOrAboutSettings(context: Context) {
        val openedDev = runCatching {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        }.isSuccess
        if (!openedDev) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
                Toast.makeText(context, "Tap Build number / OS version 7 times", Toast.LENGTH_SHORT).show()
            }.onFailure {
                runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
        }
    }
}
