package com.lagradost.cloudstream3.utils

import com.lagradost.cloudstream3.mvvm.logError
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.pow

object StringUtils {
    fun String.decodeUrl(): String = runCatching { URLDecoder.decode(this, "UTF-8") }.getOrDefault(this)
    fun String.encodeUrl(): String = runCatching { URLEncoder.encode(this, "UTF-8") }.getOrDefault(this)
    fun String.encodeUri(): String = encodeUrl()
    fun String.decodeUri(): String = decodeUrl()
}

object SubtitleHelper {
    private val LANG_MAP = mapOf(
        "en" to "English", "hi" to "Hindi", "ja" to "Japanese", "ko" to "Korean",
        "zh" to "Chinese", "es" to "Spanish", "fr" to "French", "de" to "German",
        "it" to "Italian", "pt" to "Portuguese", "ru" to "Russian", "ar" to "Arabic",
        "tr" to "Turkish", "ta" to "Tamil", "te" to "Telugu", "ml" to "Malayalam",
        "bn" to "Bengali", "id" to "Indonesian", "th" to "Thai", "vi" to "Vietnamese",
        "pl" to "Polish", "nl" to "Dutch", "sv" to "Swedish", "uk" to "Ukrainian",
        "fa" to "Persian", "ur" to "Urdu", "ms" to "Malay", "tl" to "Filipino"
    )

    fun fromTwoLettersToLanguage(input: String): String? {
        val code = input.trim().lowercase().substringBefore('-').substringBefore('_')
        return LANG_MAP[code] ?: runCatching { Locale(code).displayLanguage.takeIf { it.isNotBlank() && !it.equals(code, true) } }.getOrNull()
    }

    fun fromThreeLettersToLanguage(input: String): String? = fromTwoLettersToLanguage(input.take(2))
    fun fromTagToLanguageName(languageCode: String?, localizedTo: String? = null): String? = languageCode?.let { fromTwoLettersToLanguage(it) ?: it }
    fun fromTagToEnglishLanguageName(languageCode: String?): String? = languageCode?.let { fromTwoLettersToLanguage(it) ?: it }
    fun fromCodeToLangTagIETF(languageCode: String?): String? = languageCode?.trim()?.lowercase()?.ifBlank { null }

    fun fromLanguageToTwoLetters(input: String, looseCheck: Boolean = false): String? {
        val q = input.trim().lowercase()
        return LANG_MAP.entries.firstOrNull {
            it.key == q || it.value.lowercase() == q || (looseCheck && it.value.lowercase().contains(q))
        }?.key
    }

    fun fromLanguageToTagIETF(languageName: String?, halfMatch: Boolean? = false): String? =
        languageName?.let { fromLanguageToTwoLetters(it, halfMatch == true) }

    fun getFlagFromIso(inp: String?): String? {
        val code = inp?.trim()?.lowercase() ?: return null
        val cc = when (code.substringAfter('-', code)) {
            "en" -> "US"; "hi" -> "IN"; "ja" -> "JP"; "ko" -> "KR"; "zh" -> "CN"
            "ar" -> "SA"; "ur" -> "PK"; "ta", "te", "ml", "bn" -> "IN"; "vi" -> "VN"
            else -> code.takeLast(2).uppercase()
        }
        if (cc.length != 2 || !cc.all { it in 'A'..'Z' }) return null
        return String(Character.toChars(0x1F1E6 + (cc[0] - 'A'))) + String(Character.toChars(0x1F1E6 + (cc[1] - 'A')))
    }

    fun getNameNextToFlagEmoji(languageCode: String?, localizedTo: String? = null): String? {
        val name = fromTagToLanguageName(languageCode, localizedTo) ?: return null
        val flag = getFlagFromIso(languageCode)
        return if (flag != null) "$flag $name" else name
    }
}

class JsHunter(private val hunterJS: String) {
    fun detect(): Boolean = Regex("eval\\(function\\(h,u,n,t,e,r\\)").containsMatchIn(hunterJS)

    fun dehunt(): String? = try {
        val m = Regex("""(?s)\}\("([^"]+)",[^,]+,\s*"([^"]+)",\s*(\d+),\s*(\d+)""").find(hunterJS)
        if (m != null && m.groupValues.size == 5) {
            hunter(m.groupValues[1], m.groupValues[2], m.groupValues[3].toInt(), m.groupValues[4].toInt())
        } else null
    } catch (e: Exception) { logError(e); null }

    private fun duf(d: String, e: Int, f: Int = 10): Int {
        val chars = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ+/"
        val h = chars.take(e); val i = chars.take(f)
        var j = 0.0
        for ((c, b) in d.reversed().withIndex()) if (b in h) j += h.indexOf(b) * e.toDouble().pow(c)
        var k = ""
        while (j > 0) { k = i[(j % f).toInt()] + k; j = (j - j % f) / f }
        return k.toIntOrNull() ?: 0
    }

    private fun hunter(h: String, n: String, t: Int, e: Int): String {
        val sb = StringBuilder(); var i = 0
        while (i < h.length) {
            var s = ""
            while (i < h.length && h[i] != n[e]) { s += h[i]; i++ }
            for (j in n.indices) s = s.replace(n[j], j.digitToChar())
            sb.append((duf(s, e, 10) - t).toChar()); i++
        }
        return sb.toString()
    }
}
