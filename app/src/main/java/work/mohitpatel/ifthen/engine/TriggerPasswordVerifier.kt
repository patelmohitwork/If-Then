package work.mohitpatel.ifthen.engine

import work.mohitpatel.ifthen.data.model.TriggerApiType

object TriggerPasswordVerifier {

    fun isIncomingTrafficTrigger(type: TriggerApiType): Boolean = when (type) {
        TriggerApiType.SMS_RECEIVED,
        TriggerApiType.NOTIFICATION_RECEIVED,
        TriggerApiType.NOTIFICATION_REMOVED,
        TriggerApiType.CUSTOM_BROADCAST -> true
        else -> false
    }

    /**
     * Verifies [payload] contains [expectedPassword] either bare with non-alphanumeric boundaries
     * (e.g. "lost mypass", "mypass lost", "lost:mypass") or inside quotes ("mypass" / 'mypass').
     */
    fun verify(expectedPassword: String, payload: String): Boolean {
        val secret = expectedPassword.trim()
        if (secret.isEmpty()) return true
        if (payload.isBlank()) return false

        if (payload.contains("\"$secret\"") || payload.contains("'$secret'")) {
            return true
        }
        val escaped = Regex.escape(secret)
        val pattern = Regex("(?<![A-Za-z0-9])$escaped(?![A-Za-z0-9])")
        return pattern.containsMatchIn(payload)
    }

    /**
     * Redacts the trigger password from displayed/logged payloads so it is never shown on lock screens.
     */
    fun redact(expectedPassword: String, text: String): String {
        val secret = expectedPassword.trim()
        if (secret.isEmpty() || text.isEmpty()) return text
        var out = text.replace("\"$secret\"", "\"***\"").replace("'$secret'", "'***'")
        val escaped = Regex.escape(secret)
        out = Regex("(?<![A-Za-z0-9])$escaped(?![A-Za-z0-9])").replace(out, "***")
        return out
    }

    fun normalizePhone(phone: String): String {
        val digits = phone.filter { it.isDigit() }
        return if (digits.length > 10) digits.takeLast(10) else digits
    }

    fun parseTrustedContacts(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val seenNorm = LinkedHashSet<String>()
        val result = ArrayList<String>(3)
        for (part in raw.split(',', ';', '\n', '\r')) {
            val cleaned = part.trim()
            val norm = normalizePhone(cleaned)
            if (norm.length >= 6 && seenNorm.add(norm)) {
                result.add(cleaned)
                if (result.size >= 3) break
            }
        }
        return result
    }

    fun isTrustedSender(sender: String, trustedNumbers: List<String>): Boolean {
        if (sender.isBlank() || trustedNumbers.isEmpty()) return false
        val normSender = normalizePhone(sender)
        if (normSender.length < 6) return false
        return trustedNumbers.any { trusted ->
            val normTrusted = normalizePhone(trusted)
            normTrusted.length >= 6 && normTrusted == normSender
        }
    }
}

object StopRuleVerifier {
    fun requiresPassword(
        hasAppPassword: Boolean,
        hasTriggerPassword: Boolean,
        hasBiometric: Boolean
    ): Boolean = hasAppPassword || hasTriggerPassword || hasBiometric

    fun verify(
        input: String,
        hasAppPassword: Boolean,
        appPasswordVerifier: (String) -> Boolean,
        triggerPassword: String
    ): Boolean {
        val hasTrigger = triggerPassword.isNotBlank()
        if (!hasAppPassword && !hasTrigger) {
            return input.trim().equals("stop", ignoreCase = true)
        }
        val clean = input.trim()
        if (clean.isEmpty()) return false
        if (hasAppPassword && appPasswordVerifier(clean)) return true
        if (hasTrigger && clean == triggerPassword.trim()) return true
        return false
    }
}
