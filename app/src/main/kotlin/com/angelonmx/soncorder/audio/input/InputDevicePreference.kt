package com.angelonmx.soncorder.audio.input

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Que dispositivo de entrada pide el perfil. Es una preferencia estable: se
 * guarda el tipo de dispositivo, nunca un identificador que pueda dejar de
 * existir cuando se desconecta un Bluetooth.
 */
enum class InputDevicePreference(val audioDeviceType: Int?) {
    /** Lo de siempre: el sistema decide segun la ruta. */
    SYSTEM(null),
    BUILTIN_MIC(AudioDeviceInfo.TYPE_BUILTIN_MIC),
    BLUETOOTH_SCO(AudioDeviceInfo.TYPE_BLUETOOTH_SCO),
    WIRED_HEADSET(AudioDeviceInfo.TYPE_WIRED_HEADSET),
    USB_DEVICE(AudioDeviceInfo.TYPE_USB_DEVICE),
    USB_HEADSET(AudioDeviceInfo.TYPE_USB_HEADSET),
    ;

    companion object {
        fun fromName(raw: String?): InputDevicePreference =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

/**
 * Busca el dispositivo que pide el perfil entre los que el telefono reporta
 * en ese momento. Si ya no esta, devuelve null y la grabacion sigue con la
 * decision de Android: nunca se falla por un dispositivo que se desconecto.
 */
@Singleton
class InputDeviceResolver @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {

    fun availableInputDevices(): List<AudioDeviceInfo> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return emptyList()
        return runCatching {
            val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            manager.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.isSource }
        }.getOrDefault(emptyList())
    }

    /** Tipos de dispositivo de entrada que el telefono reporta ahora. */
    fun availableTypes(): List<Int> =
        availableInputDevices().map { it.type }.distinct().sorted()

    /** null = dejar que decida Android. */
    fun resolve(preference: InputDevicePreference): AudioDeviceInfo? {
        val type = preference.audioDeviceType ?: return null
        return availableInputDevices().firstOrNull { it.type == type }
    }

    /** Si la preferencia pide un dispositivo que ahora mismo no esta. */
    fun isMissing(preference: InputDevicePreference): Boolean =
        preference != InputDevicePreference.SYSTEM && resolve(preference) == null
}
