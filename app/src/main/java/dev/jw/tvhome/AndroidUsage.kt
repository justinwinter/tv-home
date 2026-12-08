package dev.jw.tvhome

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process

/** Reads app launches from Android's usage records. Needs the usage-access grant (install-tv.sh gives it). */
class AndroidUsage(private val context: Context) : UsageSource {

    private fun allowed(): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }

    override fun launches(since: Long, until: Long): List<Launch>? {
        if (!allowed()) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val events = usm.queryEvents(since, until) ?: return null
        val out = ArrayList<Launch>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) out.add(Launch(e.packageName, e.timeStamp))
        }
        return out
    }
}

/** Keeps the ranking in the launcher's own preferences. */
class PrefsRankStore(context: Context) : RankStore {
    private val prefs = context.getSharedPreferences("home_rank", Context.MODE_PRIVATE)

    override var order: List<String>
        get() = prefs.getString("order", null)?.split(',')?.filter { it.isNotEmpty() } ?: emptyList()
        set(v) = prefs.edit().putString("order", v.joinToString(",")).apply()

    override var lastRankAt: Long
        get() = prefs.getLong("rank_at", 0L)
        set(v) = prefs.edit().putLong("rank_at", v).apply()

    override var lastScanAt: Long
        get() = prefs.getLong("scan_at", 0L)
        set(v) = prefs.edit().putLong("scan_at", v).apply()

    override var ledger: Map<String, Int>
        get() = prefs.getString("ledger", null)?.split(';')?.mapNotNull {
            val i = it.lastIndexOf('=')
            if (i < 0) null else it.substring(0, i) to (it.substring(i + 1).toIntOrNull() ?: return@mapNotNull null)
        }?.toMap() ?: emptyMap()
        set(v) = prefs.edit().putString("ledger", v.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()
}
