package dev.jw.tvhome.voice

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import dev.jw.tvhome.search.Providers
import dev.jw.tvhome.search.StreamingApp
import dev.jw.tvhome.search.WatchOption

/** Opens a result in a streaming app: the title's own page if the app takes the link, else the app. */
object Watch {

    fun installedPackages(context: Context): Set<String> {
        val pm = context.packageManager
        return Providers.ALL.flatMap { it.packages }.filter { pkg ->
            pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null
        }.toSet()
    }

    fun open(context: Context, option: WatchOption): Boolean {
        val pkg = packageFor(context, option.app) ?: return false
        val pm = context.packageManager
        for (link in option.links) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link))
                .setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            // Netflix's TV app wants to know a deep link came from a launcher/search surface.
            if (option.app.key == "netflix") intent.putExtra("source", "30")
            if (pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).isEmpty()) continue
            try {
                context.startActivity(intent)
                Log.i(Stt.TAG, "opened ${option.app.key} at $link")
                return true
            } catch (e: ActivityNotFoundException) {
                continue
            } catch (e: SecurityException) {
                continue
            }
        }
        Log.i(Stt.TAG, "no deep link accepted by ${option.app.key}; opening the app")
        return launchApp(context, pkg)
    }

    /** Offline fallback: the app's own search where it has one (YouTube), otherwise the app. */
    fun searchIn(context: Context, app: StreamingApp, query: String): Boolean {
        val pkg = packageFor(context, app) ?: return false
        val search = Intent(Intent.ACTION_SEARCH).setPackage(pkg)
            .putExtra(SearchManager.QUERY, query)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (context.packageManager.queryIntentActivities(search, 0).isNotEmpty()) {
            runCatching { context.startActivity(search) }.onSuccess { return true }
        }
        return launchApp(context, pkg)
    }

    fun packageFor(context: Context, app: StreamingApp): String? {
        val installed = installedPackages(context)
        return app.packages.firstOrNull { it in installed }
    }

    private fun launchApp(context: Context, pkg: String): Boolean {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) ?: return false
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}
