package com.angelonmx.soncorder

import com.angelonmx.soncorder.audio.input.InputDevicePreference
import com.angelonmx.soncorder.profiles.data.ProfileJson
import com.angelonmx.soncorder.profiles.domain.RecordingProfile
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El ajuste de dispositivo de entrada se guarda como preferencia estable. */
@Config(sdk = [33])
@RunWith(RobolectricTestRunner::class)
class ProfileInputDeviceTest {

    @Test
    fun `sin ajuste guardado se decide como Android`() {
        assertEquals(InputDevicePreference.SYSTEM, InputDevicePreference.fromName(null))
        assertEquals(InputDevicePreference.SYSTEM, InputDevicePreference.fromName(""))
        assertEquals(InputDevicePreference.SYSTEM, InputDevicePreference.fromName("BLUETOOTH_QUE_YA_NO_EXISTE"))
    }

    @Test
    fun `el perfil guarda y recupera su dispositivo de entrada`() {
        val profile = RecordingProfile.defaults().first { it.name == "Tipo Apple" }
            .copy(inputDevice = InputDevicePreference.BUILTIN_MIC.name)

        val json = ProfileJson.toJson(profile)
        val restored = ProfileJson.fromJson(json)!!

        assertEquals(InputDevicePreference.BUILTIN_MIC, restored.inputDevicePreference)
        assertEquals(profile.name, restored.name)
        assertEquals(profile.containerId, restored.containerId)
    }

    @Test
    fun `un perfil viejo sin el campo sigue abriendo`() {
        val profile = RecordingProfile.defaults().first { it.name == "Tipo Apple" }
        val json = ProfileJson.toJson(profile).apply { remove("inputDevice") }

        val restored = ProfileJson.fromJson(json)!!

        assertEquals(InputDevicePreference.SYSTEM, restored.inputDevicePreference)
    }
}
