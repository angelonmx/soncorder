package com.angelonmx.soncorder

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** La pantalla Permisos: cuatro permisos, cada uno con su estado y su boton. */
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class PermissionsScreenTest {

    private fun inflate(): View {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val themed = ContextThemeWrapper(base, R.style.Theme_RecordingStudio)
        return LayoutInflater.from(themed).inflate(R.layout.fragment_permissions, null, false)
    }

    @Test
    fun `muestra los cuatro permisos`() {
        val view = inflate()

        val titulos = listOf(
            R.id.perm_mic_title to "Micrófono",
            R.id.perm_notifications_title to "Notificaciones",
            R.id.perm_battery_title to "Optimización de batería",
            R.id.perm_install_title to "Instalar aplicaciones desconocidas",
        )
        for ((id, esperado) in titulos) {
            assertEquals(esperado, view.findViewById<TextView>(id).text.toString())
        }

        // cada uno con su estado y su boton
        for (id in listOf(
            R.id.perm_mic_state, R.id.perm_notifications_state,
            R.id.perm_battery_state, R.id.perm_install_state,
        )) {
            assertTrue(view.findViewById<TextView>(id) != null)
        }
        for (id in listOf(
            R.id.perm_mic_action, R.id.perm_notifications_action,
            R.id.perm_battery_action, R.id.perm_install_action,
        )) {
            assertTrue(view.findViewById<View>(id) != null)
        }
    }

    @Test
    fun `dibuja la pantalla a un png para revisarla`() {
        val view = inflate()
        view.findViewById<TextView>(R.id.perm_mic_state).text = "Concedido"
        view.findViewById<TextView>(R.id.perm_notifications_state).text = "Concedido"
        view.findViewById<TextView>(R.id.perm_battery_state).text = "Denegado"
        view.findViewById<TextView>(R.id.perm_install_state).text = "Denegado"

        val width = 1080
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        view.layout(0, 0, width, view.measuredHeight)

        val bitmap = Bitmap.createBitmap(width, view.measuredHeight, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        view.draw(Canvas(bitmap))

        val salida = File(System.getProperty("java.io.tmpdir"), "permisos-1.0.3.png")
        salida.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(salida.length() > 0)
    }
}
