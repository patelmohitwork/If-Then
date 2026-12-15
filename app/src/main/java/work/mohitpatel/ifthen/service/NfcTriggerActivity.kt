package work.mohitpatel.ifthen.service

import android.app.Activity
import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.engine.TriggerEvent
import java.nio.charset.Charset

/**
 * Event-driven NFC tag entrypoint (no persistent background service). Enabled dynamically
 * by EngineCoordinator only when at least one active rule uses TriggerApiType.NFC_TAG.
 */
class NfcTriggerActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleNfcIntent(intent)
        finish()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) {
            handleNfcIntent(intent)
        }
        finish()
    }

    private fun handleNfcIntent(intent: Intent) {
        val action = intent.action ?: return
        if (action != NfcAdapter.ACTION_NDEF_DISCOVERED &&
            action != NfcAdapter.ACTION_TECH_DISCOVERED &&
            action != NfcAdapter.ACTION_TAG_DISCOVERED
        ) {
            return
        }

        val tag: Tag? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        }
        val tagIdBytes = tag?.id ?: intent.getByteArrayExtra(NfcAdapter.EXTRA_ID)
        val tagUid = formatTagUidHex(tagIdBytes)

        val ndefMessages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES, NdefMessage::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
        }

        val payloadText = buildString {
            ndefMessages?.forEach { parcelable ->
                val msg = parcelable as? NdefMessage ?: return@forEach
                for (rec in msg.records) {
                    val decoded = decodeNdefRecord(rec)
                    if (decoded.isNotBlank()) {
                        if (isNotEmpty()) append(' ')
                        append(decoded)
                    }
                }
            }
        }.trim()

        val primary = payloadText.ifBlank { tagUid.ifBlank { "NFC_TAG" } }
        val app = applicationContext as? IfThenApp ?: return
        app.evaluator.dispatchEvent(
            TriggerEvent(
                type = TriggerApiType.NFC_TAG,
                primaryValue = primary,
                secondaryValue = tagUid,
                vars = mapOf(
                    "message" to primary,
                    "tag_id" to tagUid,
                    "nfc_payload" to payloadText,
                    "title" to "NFC Tag ${tagUid.ifBlank { "Detected" }}"
                )
            ),
            allowServiceLaunch = true
        )
    }

    companion object {
        fun formatTagUidHex(bytes: ByteArray?): String {
            if (bytes == null || bytes.isEmpty()) return ""
            return bytes.joinToString("") { "%02X".format(it) }
        }

        private fun decodeNdefRecord(record: NdefRecord): String {
            val payload = record.payload ?: return ""
            if (payload.isEmpty()) return ""
            if (record.tnf == NdefRecord.TNF_WELL_KNOWN && record.type.contentEquals(NdefRecord.RTD_TEXT)) {
                val status = payload[0].toInt()
                val isUtf16 = (status and 0x80) != 0
                val langLen = (status and 0x3F).coerceAtMost(payload.size - 1)
                val charset: Charset = if (isUtf16) Charsets.UTF_16 else Charsets.UTF_8
                return String(payload, 1 + langLen, payload.size - 1 - langLen, charset).trim()
            }
            if (record.tnf == NdefRecord.TNF_WELL_KNOWN && record.type.contentEquals(NdefRecord.RTD_URI)) {
                return runCatching { record.toUri()?.toString().orEmpty() }.getOrDefault("")
            }
            return runCatching { String(payload, Charsets.UTF_8).trim() }.getOrDefault("")
        }
    }
}
