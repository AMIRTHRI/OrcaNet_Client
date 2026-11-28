package com.example.util

object CountryDetector {

    /**
     * Detects a country flag emoji and code from the server remark or address.
     */
    fun detectFlagAndCode(remark: String, address: String = ""): Pair<String, String> {
        val combined = "$remark $address".lowercase()

        // Check if the remark already contains a flag emoji (Unicode regional indicator symbols)
        val existingFlag = extractFlagEmoji(remark)
        if (existingFlag != null) {
            return existingFlag to ""
        }

        return when {
            Regex("\\b(germany|frankfurt|berlin|deutschland)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇩🇪" to "DE"
            Regex("\\b(netherlands|amsterdam|holland|nl)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇳🇱" to "NL"
            Regex("\\b(finland|helsinki|fi)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇫🇮" to "FI"
            Regex("\\b(sweden|stockholm|se)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇸🇪" to "SE"
            Regex("\\b(japan|tokyo|osaka|jp)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇯🇵" to "JP"
            Regex("\\b(united states|america|usa|new york|california|miami)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇺🇸" to "US"
            Regex("\\b(uk|united kingdom|london|manchester|gb)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇬🇧" to "GB"
            Regex("\\b(france|paris|fr)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇫🇷" to "FR"
            Regex("\\b(turkey|istanbul|tr)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇹🇷" to "TR"
            Regex("\\b(iran|tehran)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇮🇷" to "IR"
            Regex("\\b(singapore|sg)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇸🇬" to "SG"
            Regex("\\b(switzerland|zurich|ch)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇨🇭" to "CH"
            Regex("\\b(canada|toronto|ca)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇨🇦" to "CA"
            Regex("\\b(poland|warsaw|pl)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇵🇱" to "PL"
            Regex("\\b(russia|moscow|ru)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇷🇺" to "RU"
            Regex("\\b(uae|dubai|ae)\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> "🇦🇪" to "AE"
            else -> "🌐" to "UN"
        }
    }

    private fun extractFlagEmoji(text: String): String? {
        val regex = Regex("[\\uD83C][\\uDDE6-\\uDDFF][\\uD83C][\\uDDE6-\\uDDFF]")
        return regex.find(text)?.value
    }
}
