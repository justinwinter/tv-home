package dev.jw.tvhome

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.os.Build
import androidx.core.graphics.drawable.toBitmap

data class AppEntry(
    val pkg: String,
    val label: String,
    val icon: Bitmap,
    /** The app's own 16:9 banner, decoded once; null when the app ships none. */
    val banner: Bitmap?,
    /** Fallback tile colour (ARGB), sampled from the banner or, without one, the icon. */
    val color: Int,
)

class AppRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("home", Context.MODE_PRIVATE)

    /** Icon, banner and colour by package; decoding them on every return Home would be wasted work. */
    private class Art(val icon: Bitmap, val banner: Bitmap?, val color: Int)

    private val art = HashMap<String, Art>()

    /** All leanback-launchable apps except this launcher, sorted by label. Call off the main thread. */
    fun loadApps(): List<AppEntry> {
        val pm = context.packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(query, PackageManager.ResolveInfoFlags.of(0))
        } else {
            pm.queryIntentActivities(query, 0)
        }
        val listed = resolved.map { it.activityInfo.packageName }.toSet()
        // Some named apps may only have a phone-style launcher entry; show them anyway.
        val extras = Favorites.EXTRAS.filter { it !in listed }.mapNotNull { pkg ->
            val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
            intent?.let { pm.resolveActivity(it, 0) }
        }
        return (resolved + extras)
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { info ->
                val pkg = info.activityInfo.packageName
                val assets = synchronized(art) { art.getOrPut(pkg) { decodeArt(info, pm) } }
                AppEntry(pkg, info.loadLabel(pm).toString(), assets.icon, assets.banner, assets.color)
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun decodeArt(info: ResolveInfo, pm: PackageManager): Art {
        val icon = info.loadIcon(pm).toBitmap(ICON_SIZE, ICON_SIZE)
        val drawable = info.activityInfo.loadBanner(pm) ?: info.activityInfo.applicationInfo.loadBanner(pm)
        val banner = runCatching { drawable?.toBitmap(BANNER_W, BANNER_H) }.getOrNull()
        val sample = banner?.let { Bitmap.createScaledBitmap(it, SAMPLE_W, SAMPLE_H, true) }
        return Art(icon, banner, tileColor(sample?.let(::dominantColor) ?: dominantColor(icon)))
    }

    /** Stored row-one order; before the first edit this is the default list. */
    fun loadFavorites(): List<String> {
        val stored = prefs.getString(KEY_FAVORITES, null)?.split(SEPARATOR)?.filter { it.isNotEmpty() }
        if (prefs.getBoolean(KEY_STORE_MOVED, false)) return stored ?: Favorites.DEFAULTS
        // Once: the Play Store left row one for the drawer.
        val migrated = stored?.let(Favorites::withoutPlayStore)
        if (migrated != null) saveFavorites(migrated)
        prefs.edit().putBoolean(KEY_STORE_MOVED, true).apply()
        return migrated ?: Favorites.DEFAULTS
    }

    fun saveFavorites(favorites: List<String>) {
        prefs.edit().putString(KEY_FAVORITES, favorites.joinToString(SEPARATOR)).apply()
    }

    /**
     * Apps to add to row one now: any installed since the last look. The first time, "new" means
     * installed after this launcher was.
     */
    fun takeNewFavorites(apps: List<AppEntry>): List<String> {
        val installed = apps.map { it.pkg }.toSet()
        if (installed.isEmpty()) return emptyList() // app list not ready; don't treat everything as new later
        val seen = prefs.getStringSet(KEY_SEEN, null)
        val since = if (seen == null) installTime(context.packageName) else 0L
        val fresh = Favorites.newlyInstalled(installed, seen) { installTime(it) > since }
        if (seen != installed) prefs.edit().putStringSet(KEY_SEEN, installed).apply()
        return fresh
    }

    private fun installTime(pkg: String): Long =
        runCatching { context.packageManager.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(Long.MAX_VALUE)

    fun launch(pkg: String) {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) ?: return
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private companion object {
        const val KEY_FAVORITES = "favorites"
        const val SEPARATOR = ","
        const val KEY_SEEN = "seen_apps"
        const val KEY_STORE_MOVED = "play_store_moved_to_drawer"

        const val BANNER_W = 320
        const val BANNER_H = 180
        const val SAMPLE_W = 64
        const val SAMPLE_H = 36
        const val ICON_SIZE = 144
    }
}
