package com.jarvis.assistant.actions

import com.jarvis.assistant.brain.Lang

/**
 * Fuzzy matching for app names and contact names, plus phone number cleanup.
 * Pure Kotlin (no Android), so it is covered by unit tests.
 */
object Matching {

    /** Groups of words that mean the same person. "mummy" also finds "Mom", "Maa", "Ammi"... */
    private val NICKNAMES: List<Set<String>> = listOf(
        setOf("mummy", "mumma", "mumy", "mom", "mommy", "mother", "maa", "ma", "maaa", "ammi", "amma", "mamma", "mammi", "mata", "mataji", "mai", "aai"),
        setOf("papa", "pappa", "paa", "dad", "daddy", "father", "abbu", "abba", "pitaji", "pita", "baba", "pappu"),
        setOf("bhaiya", "bhaiyya", "bhaiyaa", "bhai", "bhaijaan", "bhaijan", "bro", "brother", "bhaisahab", "veer", "veerji", "dada"),
        setOf("didi", "di", "sister", "sis", "behen", "behan", "baji", "aapa", "appi", "dii"),
        setOf("nani", "naniji", "nanima"), setOf("nana", "nanaji"),
        setOf("dadi", "dadiji", "dadima"), setOf("dadu", "dadaji"),
        setOf("chacha", "chachu", "chachaji", "kaka"), setOf("chachi", "kaki"),
        setOf("mama", "mamu", "mamaji"), setOf("mami", "mamiji"),
        setOf("bua", "buaji", "phupho", "phuphi"), setOf("mausi", "masi", "mausiji", "khala"),
        setOf("jiju", "jijaji", "jija"), setOf("bhabhi", "bhabhiji", "bhabi"),
        setOf("wife", "biwi", "patni", "begum", "jaan"), setOf("husband", "pati", "patidev"),
        setOf("beta", "son"), setOf("beti", "daughter"),
    )

    // Hindi filler words around names ("mummy ko", "Rahul ji", "Rahul se")
    private val FILLER = setOf("ko", "se", "ka", "ki", "ke", "ji", "jee", "sahab", "saab", "the", "my", "mera", "meri", "mere", "contact", "number")

    fun normalize(s: String): String = Lang.words(s).joinToString(" ")

    private fun nicknameGroup(word: String): Set<String>? = NICKNAMES.firstOrNull { word in it }

    /**
     * Scores how well a contact [name] matches what you said [query] (0 = no match, 100 = exact).
     */
    fun contactScore(query: String, name: String): Int {
        val qWords = Lang.words(query).filter { it !in FILLER }
        val nWords = Lang.words(name)
        if (qWords.isEmpty() || nWords.isEmpty()) return 0
        val q = qWords.joinToString(" ")
        val n = nWords.joinToString(" ")
        if (q == n) return 100
        // All spoken words appear in the contact name ("rahul" -> "Rahul Sharma")
        if (qWords.all { it in nWords }) return 90 - (nWords.size - qWords.size).coerceAtMost(10)
        // Nickname: "mummy" matches a contact called "Mom ❤" or "Maa Jio"
        for (qw in qWords) {
            val group = nicknameGroup(qw)
            if (group != null && nWords.any { it in group }) return 85
        }
        // Spelling differences ("rahool" vs "rahul") or the start of a name ("pri" -> "Priya").
        // More matching words = higher score, so "rahul sharmaa" prefers "Rahul Sharma".
        val matched = qWords.count { qw ->
            nWords.any { nw ->
                (qw.length >= 4 && nw.length >= 4 && editDistance(qw, nw) <= 1) || (qw.length >= 3 && nw.startsWith(qw))
            }
        }
        return if (matched == 0) 0 else minOf(80, 60 + 10 * matched)
    }

    /**
     * Picks the best contact. Returns the best names (more than one if it's a tie,
     * so Jarvis can ask "which one?"). Empty if nothing matches.
     */
    fun <T> bestMatches(query: String, items: List<T>, nameOf: (T) -> String): List<T> {
        val scored = items.map { it to contactScore(query, nameOf(it)) }.filter { it.second >= 60 }
        val top = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored.filter { it.second == top }.map { it.first }
            .distinctBy { normalize(nameOf(it)) }
    }

    /** Scores an installed app's [label] against a spoken app name. */
    fun appScore(query: String, label: String): Int {
        val q = Lang.words(query).filter { it !in setOf("app", "application", "open", "kholo", "the") }.joinToString("")
        val l = Lang.words(label).joinToString("")
        if (q.isEmpty() || l.isEmpty()) return 0
        if (q == l) return 100
        if (l.startsWith(q) || (l.length >= 3 && q.startsWith(l))) return 85
        if (l.contains(q) && q.length >= 3) return 75
        val d = editDistance(q, l)
        if (q.length >= 4 && d <= maxOf(1, q.length / 5)) return 70
        return 0
    }

    /** Spoken names that differ from the app's label on the phone. */
    val APP_ALIASES = mapOf(
        "insta" to "instagram", "yt" to "youtube", "you tube" to "youtube", "fb" to "facebook",
        "whats app" to "whatsapp", "watsapp" to "whatsapp", "whatsup" to "whatsapp", "whatsapp" to "whatsapp",
        "camera" to "camera", "photos" to "gallery", "gallery" to "albums", "play store" to "play store",
        "settings" to "settings", "setting" to "settings", "calculator" to "calculator", "maps" to "maps",
        "gmail" to "gmail", "mail" to "gmail", "chrome" to "chrome", "browser" to "chrome", "music" to "music",
        "clock" to "clock", "alarm" to "clock", "calendar" to "calendar", "files" to "file manager",
        "file manager" to "file manager", "messages" to "messages", "sms" to "messages", "dialer" to "phone",
        "phone" to "phone", "contacts" to "contacts", "spotify" to "spotify", "snapchat" to "snapchat",
        "telegram" to "telegram", "twitter" to "x", "jio cinema" to "jiocinema", "hotstar" to "hotstar",
    )

    /** Edit distance between two words (number of single-letter changes). */
    fun editDistance(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }

    /**
     * Turns a saved number into the international format WhatsApp needs (no "+").
     * "098765 43210" -> "919876543210", "+1 555..." -> "1555..."
     */
    fun waNumber(raw: String, defaultCountryCode: String = "91"): String {
        val hadPlus = raw.trim().startsWith("+")
        var digits = raw.filter { it.isDigit() }
        if (hadPlus) return digits
        if (digits.startsWith("00")) return digits.drop(2)
        if (digits.length == 11 && digits.startsWith("0")) digits = digits.drop(1)
        return if (digits.length == 10) defaultCountryCode + digits else digits
    }
}
