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
        // la notificacion arranca con el estado real, no con un "grabando" fijo
        try {
            ServiceCompat.startForeground(
                this, PERSISTENT_NOTIFICATION_ID,
                notificationsManager.buildPersistentNotification(
                    recordAudioUseCase.state.value,
                    false,
                    recordAudioUseCase.timer.value,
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

        // cada cambio de estado repinta la notificacion: grabando, pausado o
        // nada en curso
        lifecycleScope.launch {
            recordAudioUseCase.state.collect { estado ->
                if (estado is RecordingState.Stopping) {
                    stopSelf()
                } else {
                    notificationsManager.updateNotification(
                        estado,
                        this@RecorderService.supportsPausing,
                        recordAudioUseCase.timer.value,
                    )
                }
            }
        }

        val supportsPausing = recordAudioUseCase.start()
        this.supportsPausing = supportsPausing

        // update to add pause btn if supported
        notificationsManager.updateNotification(
            recordAudioUseCase.state.value, supportsPausing, recordAudioUseCase.timer.value
        )

        // la duracion en la notificacion, segundo a segundo, solo mientras hay
        // grabacion o pausa (al parar el cronometro vuelve a cero y no debe
        // repintar la notificacion)
        lifecycleScope.launch {
            var lastSecond = -1L
            recordAudioUseCase.timer.collect { millis ->
                val estado = recordAudioUseCase.state.value
                if (estado !is RecordingState.Recording && estado !is RecordingState.Paused) {
                    return@collect
                }
                val second = millis / 1000
                if (second != lastSecond) {
                    lastSecond = second
                    notificationsManager.updateNotification(estado, supportsPausing, millis)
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

        // al terminar no debe quedar ninguna notificacion diciendo "grabando"
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        notificationsManager.cancelPersistentNotification()

        recordAudioUseCase.onDestroy()
    }

}
