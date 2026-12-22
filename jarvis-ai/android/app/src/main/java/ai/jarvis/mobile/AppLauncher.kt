package ai.jarvis.mobile

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.util.Locale

/** Finds launchable apps by the visible name shown in the Android launcher. */
object AppLauncher {
    private fun normalize(value: String): String =
        value.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

    fun findLaunchIntent(context: Context, spokenName: String): Intent? {
        val query = normalize(spokenName)
        if (query.isBlank()) return null

        val launcherQuery = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = context.packageManager.queryIntentActivities(launcherQuery, PackageManager.MATCH_ALL)
            .mapNotNull { info ->
                val label = info.loadLabel(context.packageManager)?.toString() ?: return@mapNotNull null
                val name = normalize(label)
                if (name.isBlank()) return@mapNotNull null
                Triple(name, info.activityInfo.packageName, info.activityInfo.name)
            }
            .distinctBy { it.second }

        val ranked = apps.map { (name, packageName, activityName) ->
            val score = when {
                name == query -> 1000
                name.startsWith(query) -> 700
                query.startsWith(name) -> 600
                name.contains(query) -> 450
                query.contains(name) -> 350
                else -> {
                    val queryWords = query.split(" ").filter { it.length > 1 }.toSet()
                    val nameWords = name.split(" ").toSet()
                    val overlap = queryWords.intersect(nameWords).size
                    if (overlap == 0) 0 else 100 + overlap * 20
                }
            }
            Triple(score, packageName, activityName)
        }.filter { it.first > 0 }.sortedByDescending { it.first }

        val best = ranked.firstOrNull() ?: return null
        if (ranked.size > 1 && ranked[1].first == best.first && ranked[1].second != best.second) return null

        return context.packageManager.getLaunchIntentForPackage(best.second)
            ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(best.second, best.third)
    }
}
