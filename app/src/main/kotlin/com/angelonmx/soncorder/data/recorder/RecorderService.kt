package com.angelonmx.soncorder.data.recorder

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import com.angelonmx.soncorder.domain.recorder.PERSISTENT_NOTIFICATION_ID
import com.angelonmx.soncorder.recorder.domain.recorder.RecordAudioUseCase
import com.angelonmx.soncorder.domain.recorder.RecordingNotificationsManagerImpl
import com.angelonmx.soncorder.recorder.domain.recorder.RecordingState
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class RecorderService : LifecycleService() {

    @Inject
    lateinit var recordAudioUseCase: RecordAudioUseCase

    @Inject
    lateinit var notificationsManager: RecordingNotificationsManagerImpl

    /** Si el perfil permite pausar; se guarda para repintar la notificacion. */
    private var supportsPausing = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        // todo: move elsewhere? only need to happen once, really
        notificationsManager.createRecInProgressNotificationChannel()
        notificationsManager.createPrematureStopNotificationChannel()

        val foregroundServiceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0

        // we only move service to foreground after the recording was successfully started
        try {
            ServiceCompat.startForeground(
                this, PERSISTENT_NOTIFICATION_ID,
                notificationsManager.buildPersistentNotification(
                    RecordingState.Recording(false),
                    false,
                ), foregroundServiceType
            )
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && e is ForegroundServiceStartNotAllowedException
            ) {
                e.printStackTrace()
                // App not in a valid state to start foreground service
                // (e.g. started from bg)
            }
            e.printStackTrace()
            stopSelf()
        }

        lifecycleScope.launch {
            recordAudioUseCase.state.collect {
                if (it is RecordingState.Stopping) {
                    stopSelf()
                }
            }
        }

        val supportsPausing = recordAudioUseCase.start()
        this.supportsPausing = supportsPausing

        // update to add pause btn if supported
        notificationsManager.updateNotification(
            recordAudioUseCase.state.value, supportsPausing, recordAudioUseCase.timer.value
        )

        // la duracion en la notificacion, segundo a segundo
        lifecycleScope.launch {
            var lastSecond = -1L
            recordAudioUseCase.timer.collect { millis ->
                val second = millis / 1000
                if (second != lastSecond) {
                    lastSecond = second
                    notificationsManager.updateNotification(
                        recordAudioUseCase.state.value, supportsPausing, millis,
                    )
                }
            }
        }

        return START_NOT_STICKY
    }


    /**
     * Si el usuario cierra las apps recientes, la grabacion sigue: el servicio
     * se queda en primer plano y solo se detiene cuando el usuario la para.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (recordAudioUseCase.state.value !is RecordingState.Stopping) {
            notificationsManager.updateNotification(
                recordAudioUseCase.state.value,
                supportsPausing,
                recordAudioUseCase.timer.value,
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        recordAudioUseCase.onDestroy()
    }

}
