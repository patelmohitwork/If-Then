package work.mohitpatel.ifthen.data.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AppSecurityManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("ifthen_prefs", Context.MODE_PRIVATE)

    var isEngineEnabled: Boolean
        get() = prefs.getBoolean(KEY_ENGINE_ENABLED, true)
        set(value) { prefs.edit().putBoolean(KEY_ENGINE_ENABLED, value).apply() }

    var isPersistentMode: Boolean
        get() = prefs.getBoolean(KEY_PERSISTENT_MODE, false)
        set(value) { prefs.edit().putBoolean(KEY_PERSISTENT_MODE, value).apply() }

    var isBiometricEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)
        set(value) { prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, value).apply() }

    var requirePasswordOnIncomingTraffic: Boolean
        get() = prefs.getBoolean(KEY_REQUIRE_INCOMING_PW, true)
        set(value) { prefs.edit().putBoolean(KEY_REQUIRE_INCOMING_PW, value).apply() }

    var isPassiveCellLearningEnabled: Boolean
        get() = prefs.getBoolean(KEY_PASSIVE_CELL_LEARNING, false)
        set(value) { prefs.edit().putBoolean(KEY_PASSIVE_CELL_LEARNING, value).apply() }

    var trustedContacts: List<String>
        get() {
            val raw = prefs.getString(KEY_TRUSTED_CONTACTS, "").orEmpty()
            if (raw.isBlank()) return emptyList()
            return raw.split('\n').map { it.trim() }.filter { it.isNotBlank() }.take(3)
        }
        set(value) {
            val clean = value.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(3)
            prefs.edit().putString(KEY_TRUSTED_CONTACTS, clean.joinToString("\n")).apply()
        }

    var allowTrustedBypassPassword: Boolean
        get() = prefs.getBoolean(KEY_TRUSTED_BYPASS_PW, false)
        set(value) { prefs.edit().putBoolean(KEY_TRUSTED_BYPASS_PW, value).apply() }

    var autoSendBackupToTrusted: Boolean
        get() = prefs.getBoolean(KEY_TRUSTED_AUTO_BACKUP, true)
        set(value) { prefs.edit().putBoolean(KEY_TRUSTED_AUTO_BACKUP, value).apply() }

    var simFingerprintHash: String
        get() = prefs.getString(KEY_SIM_FP_HASH, "").orEmpty()
        set(value) { prefs.edit().putString(KEY_SIM_FP_HASH, value).apply() }

    var simOperatorSummary: String
        get() = prefs.getString(KEY_SIM_OP_SUMMARY, "").orEmpty()
        set(value) { prefs.edit().putString(KEY_SIM_OP_SUMMARY, value).apply() }

    fun getOrCreateSimSalt(): String {
        val existing = prefs.getString(KEY_SIM_SALT, null)
        if (!existing.isNullOrBlank()) return existing
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        prefs.edit().putString(KEY_SIM_SALT, salt).apply()
        return salt
    }

    fun clearSimBaseline() {
        prefs.edit()
            .remove(KEY_SIM_FP_HASH)
            .remove(KEY_SIM_OP_SUMMARY)
            .apply()
    }

    var cellApiToken: String
        get() = prefs.getString(KEY_CELL_API_TOKEN, "").orEmpty().trim()
        set(value) {
            val clean = value.trim()
            if (clean.isEmpty()) {
                prefs.edit().remove(KEY_CELL_API_TOKEN).apply()
            } else {
                prefs.edit().putString(KEY_CELL_API_TOKEN, clean).apply()
            }
        }

    var hasAcceptedPrivacyNotice: Boolean
        get() = prefs.getBoolean(KEY_PRIVACY_NOTICE_ACK, false)
        set(value) { prefs.edit().putBoolean(KEY_PRIVACY_NOTICE_ACK, value).apply() }

    var cellApiRegion: String
        get() = prefs.getString(KEY_CELL_API_REGION, "ap1") ?: "ap1"
        set(value) { prefs.edit().putString(KEY_CELL_API_REGION, value.trim()).apply() }

    fun hasPin(): Boolean = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun isAppLockActive(): Boolean = hasPin() || isBiometricEnabled

    fun getAppPin(): String = readProtectedSecret(KEY_PIN_ENC, KEY_PIN_FB)

    fun setPin(pin: String) {
        val clean = pin.trim()
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val hash = sha256("$salt:$clean")
        prefs.edit()
            .putString(KEY_PIN_SALT, salt)
            .putString(KEY_PIN_HASH, hash)
            .apply()
        saveProtectedSecret(clean, KEY_PIN_ENC, KEY_PIN_FB)
    }

    fun clearPin() {
        prefs.edit()
            .remove(KEY_PIN_SALT)
            .remove(KEY_PIN_HASH)
            .remove(KEY_PIN_ENC)
            .remove(KEY_PIN_FB)
            .putBoolean(KEY_BIOMETRIC_ENABLED, false)
            .apply()
    }

    fun verifyPin(pin: String): Boolean {
        val salt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val expected = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val clean = pin.trim()
        val ok = sha256("$salt:$clean") == expected
        if (ok && getAppPin().isEmpty() && clean.isNotEmpty()) {
            saveProtectedSecret(clean, KEY_PIN_ENC, KEY_PIN_FB)
        }
        return ok
    }

    fun hasTriggerPassword(): Boolean = getTriggerPassword().isNotBlank()

    fun setTriggerPassword(password: String) {
        val clean = password.trim()
        if (clean.isEmpty()) {
            clearTriggerPassword()
            return
        }
        saveProtectedSecret(clean, KEY_TRIGGER_PW_ENC, KEY_TRIGGER_PW_PLAIN_FALLBACK)
    }

    fun getTriggerPassword(): String =
        readProtectedSecret(KEY_TRIGGER_PW_ENC, KEY_TRIGGER_PW_PLAIN_FALLBACK)

    fun clearTriggerPassword() {
        prefs.edit()
            .remove(KEY_TRIGGER_PW_ENC)
            .remove(KEY_TRIGGER_PW_PLAIN_FALLBACK)
            .apply()
    }

    private fun saveProtectedSecret(plain: String, encKey: String, fallbackKey: String) {
        val encrypted = runCatching { encryptWithKeystore(plain) }.getOrNull()
        if (encrypted != null) {
            prefs.edit()
                .putString(encKey, encrypted)
                .remove(fallbackKey)
                .apply()
        } else {
            prefs.edit()
                .putString(fallbackKey, Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
                .remove(encKey)
                .apply()
        }
    }

    private fun readProtectedSecret(encKey: String, fallbackKey: String): String {
        val enc = prefs.getString(encKey, null)
        if (!enc.isNullOrBlank()) {
            return runCatching { decryptWithKeystore(enc) }.getOrDefault("")
        }
        val fallback = prefs.getString(fallbackKey, null)
        if (!fallback.isNullOrBlank()) {
            return runCatching { String(Base64.decode(fallback, Base64.NO_WRAP), Charsets.UTF_8) }.getOrDefault("")
        }
        return ""
    }

    private fun getOrCreateKeystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encryptWithKeystore(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeystoreKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
    }

    private fun decryptWithKeystore(encoded: String): String {
        val parts = encoded.split(':', limit = 2)
        if (parts.size != 2) return ""
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKeystoreKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val KEYSTORE_ALIAS = "ifthen_trigger_secret_key"
        private const val KEY_ENGINE_ENABLED = "engine_enabled"
        private const val KEY_PERSISTENT_MODE = "persistent_mode"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_ENC = "pin_enc"
        private const val KEY_PIN_FB = "pin_fb"
        private const val KEY_TRIGGER_PW_ENC = "trigger_pw_enc"
        private const val KEY_TRIGGER_PW_PLAIN_FALLBACK = "trigger_pw_fb"
        private const val KEY_REQUIRE_INCOMING_PW = "require_incoming_pw"
        private const val KEY_PASSIVE_CELL_LEARNING = "passive_cell_learning"
        private const val KEY_TRUSTED_CONTACTS = "trusted_contacts"
        private const val KEY_TRUSTED_BYPASS_PW = "trusted_bypass_pw"
        private const val KEY_TRUSTED_AUTO_BACKUP = "trusted_auto_backup"
        private const val KEY_SIM_SALT = "sim_salt"
        private const val KEY_SIM_FP_HASH = "sim_fp_hash"
        private const val KEY_SIM_OP_SUMMARY = "sim_op_summary"
        private const val KEY_CELL_API_TOKEN = "cell_api_token"
        private const val KEY_CELL_API_REGION = "cell_api_region"
        private const val KEY_PRIVACY_NOTICE_ACK = "privacy_notice_ack"
    }
}
