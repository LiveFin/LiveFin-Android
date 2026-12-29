package com.livefin.android.data.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.livefin.android.data.api.JellyfinApiClient
import com.livefin.android.data.storage.SecureStorage
import kotlinx.serialization.encodeToString
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Port of LiveFin iOS BGAppRefreshTask ("com.livefin.app.epgrefresh"):
 * refreshes yesterday, today, and tomorrow's EPG JSON files into cacheDir/GuideCache
 * and prunes cached day files older than 14 days.
 */
class EpgRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val storage = SecureStorage(applicationContext)
        val creds = storage.loadCredentials() ?: return Result.success()
        val api = JellyfinApiClient(storage.deviceId, storage.deviceName).apply {
            configure(creds.serverUrl, creds.accessToken, creds.userId)
        }

        val cacheDir = storage.guideCacheDirectory()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val fmt = DateTimeFormatter.ISO_LOCAL_DATE

        for (offset in -1L..1L) {
            val day = today.plusDays(offset)
            val start = day.atStartOfDay(zone).toInstant()
            val end = day.plusDays(1).atStartOfDay(zone).toInstant()
            val programs = api.getLiveTvPrograms(
                minEndDate = start,
                maxStartDate = end,
                limit = 5000,
                enableImages = false
            ).getOrNull() ?: continue

            val target = File(cacheDir, "epg_day_${fmt.format(day)}.json")
            val tmp = File(cacheDir, "epg_day_${fmt.format(day)}.tmp")
            runCatching {
                tmp.writeText(api.json.encodeToString(programs))
                tmp.renameTo(target)
            }
        }

        // Prune cache files older than 14 days
        val cutoffMs = System.currentTimeMillis() - 14L * 24L * 3600L * 1000L
        cacheDir.listFiles()?.forEach { file ->
            if (file.name.startsWith("epg_day_") && file.lastModified() < cutoffMs) {
                file.delete()
            }
        }
        return Result.success()
    }
}
