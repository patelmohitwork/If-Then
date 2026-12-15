package work.mohitpatel.ifthen.ui.privacy

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.databinding.ActivityPrivacyNoticeBinding
import work.mohitpatel.ifthen.ui.applyWhiteEdgeToEdgeInsets

class PrivacyNoticeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPrivacyNoticeBinding
    private lateinit var app: IfThenApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPrivacyNoticeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWhiteEdgeToEdgeInsets(binding.root)
        app = application as IfThenApp

        val requireAck = intent.getBooleanExtra(EXTRA_REQUIRE_ACK, false)
        binding.btnBackPrivacy.visibility = if (requireAck) View.GONE else View.VISIBLE
        binding.btnAcknowledgePrivacy.text = if (requireAck) {
            "I Understand — Continue"
        } else {
            "Close"
        }

        binding.btnBackPrivacy.setOnClickListener { finish() }

        binding.btnAcknowledgePrivacy.setOnClickListener {
            if (requireAck) {
                app.securityManager.hasAcceptedPrivacyNotice = true
            }
            setResult(RESULT_OK)
            finish()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (requireAck && !app.securityManager.hasAcceptedPrivacyNotice) {
                    finishAffinity()
                } else {
                    finish()
                }
            }
        })
    }

    companion object {
        const val EXTRA_REQUIRE_ACK = "extra_require_ack"

        fun createIntent(context: Context, requireAck: Boolean): Intent {
            return Intent(context, PrivacyNoticeActivity::class.java).apply {
                putExtra(EXTRA_REQUIRE_ACK, requireAck)
            }
        }
    }
}
