package com.angelonmx.soncorder.updates

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import timber.log.Timber

/**
 * El final de una instalacion.
 *
 * `PackageInstaller` no devuelve nada de forma sincrona: se le da un
 * `PendingIntent` y contesta aqui. Hay tres finales posibles:
 *
 *  - el sistema quiere ensenar su pantalla de confirmacion
 *    (`STATUS_PENDING_USER_ACTION`), y hay que lanzar el Intent que viene
 *    dentro;
 *  - se instalo (`STATUS_SUCCESS`), y no hay nada que hacer porque el
 *    proceso de la app esta a punto de ser reemplazado;
 *  - fallo, y solo se anota en el registro: la actualizacion la pidio el
 *    usuario y la pantalla ya le ensena el error.
 */
class UpdateInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_RESULT) return
        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE,
        )
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_INTENT,
                    Intent::class.java,
                )
                if (confirm == null) {
                    Timber.w("instalacion sin Intent de confirmacion")
                    return
                }
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(confirm) }
                    .onFailure { Timber.w(it, "no se pudo abrir la confirmacion de instalacion") }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                Timber.i("actualizacion instalada")
            }

            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Timber.w("instalacion fallida (%d): %s", status, message)
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_RESULT = "com.angelonmx.soncorder.action.INSTALL_RESULT"
    }
}
