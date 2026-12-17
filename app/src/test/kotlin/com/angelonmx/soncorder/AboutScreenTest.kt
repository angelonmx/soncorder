package com.angelonmx.soncorder

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * La pantalla Acerca de: cuatro datos y dos botones, sin creditos a personas.
 * Tambien dibuja la pantalla a un PNG para revisarla a ojo.
 */
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class AboutScreenTest {

    private fun inflate(): View {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val themed = ContextThemeWrapper(base, R.style.Theme_RecordingStudio)
        return LayoutInflater.from(themed).inflate(R.layout.fragment_about, null, false)
    }

    @Test
    fun `muestra los cuatro datos y los dos botones`() {
        val view = inflate()

        assertNotNull(view.findViewById<TextView>(R.id.about_installed_abi))
        assertNotNull(view.findViewById<TextView>(R.id.about_device_abi))
        assertNotNull(view.findViewById<TextView>(R.id.about_version))
        assertNotNull(view.findViewById<TextView>(R.id.about_version_code))

        assertEquals(
            "Arquitectura instalada",
            view.findViewById<TextView>(R.id.about_label_installed_abi).text.toString(),
        )
        assertEquals(
            "Arquitectura del dispositivo",
            view.findViewById<TextView>(R.id.about_label_device_abi).text.toString(),
        )
        assertEquals(
            "Versión",
            view.findViewById<TextView>(R.id.about_label_version).text.toString(),
        )
        assertEquals(
            "Código de versión",
            view.findViewById<TextView>(R.id.about_label_version_code).text.toString(),
        )

        val repo = view.findViewById<Button>(R.id.about_repo_link)
        val original = view.findViewById<Button>(R.id.about_original_link)
        assertTrue(repo.text.toString().contains("SonCorder"))
        assertTrue(original.text.toString().contains("RecordingStudio"))
    }

    @Test
    fun `no queda ningun credito de autor`() {
        val view = inflate()

        val textos = StringBuilder()
        fun recorrer(v: View) {
            if (v is TextView) textos.append(v.text).append('\n')
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    recorrer(v.getChildAt(i))
                }
            }
        }
        recorrer(view)

        val todo = textos.toString()
        assertTrue("no debe decir Angel", !todo.contains("Ángel", ignoreCase = true))
        assertTrue("no debe decir desarroll", !todo.contains("desarroll", ignoreCase = true))
        assertTrue("no debe decir variante", !todo.contains("ariante", ignoreCase = true))
        assertTrue("no debe decir tipo de build", !todo.contains("tipo de build", ignoreCase = true))
        // la licencia y los creditos de bibliotecas se quedan
        assertTrue(todo.contains("GNU General Public License"))
        assertTrue(todo.contains("Shine"))
    }

    @Test
    fun `dibuja la pantalla a un png para revisarla`() {
        val view = inflate()
        view.findViewById<TextView>(R.id.about_app_name).text = "SonCorder"
        view.findViewById<TextView>(R.id.about_installed_abi).text = "arm64-v8a"
        view.findViewById<TextView>(R.id.about_device_abi).text = "arm64-v8a, armeabi-v7a"
        view.findViewById<TextView>(R.id.about_version).text = BuildConfig.VERSION_NAME
        view.findViewById<TextView>(R.id.about_version_code).text =
            BuildConfig.VERSION_CODE.toString()

        val width = 1080
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        view.layout(0, 0, width, view.measuredHeight)

        val bitmap = Bitmap.createBitmap(width, view.measuredHeight, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        view.draw(Canvas(bitmap))

        val salida = File(System.getProperty("java.io.tmpdir"), "about-1.0.1.png")
        salida.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("el png debe existir", salida.length() > 0)
        println("PNG: " + salida.absolutePath)
    }
}
