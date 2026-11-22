package com.jarvis.assistant.actions

import android.content.Context
import android.content.Intent

/** An app that has an icon in your app drawer. */
data class InstalledApp(val label: String, val packageName: String)

/** Finds installed apps by (spoken) name. */
class AppFinder(private val context: Context) {

    private var cache: List<InstalledApp>? = null
    private var cacheTime = 0L

    /** All launchable apps (refreshed at most once a minute). */
    fun apps(): List<InstalledApp> {
        val now = System.currentTimeMillis()
        cache?.let { if (now - cacheTime < 60_000) return it }
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = pm.queryIntentActivities(launcher, 0)
            .map { InstalledApp(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.packageName }
        cache = list
        cacheTime = now
        return list
    }

    /** Best match for a spoken app name, or null. */
    fun find(spokenName: String): InstalledApp? {
        val query = spokenName.trim().lowercase()
        val alias = Matching.APP_ALIASES[query]
        val all = apps()
        // Try the spoken name and its alias; keep the highest score.
        val candidates = listOfNotNull(query, alias).flatMap { q ->
            all.map { app -> app to maxOf(Matching.appScore(q, app.label), Matching.appScore(q, app.packageName.substringAfterLast('.'))) }
        }
        val best = candidates.filter { it.second >= 70 }.maxByOrNull { it.second }
        return best?.first
    }

    /** Opens an app. Returns false if it couldn't. */
    fun launch(app: InstalledApp): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(app.packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /** Label of an installed package ("com.whatsapp" -> "WhatsApp"). */
    fun labelOf(packageName: String): String? =
        apps().firstOrNull { it.packageName == packageName }?.label
}
