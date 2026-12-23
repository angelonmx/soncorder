package com.angelonmx.soncorder.domain.recorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Context.NOTIFICATION_SERVICE
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.permissionx.guolindev.PermissionX
import dagger.hilt.android.qualifiers.ApplicationContext
import com.angelonmx.soncorder.MainActivity
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.data.recorder.RecordingControlBroadcastReceiver
import com.angelonmx.soncorder.recorder.domain.recorder.RecordingNotificationsManager
import com.angelonmx.soncorder.recorder.domain.recorder.RecordingState
import javax.inject.Inject

private const val REC_IN_PROGRESS_CHANNEL_ID = "com.angelonmx.soncorder.inprogress"
private const val REC_ABRUPT_STOP_CHANNEL_ID = "com.angelonmx.soncorder.stopped"
private const val REC_STOPPED_LOW_BATTERY_OR_STORAGE_NOTIFICATION_ID = 1
private const val REC_PAUSED_INCOMING_CALL_NOTIFICATION_ID = 2
const val PERSISTENT_NOTIFICATION_ID = 100

class RecordingNotificationsManagerImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : RecordingNotificationsManager {

    /**
     * create a notification channel for the persistent notification that is
     * shown while the recording is in progress or paused
     */
    fun createRecInProgressNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Create the NotificationChannel.
            val name = context.getString(R.string.notif_channel_status_name)
            val descriptionText = context.getString(R.string.notif_channel_status_desc)
            val importance = NotificationManager.IMPORTANCE_HIGH
            val mChannel = NotificationChannel(REC_IN_PROGRESS_CHANNEL_ID, name, importance)
            mChannel.description = descriptionText
            // Register the channel with the system. You can't change the importance
            // or other notification behaviors after this.
            val notificationManager = context.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(mChannel)
        }
    }

    fun createPrematureStopNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Create the NotificationChannel.
            val name = context.getString(R.string.notif_channel_stop_name)
            val descriptionText =
                context.getString(R.string.notif_channel_stop_desc)
            val importance = NotificationManager.IMPORTANCE_HIGH
            val mChannel = NotificationChannel(REC_ABRUPT_STOP_CHANNEL_ID, name, importance)
            mChannel.description = descriptionText
            // Register the channel with the system. You can't change the importance
            // or other notification behaviors after this.
            val notificationManager = context.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(mChannel)
        }
    }

    override fun sendNotificationAboutPausingOnCall() {
        if (PermissionX.isGranted(context, PermissionX.permission.POST_NOTIFICATIONS)) {
            NotificationCompat.Builder(context, REC_ABRUPT_STOP_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(context.getString(R.string.notif_paused_on_call_title))
                .setContentText(context.getString(R.string.notif_paused_on_call_text))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        0,
                        Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE
                    )
                )
                .setAutoCancel(true)
                .build().also { notification ->
                    NotificationManagerCompat.from(context)
                        .notify(REC_PAUSED_INCOMING_CALL_NOTIFICATION_ID, notification)
                }
        }
    }

    override fun cancelPausedOnIncomingCallNotification() {
        NotificationManagerCompat.from(context).cancel(REC_PAUSED_INCOMING_CALL_NOTIFICATION_ID)
    }

    override fun sendAbruptStopNotification(explanation: String) {
// todo: can we somehow make it so that PermissionX check
        //  tells compiler that permission is granted and removes this highlight?
        if (PermissionX.isGranted(context, PermissionX.permission.POST_NOTIFICATIONS)) {
            NotificationCompat.Builder(context, REC_ABRUPT_STOP_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(context.getString(R.string.notif_stopped_title))
                .setContentText(explanation)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        0,
                        Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE
                    )
                )
                .setAutoCancel(true)
                .build().also { notification ->
                    NotificationManagerCompat.from(context)
                        .notify(REC_STOPPED_LOW_BATTERY_OR_STORAGE_NOTIFICATION_ID, notification)
                }
        }
    }

    /**
     * should happen after toggling rec/pause or every second to update timer
     */
    override fun updateNotification(
        state: RecordingState,
        supportsPausing: Boolean,
        elapsedMs: Long?,
    ) {
        NotificationManagerCompat.from(context).notify(
            PERSISTENT_NOTIFICATION_ID, buildPersistentNotification(state, supportsPausing, elapsedMs)
        )
    }

    /** Quita la notificacion fija. Se llama cuando el servicio termina. */
    override fun cancelPersistentNotification() {
        NotificationManagerCompat.from(context).cancel(PERSISTENT_NOTIFICATION_ID)
    }

    fun buildPersistentNotification(
        state: RecordingState,
        supportsPausing: Boolean,
        elapsedMs: Long? = null,
    ): Notification {
        val recording = state is RecordingState.Recording
        val paused = state is RecordingState.Paused
        val active = recording || paused

        // la notificacion dice lo que de verdad esta pasando: grabando, pausado
        // o nada en curso. Nunca un estado fijo.
        val titleText = when {
            recording -> context.getString(R.string.notif_recording_in_progress)
            paused -> context.getString(R.string.notif_recording_paused)
            state is RecordingState.Preparing -> context.getString(R.string.notif_preparing)
            else -> context.getString(R.string.notif_nothing_recording)
        }

        val recPauseToggleActionText = when {
            recording -> context.getString(R.string.notif_action_pause)
            paused -> context.getString(R.string.notif_action_resume)
            else -> ""
        }

        val notificationB = NotificationCompat.Builder(context, REC_IN_PROGRESS_CHANNEL_ID)
            // Create the notification to display while the service is running
            .setOngoing(true)
            .setSmallIcon(R.drawable.ic_microphone)
            .setContentTitle(titleText)
            .apply {
                // la duracion solo tiene sentido mientras hay grabacion o pausa
                if (active && elapsedMs != null) setContentText(elapsedWords(elapsedMs))
                setShowWhen(false)
            }
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE
                )
            )

        // los botones solo sirven si de verdad hay una grabacion
        if (active) {
            // todo: make it always once we re-implement recording with a lower-level api
            if (supportsPausing) {
                val toggleRecPauseIntent =
                    Intent(RecordingControlBroadcastReceiver.ACTION_PAUSE_OR_RESUME)
                notificationB.addAction(
                    R.drawable.ic_pause,
                    recPauseToggleActionText,
                    PendingIntent.getBroadcast(
                        context,
                        0,
                        toggleRecPauseIntent,
                        PendingIntent.FLAG_IMMUTABLE
                    )
                )
            }

            val stopIntent = Intent(RecordingControlBroadcastReceiver.ACTION_STOP)
            notificationB.addAction(
                R.drawable.ic_stop,
                context.getString(R.string.notif_action_stop),
                PendingIntent.getBroadcast(context, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE)
            )
        }

        return notificationB.build()
    }

    /**
     * El tiempo en palabras: "1 hora 5 minutos 3 segundos", "24 minutos 30
     * segundos", "8 segundos".
     */
    private fun elapsedWords(millis: Long): String {
        val totalSeconds = (millis / 1000).coerceAtLeast(0)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        val parts = mutableListOf<String>()
        if (hours > 0) parts.add(amount(R.plurals.notif_elapsed_hours, hours))
        if (minutes > 0) parts.add(amount(R.plurals.notif_elapsed_minutes, minutes))
        if (seconds > 0 || parts.isEmpty()) {
            parts.add(amount(R.plurals.notif_elapsed_seconds, seconds))
        }
        return parts.joinToString(" ")
    }

    private fun amount(id: Int, value: Long): String =
        context.resources.getQuantityString(id, value.toInt(), value.toInt())

}
