package com.livefin.android.data.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.livefin.android.MainActivity
import com.livefin.android.R

object LiveFinNotifications {
    const val CHANNEL_REMINDERS = "livefin_program_reminders"
    const val CHANNEL_DVR = "livefin_dvr_status"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val reminderChannel = NotificationChannel(
                CHANNEL_REMINDERS,
                "Program Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts before your scheduled Live TV programs start."
            }
            val dvrChannel = NotificationChannel(
                CHANNEL_DVR,
                "DVR Recordings",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications when Live TV DVR recordings finish."
            }
            nm.createNotificationChannel(reminderChannel)
            nm.createNotificationChannel(dvrChannel)
        }
    }
}

class ProgramReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val title = inputData.getString(KEY_TITLE) ?: return Result.success()
        val body = inputData.getString(KEY_BODY) ?: "Starting soon on LiveFin"
        val programId = inputData.getString(KEY_PROGRAM_ID)
        val channelId = inputData.getString(KEY_CHANNEL_ID)
        val autoPlay = inputData.getBoolean(KEY_AUTO_PLAY, false)
        val channel = inputData.getString(KEY_NOTIF_CHANNEL) ?: LiveFinNotifications.CHANNEL_REMINDERS

        LiveFinNotifications.ensureChannels(applicationContext)

        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_PROGRAM_ID, programId)
            putExtra(EXTRA_CHANNEL_ID, channelId)
            putExtra(EXTRA_AUTO_PLAY, autoPlay)
        }
        val pi = PendingIntent.getActivity(
            applicationContext,
            (programId ?: title).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, channel)
            .setSmallIcon(R.drawable.livefin_logo)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext)
                .notify((programId ?: title).hashCode(), notification)
        }
        return Result.success()
    }

    companion object {
        const val KEY_TITLE = "title"
        const val KEY_BODY = "body"
        const val KEY_PROGRAM_ID = "program_id"
        const val KEY_CHANNEL_ID = "channel_id"
        const val KEY_AUTO_PLAY = "auto_play"
        const val KEY_NOTIF_CHANNEL = "notif_channel"

        const val EXTRA_PROGRAM_ID = "livefin_extra_program_id"
        const val EXTRA_CHANNEL_ID = "livefin_extra_channel_id"
        const val EXTRA_AUTO_PLAY = "livefin_extra_auto_play"
    }
}
