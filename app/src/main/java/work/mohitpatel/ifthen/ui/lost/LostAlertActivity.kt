package work.mohitpatel.ifthen.ui.lost

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.databinding.ActivityLostAlertBinding
import work.mohitpatel.ifthen.ui.applyWhiteEdgeToEdgeInsets
import work.mohitpatel.ifthen.ui.main.PinLockDialog

class LostAlertActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLostAlertBinding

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

        binding = ActivityLostAlertBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWhiteEdgeToEdgeInsets(binding.root)

        val msg = intent.getStringExtra(EXTRA_MESSAGE) ?: "This device is lost! Please contact owner."
        val contact = intent.getStringExtra(EXTRA_CONTACT).orEmpty()
        binding.tvLostMessage.text = msg
        binding.tvLostContact.text = if (contact.isNotBlank()) "Contact: $contact" else ""

        binding.btnSilenceAlerts.setOnClickListener {
            val app = applicationContext as IfThenApp
            if (app.securityManager.isAppLockActive()) {
                PinLockDialog.requireUnlock(this, app.securityManager) {
                    silenceAndFinish(app)
                }
            } else {
                silenceAndFinish(app)
            }
        }
    }

    private fun silenceAndFinish(app: IfThenApp) {
        app.actionRunner.stopActiveAlerts()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(901)
        finish()
    }

    companion object {
        const val EXTRA_MESSAGE = "lost_message"
        const val EXTRA_CONTACT = "lost_contact"
    }
}
