package com.jarvis.assistant.brain

/**
 * Tiny helpers to guess whether you spoke Hinglish or English,
 * used when Jarvis answers WITHOUT the AI (offline / fast commands).
 */
object Lang {
    const val HINGLISH = "hinglish"
    const val ENGLISH = "english"

    // Common Hindi words that show up in Hinglish commands.
    private val HINDI_WORDS = setOf(
        "kholo", "khol", "karo", "kar", "do", "de", "dijiye", "kijiye", "laga", "lagao", "band", "chalu",
        "batao", "bata", "kya", "kitna", "kitne", "kitni", "hai", "hain", "ho", "baje", "subah", "shaam",
        "raat", "kal", "aaj", "abhi", "ko", "ka", "ki", "ke", "se", "mein", "me", "pe", "par", "bhejo",
        "chalao", "bajao", "badhao", "kam", "zyada", "jyada", "awaaz", "awaz", "aawaz", "mujhe", "mera",
        "meri", "mere", "haan", "nahi", "nahin", "ruko", "bas", "samay", "time", "tarikh", "din", "bhai",
        "bhaiya", "didi", "mummy", "papa", "maa", "ji", "zara", "jara", "kaun", "kaise", "kahan", "kab",
        "dikhao", "sunao", "padho", "likho", "bolo", "minute", "ghante", "second", "wala", "wali",
    )

    // Words that also exist in English; they only count together with other Hindi words.
    private val SHARED = setOf("do", "time", "me", "second", "minute", "ho", "de", "kar", "band", "bas")

    /** Returns "hinglish" or "english". */
    fun detect(text: String): String {
        if (text.any { it in 'ऀ'..'ॿ' }) return HINGLISH // Devanagari script
        val words = words(text)
        val strong = words.count { it in HINDI_WORDS && it !in SHARED }
        // "kar do", "band ho" = Hinglish even though each word alone could be English
        val hindiPairs = words.count { it in setOf("kar", "do", "de", "band", "bas", "ho") }
        return if (strong >= 1 || hindiPairs >= 2) HINGLISH else ENGLISH
    }

    /** Lower-case words without punctuation. */
    fun words(text: String): List<String> =
        text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }

    /** Picks the Hinglish or English sentence. */
    fun pick(lang: String, hinglish: String, english: String) = if (lang == HINGLISH) hinglish else english
}
