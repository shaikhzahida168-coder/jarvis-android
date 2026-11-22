package com.jarvis.assistant.brain

/**
 * Jarvis's speech CORRECTOR (instant, on the phone).
 * Speech recognition often mishears Hinglish ("what's app kholo", "touch on karo")
 * or writes Hindi in Devanagari ("व्हाट्सएप खोलो"). This fixes the common cases
 * so the instant command engine understands them.
 *
 * Pure Kotlin, covered by unit tests.
 */
object TextFixer {

    /** Devanagari words -> Roman Hinglish (most common command words). */
    private val DEVANAGARI = mapOf(
        "खोलो" to "kholo", "खोल" to "khol", "व्हाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp", "वॉट्सऐप" to "whatsapp",
        "यूट्यूब" to "youtube", "इंस्टाग्राम" to "instagram", "कैमरा" to "camera", "सेटिंग्स" to "settings", "सेटिंग" to "settings",
        "कॉल" to "call", "फोन" to "phone", "फ़ोन" to "phone", "करो" to "karo", "कर" to "kar", "दो" to "do", "को" to "ko", "की" to "ki",
        "का" to "ka", "के" to "ke", "में" to "mein", "पे" to "pe", "पर" to "par", "और" to "aur",
        "टॉर्च" to "torch", "टार्च" to "torch", "ऑन" to "on", "ऑफ" to "off", "ऑफ़" to "off", "बंद" to "band", "चालू" to "chalu",
        "मम्मी" to "mummy", "मां" to "maa", "माँ" to "maa", "पापा" to "papa", "भैया" to "bhaiya", "दीदी" to "didi", "भाई" to "bhai",
        "बजे" to "baje", "अलार्म" to "alarm", "लगा" to "laga", "लगाओ" to "lagao", "टाइमर" to "timer", "मिनट" to "minute",
        "घंटे" to "ghante", "घंटा" to "ghanta", "सेकंड" to "second", "सुबह" to "subah", "शाम" to "shaam", "रात" to "raat",
        "दोपहर" to "dopahar", "कल" to "kal", "आज" to "aaj", "साढ़े" to "saade", "सवा" to "sava", "पौने" to "paune",
        "डेढ़" to "dedh", "ढाई" to "dhai", "आवाज" to "awaaz", "आवाज़" to "awaaz", "वॉल्यूम" to "volume", "बढ़ाओ" to "badhao",
        "बढ़ा" to "badha", "कम" to "kam", "फुल" to "full", "गाना" to "gaana", "गाने" to "gaane", "चलाओ" to "chalao", "बजाओ" to "bajao",
        "समय" to "samay", "टाइम" to "time", "क्या" to "kya", "है" to "hai", "हैं" to "hain", "कितने" to "kitne", "कितनी" to "kitni",
        "कितना" to "kitna", "बैटरी" to "battery", "तारीख" to "tarikh", "तारीख़" to "tarikh", "मैसेज" to "message", "भेजो" to "bhejo",
        "याद" to "yaad", "रखना" to "rakhna", "रखो" to "rakho", "सर्च" to "search", "ढूंढो" to "dhundo", "रास्ता" to "rasta",
        "दिखाओ" to "dikhao", "वाईफाई" to "wifi", "ब्लूटूथ" to "bluetooth", "साइलेंट" to "silent", "रुको" to "ruko", "बस" to "bas",
        "स्टॉप" to "stop", "जार्विस" to "jarvis", "प्ले" to "play", "ओपन" to "open", "एक" to "ek",
    )

    /** Common mishearings (whole words / phrases, lower-case) -> what was meant. */
    private val PHRASES = listOf(
        "what's app" to "whatsapp", "whats app" to "whatsapp", "what's up" to "whatsapp", "whats up" to "whatsapp",
        "what sap" to "whatsapp", "watts app" to "whatsapp", "watsapp" to "whatsapp",
        "whatsapp's" to "whatsapp", "you tube" to "youtube", "u tube" to "youtube", "insta gram" to "instagram",
        "face book" to "facebook", "g mail" to "gmail", "play-store" to "play store", "playstore" to "play store",
        "touch on" to "torch on", "touch off" to "torch off", "porch on" to "torch on", "torch own" to "torch on",
        "tourch" to "torch", "tarch" to "torch", "flash lite" to "flashlight", "torch of" to "torch off",
        "alaram" to "alarm", "allarm" to "alarm", "a larm" to "alarm", 
        "mommy" to "mummy", "mummi" to "mummy", "mumy" to "mummy", "pappa" to "papa", "bhaiyya" to "bhaiya", "bhaiyaa" to "bhaiya",
        "kolo" to "kholo", "khulo" to "kholo", "kollo" to "kholo", "kholdo" to "khol do", "khol doh" to "khol do",
        "kro" to "karo", "caro" to "karo", "karoo" to "karo", "kardo" to "kar do", "kr do" to "kar do", "krdo" to "kar do",
        "bajay" to "baje", "baaje" to "baje", "bje" to "baje", "volume bada" to "volume badha", "barhao" to "badhao",
        "badao" to "badhao", "awaj" to "awaaz", "awaz" to "awaaz",
    )

    /** Things recognisers put in front of the command when you say the wake word again. */
    private val LEADING = Regex("^(?:hey|hi|ok|okay|hello|he|a)?\\s*(?:jarvis|javis|jarvice|jarwis|jervis)[,!.]?\\s+", RegexOption.IGNORE_CASE)

    /** Returns the corrected text (or the same text if nothing needed fixing). */
    fun fix(raw: String): String {
        var t = raw.trim()
        if (t.isEmpty()) return t

        // 1. Devanagari digits and words -> Roman Hinglish
        if (t.any { it in 'ऀ'..'ॿ' }) {
            t = t.map { c -> if (c in '०'..'९') '0' + (c - '०') else c }.joinToString("")
            t = t.split(Regex("\\s+")).joinToString(" ") { w ->
                val core = w.trim('.', ',', '?', '!', '।')
                DEVANAGARI[core] ?: w
            }
        }

        // 2. "Hey Jarvis, ..." at the start
        t = LEADING.replace(t, "").trim()

        // 3. Phrase fixes on word boundaries (case-insensitive)
        for ((wrong, right) in PHRASES) {
            t = Regex("(?<![\\p{L}'])" + Regex.escape(wrong) + "(?![\\p{L}'])", RegexOption.IGNORE_CASE).replace(t, right)
        }
        return t.replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Picks the best of the recogniser's guesses: the first one (after fixing)
     * that the instant command engine fully understands; otherwise the top guess.
     */
    fun pickBest(alternatives: List<String>): String {
        val fixed = alternatives.map { fix(it) }.filter { it.isNotBlank() }
        if (fixed.isEmpty()) return alternatives.firstOrNull().orEmpty()
        return fixed.firstOrNull { alt ->
            val parts = LocalCommands.splitMulti(alt)
            parts.all { LocalCommands.parse(it) != null }
        } ?: fixed.first()
    }
}
