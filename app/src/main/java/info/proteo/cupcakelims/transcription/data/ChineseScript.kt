package info.proteo.cupcakelims.transcription.data

import android.icu.text.Transliterator
import android.os.Build

object ChineseScript {
    fun wantsSimplified(languageCode: String): Boolean {
        val code = languageCode.lowercase()
        return code.startsWith("zh-hans") || code.startsWith("zh-cn") || code.startsWith("zh-sg")
    }

    fun simplified(text: String, languageCode: String, convert: (String) -> String? = ::systemHantToHans): String {
        if (!wantsSimplified(languageCode) || text.isEmpty()) return text
        return convert(text) ?: text
    }

    private val transliterator: Transliterator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { Transliterator.getInstance("Hant-Hans") }.getOrNull()
        } else {
            null
        }
    }

    private fun systemHantToHans(text: String): String? =
        transliterator?.let { runCatching { synchronized(it) { it.transliterate(text) } }.getOrNull() }
}
