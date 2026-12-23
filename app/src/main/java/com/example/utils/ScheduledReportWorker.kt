package com.example.utils

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.ReportGenerationHistoryEntity
import com.example.data.repository.Stage5Repository
import com.example.domain.ReportDatePreset
import com.example.domain.ReportDateRangeCalculator
import com.example.domain.Stage5AnalyticsEngine
import com.example.domain.ValuationMethod
import java.util.concurrent.TimeUnit

/**
 * Offline WorkManager worker that executes due Scheduled Reports locally,
 * saves PDF/XLSX/CSV files into app cache, logs ReportGenerationHistory,
 * and posts a local notification for preview. NEVER auto-emails or auto-shares.
 */
class ScheduledReportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) {
            cancel(applicationContext)
            return Result.success()
        }
        val db = AppDatabase.getInstance(applicationContext)
        val repo = Stage5Repository(db)
        repo.ensureDefaultsSeeded()
        val due = repo.getDueScheduledReports()
        if (due.isEmpty()) return Result.success()

        ensureChannel(applicationContext)
        val snapshot = repo.loadSnapshot()
        val prefs = snapshot.preferences
        val valMethod = ValuationMethod.entries.firstOrNull { it.name == prefs.defaultValuationMethod }
            ?: ValuationMethod.WEIGHTED_AVERAGE

        var notifId = 5100
        for (schedule in due) {
            runCatching {
                val preset = when (schedule.reportType.uppercase()) {
                    "DAILY_SALES" -> ReportDatePreset.TODAY
                    "WEEKLY_SALES" -> ReportDatePreset.LAST_7_DAYS
                    else -> ReportDatePreset.THIS_MONTH
                }
                val range = ReportDateRangeCalculator.resolve(preset)
                val bundle = Stage5AnalyticsEngine.computeBundle(snapshot, range, valMethod)
                val spec = repo.buildScheduledExportSpec(schedule.reportType, snapshot, bundle)
                val file = when (schedule.outputFormat.uppercase()) {
                    "XLSX" -> Stage5ExportManager.exportXlsx(applicationContext, spec, privacySafe = prefs.privacySafeExports)
                    "CSV" -> Stage5ExportManager.exportCsv(applicationContext, spec, privacySafe = prefs.privacySafeExports)
                    else -> Stage5ExportManager.exportPdf(applicationContext, spec, snapshot.settings, privacySafe = prefs.privacySafeExports)
                }
                repo.recordReportHistory(
                    ReportGenerationHistoryEntity(
                        reportType = schedule.reportType,
                        title = schedule.title,
                        format = schedule.outputFormat.uppercase(),
                        dateRangeLabel = spec.dateRangeLabel,
                        filePath = file.absolutePath,
                        rowCount = spec.rows.size,
                        generatedBy = "Scheduled Worker",
                        isScheduled = true,
                        storeId = prefs.activeStoreId
                    )
                )
                repo.markScheduledReportExecuted(schedule, file.absolutePath)

                if (schedule.notifyEnabled) {
                    postLocalNotification(
                        applicationContext,
                        notifId++,
                        "${schedule.title} Ready",
                        "Generated ${schedule.outputFormat.uppercase()} offline (${spec.rows.size} rows). Open Reports to preview or share."
                    )
                }
            }
        }
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "medicare_pro_scheduled_reports"
        const val CHANNEL_REPORTS = "scheduled_reports"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val ch = NotificationChannel(
                    CHANNEL_REPORTS,
                    "Scheduled Business Reports",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Offline alerts when scheduled pharmacy reports finish generating."
                }
                nm.createNotificationChannel(ch)
            }
        }

        fun schedulePeriodic(context: Context) {
            if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) {
                cancel(context)
                return
            }
            runCatching {
                ensureChannel(context)
                val req = PeriodicWorkRequestBuilder<ScheduledReportWorker>(6, TimeUnit.HOURS).build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    req
                )
            }
        }

        fun cancel(context: Context) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            }
        }

        private fun postLocalNotification(context: Context, id: Int, title: String, body: String) {
            if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val notif = NotificationCompat.Builder(context, CHANNEL_REPORTS)
                .setSmallIcon(R.drawable.ic_stat_medicare)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .build()
            runCatching { NotificationManagerCompat.from(context).notify(id, notif) }
        }
    }
}
