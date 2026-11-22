package com.jarvis.assistant.actions

import com.jarvis.assistant.brain.Lang

/**
 * Jarvis's safety rules, in one place:
 *  - never operate banking / UPI / payment apps
 *  - never read or type into password fields (handled in the screen reader)
 *  - always ask before sending, calling, deleting, paying or buying
 */
object Safety {

    /** Package names of banking, UPI and wallet apps popular in India. */
    private val BLOCKED_PACKAGES = setOf(
        "com.google.android.apps.nbu.paisa.user", // Google Pay
        "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp", // PhonePe, Paytm, BHIM
        "com.dreamplug.androidapp", "com.mobikwik_new", "in.amazon.mShop.android.shopping.pay",
        "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.sbi.upi", // SBI YONO
        "com.csam.icici.bank.imobile", "com.snapwork.hdfc", "com.hdfcbank.payzapp",
        "com.axis.mobile", "com.msf.kbank.mobile", "com.bankofbaroda.mconnect", "com.infrasoft.uboi",
        "com.canarabank.mobility", "com.pnb.pnbone", "com.fss.pnbpsp", "com.idbibank.abhay_card",
        "com.yesbank", "com.kotak811mobilebankingapp.instantsavingsupiscanandpayrecharge",
        "com.whatsapp.payments", "com.freecharge.android", "com.airtel.money", "money.super.payments",
        "com.navi.android", "com.slice", "com.onecard.app", "com.fampay.in", "com.jio.myjio.jiofinance",
        "com.bajajfinserv.bfl", "com.indusind.mobile", "com.rblbank.mobank", "com.federalbank.fedmobile",
    )

    /** Words in an app's name that mean "money app". */
    private val BLOCKED_NAME_WORDS = setOf(
        "bank", "banking", "upi", "pay", "paytm", "phonepe", "gpay", "bhim", "wallet", "yono",
        "imobile", "payzapp", "cred", "mobikwik", "netbanking", "paisa", "loan", "finance",
    )

    /** True if Jarvis must refuse to open or control this app. */
    fun isBlockedApp(packageName: String?, appName: String?): Boolean {
        val pkg = packageName?.lowercase().orEmpty()
        if (pkg.isNotEmpty() && BLOCKED_PACKAGES.any { it.lowercase() == pkg }) return true
        // Package name parts like "upi", "bank", "hdfcbank", "netbanking"
        val parts = pkg.split('.', '_')
        if (parts.any { it == "upi" || it.endsWith("bank") || it.endsWith("banking") }) return true
        val words = Lang.words(appName.orEmpty())
        return words.any { it in BLOCKED_NAME_WORDS }
    }

    /** Polite refusal for money apps. */
    fun bankingRefusal(lang: String) = Lang.pick(
        lang,
        "Sorry sir, safety ke liye main banking, UPI ya payment apps operate nahi karta. Please yeh khud kijiye.",
        "Sorry sir, for your safety I never operate banking, UPI or payment apps. Please do this yourself.",
    )

    // Button/label words that mean a risky action. Tapping these always needs a "yes".
    private val SENSITIVE_WORDS = listOf(
        "send", "call", "voice call", "video call", "delete", "remove", "uninstall", "erase", "clear all",
        "pay", "buy", "purchase", "order", "place order", "checkout", "check out", "transfer", "subscribe",
        "confirm", "book now", "proceed to pay", "post", "share", "forward", "reset", "format", "unfriend",
        "block", "report", "bhejo", "hatao", "mitao", "bhugtan",
    )

    /** True if tapping something with this text/description/id is risky. */
    fun isSensitiveTarget(vararg labels: String?): Boolean {
        val text = labels.filterNotNull().joinToString(" ").lowercase()
        if (text.isBlank()) return false
        val words = Lang.words(text).toSet()
        return SENSITIVE_WORDS.any { w ->
            if (' ' in w) text.contains(w) else w in words || text.contains("_$w") || text.contains("${w}_")
        }
    }

    // Text that means we are on a payment / purchase screen.
    private val PAYMENT_SCREEN_WORDS = listOf(
        "upi pin", "enter pin", "cvv", "card number", "net banking", "netbanking", "proceed to pay",
        "pay now", "place order", "payment method", "payment options", "pay ₹", "pay rs", "total amount",
        "complete purchase", "buy now", "checkout",
    )

    /** True if the visible screen text looks like a payment or purchase screen. */
    fun looksLikePaymentScreen(screenText: String): Boolean {
        val t = screenText.lowercase()
        return PAYMENT_SCREEN_WORDS.any { t.contains(it) }
    }

    private val YES = setOf(
        "yes", "yeah", "yep", "yup", "ok", "okay", "sure", "haan", "han", "ha", "haa", "haanji", "hanji", "ji",
        "bilkul", "karo", "kar", "kardo", "do", "theek", "thik", "confirm", "go", "send", "bhejo", "chalo",
        "zaroor", "jarur", "jaroor", "please", "right", "correct",
    )
    private val NO = setOf(
        "no", "nope", "nahi", "nahin", "nai", "mat", "cancel", "stop", "ruko", "rukho", "bas", "dont",
        "don't", "wait", "nako", "galat", "wrong",
    )

    /** Understands a spoken yes/no answer. Returns true, false, or null (not sure). */
    fun parseYesNo(answer: String?): Boolean? {
        if (answer.isNullOrBlank()) return null
        val words = Lang.words(answer)
        if (words == listOf("na")) return false // "na" alone = no ("haan na" = yes)
        // "No" wins if both appear ("nahi, mat karo").
        if (words.any { it in NO }) return false
        if (words.any { it in YES }) return true
        if (answer.contains("हाँ") || answer.contains("हां")) return true
        if (answer.contains("नहीं") || answer.trim() == "ना") return false
        return null
    }

    private val STOP_WORDS = setOf("stop", "ruko", "rukho", "ruk", "bas", "cancel", "band", "chup", "quiet", "enough")

    /** True if the whole command is just "stop" / "ruko" / "bas karo" etc. */
    fun isStopCommand(text: String): Boolean {
        val words = Lang.words(text)
        if (words.isEmpty() || words.size > 3) return false
        return words.any { it in STOP_WORDS } && words.all { it in STOP_WORDS || it in setOf("karo", "kar", "do", "jao", "jarvis", "please", "it") }
    }
}
