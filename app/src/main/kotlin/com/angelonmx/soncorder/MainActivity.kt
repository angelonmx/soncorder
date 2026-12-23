package com.angelonmx.soncorder

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.navigation.fragment.NavHostFragment
import androidx.drawerlayout.widget.DrawerLayout
import androidx.core.view.GravityCompat
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.navigation.NavController
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.setupWithNavController
import androidx.preference.PreferenceManager
import dagger.hilt.android.AndroidEntryPoint
import com.angelonmx.soncorder.common.ui.doOnApplyWindowInsets
import com.angelonmx.soncorder.ui.updates.UpdateDialogs
import com.angelonmx.soncorder.ui.updates.UpdatesFragment
import com.angelonmx.soncorder.updates.PostUpdateChangelog
import com.angelonmx.soncorder.updates.UpdateChecker
import com.angelonmx.soncorder.updates.UpdatePrefs
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.angelonmx.soncorder.databinding.ActivityMainBinding

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    @Inject
    lateinit var updatePrefs: UpdatePrefs

    private val pedirArchivosAudio = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            /*navigationBarStyle = SystemBarStyle.auto(
                lightScrim = R.color.md_theme_primary,
                darkScrim = R.color.md_theme_primary
            )*/
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWindowInsetsListener(binding.root)

        // todo: https://developer.android.com/guide/navigation/testing
        setSupportActionBar(binding.toolbar)

        val navHostFragment = binding.navHostFragmentActivityMain
            .getFragment<NavHostFragment>()
        val navController = navHostFragment.navController

        // Cada seccion es un destino de primer nivel del panel lateral
        val appBarConfiguration = AppBarConfiguration(
            setOf(
                R.id.navigation_record,
                R.id.navigation_folders,
                R.id.navigation_profiles,
                R.id.navigation_settings,
                R.id.navigation_about,
                R.id.navigation_updates,
            ),
            binding.drawerLayout,
        )

        binding.navView.setupWithNavController(navController)
        setupNavigation(navController, appBarConfiguration)

        PreferenceManager.setDefaultValues(this, R.xml.preferences, false)

        requestAudioPermissionIfNeeded()
        if (savedInstanceState == null) showPostUpdateChangelog(navController)
    }

    /**
     * En Android 13 o mas nuevo, sin permiso de archivos de audio la lista
     * solo ve las grabaciones que hizo esta instalacion: las que quedaron de
     * antes de reinstalar siguen en el telefono pero no aparecen. Se pide una
     * vez al abrir, y si dice que no, la pantalla de permisos lo puede pedir
     * despues.
     */
    private fun requestAudioPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val concedido = ContextCompat.checkSelfPermission(
            this, Manifest.permission.READ_MEDIA_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!concedido) pedirArchivosAudio.launch(Manifest.permission.READ_MEDIA_AUDIO)
    }

    /**
     * Al abrir la app, dos cosas en orden, como en Reloquence:
     *
     *  1. si la version instalada es nueva, se ensena una sola vez lo que trae;
     *  2. cuando ese dialogo se cierra, se busca si hay otra actualizacion y se
     *     avisa con el dialogo, con "Ahora no" delante.
     *
     * Nunca se instala nada sin que el usuario lo pida: "Actualizar ahora" abre
     * la pantalla de actualizaciones y ahi arranca la descarga.
     */
    private fun showPostUpdateChangelog(navController: NavController) {
        val pendiente = PostUpdateChangelog.pending(this, updatePrefs)
        if (pendiente == null) {
            checkUpdatesOnLaunch(navController)
            return
        }
        UpdateDialogs.changelog(this, pendiente) {
            PostUpdateChangelog.acknowledge(updatePrefs)
            checkUpdatesOnLaunch(navController)
        }
    }

    private fun checkUpdatesOnLaunch(navController: NavController) {
        if (!updatePrefs.checkOnStart) return

        lifecycleScope.launch {
            val result = UpdateChecker.check(applicationContext)
            updatePrefs.lastCheckAt = System.currentTimeMillis()
            if (result !is UpdateChecker.Result.Available) return@launch
            // si ya dijo "Ahora no" para esta version, no se le vuelve a
            // avisar al abrir; la busqueda a mano si la ensena
            if (result.info.versionCode == updatePrefs.skippedVersionCode) return@launch
            val info = result.info
            UpdateDialogs.updateAvailable(
                this@MainActivity,
                info,
                onInstall = {
                    navController.navigate(
                        R.id.navigation_updates,
                        Bundle().apply { putBoolean(UpdatesFragment.ARG_AUTO_INSTALL, true) },
                    )
                },
                onLater = { updatePrefs.skippedVersionCode = info.versionCode },
            )
        }
    }

    /**
     * Deja el panel lateral siempre alcanzable: el botón de menú (tres líneas) arriba
     * a la izquierda abre y cierra el panel, y en las pantallas internas ese mismo
     * botón se vuelve la flecha de atrás. El título de cada sección se pone aquí.
     */
    private fun setupNavigation(
        navController: NavController,
        appBarConfiguration: AppBarConfiguration,
    ) {
        val toggle = ActionBarDrawerToggle(
            this,
            binding.drawerLayout,
            binding.toolbar,
            R.string.nav_open_drawer,
            R.string.nav_close_drawer,
        )
        binding.drawerLayout.addDrawerListener(toggle)
        toggle.syncState()

        binding.toolbar.setNavigationOnClickListener {
            if (toggle.isDrawerIndicatorEnabled) {
                binding.drawerLayout.openDrawer(GravityCompat.START)
            } else if (!navController.navigateUp()) {
                binding.drawerLayout.closeDrawer(GravityCompat.START)
            }
        }

        // Al tocar un elemento del panel se navega y el panel se cierra solo
        binding.navView.setNavigationItemSelectedListener { item ->
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            androidx.navigation.ui.NavigationUI.onNavDestinationSelected(item, navController)
        }

        navController.addOnDestinationChangedListener { _, destination, _ ->
            val esPrincipal = appBarConfiguration.topLevelDestinations.contains(destination.id)
            binding.toolbar.title = destination.label ?: getString(R.string.app_name)
            toggle.isDrawerIndicatorEnabled = esPrincipal
        }
    }

    private fun applyWindowInsetsListener(rootView: View) {
        val orientation = resources.configuration.orientation
        val layoutDirection = resources.configuration.layoutDirection
        val isLeftToRight = layoutDirection == View.LAYOUT_DIRECTION_LTR

        ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars()
                        or WindowInsetsCompat.Type.displayCutout()
            )
            // Apply the insets as a margin to the view. This solution sets
            // only the bottom, left, and right dimensions, but you can apply whichever
            // insets are appropriate to your layout. You can also update the view padding
            // if that's more appropriate.


            v.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = insets.top

                /*
                 * we handle left margin ourselves if there is no nav rail there.
                 * if there is, the rail will handle insets itself.
                 * there is no nav rail there if we are in portrait mode, or in RTL
                 * layout (e.g. hebrew), bc in this case the rail is on the right.
                 */
                /*if (orientation == Configuration.ORIENTATION_PORTRAIT || resources.configuration.layoutDirection == Configuration.SCREENLAYOUT_LAYOUTDIR_RTL) {
                    leftMargin = insets.left
                }

                /*
                 * we handle right margin ourselves if there is no nav rail there.
                 * if there is, the rail will handle insets itself.
                 * there is no nav rail there if we are in portrait mode, or in LTR
                 * layout (default, e.g. for English), bc in this case the rail is on the left.
                 */
                if (orientation == Configuration.ORIENTATION_PORTRAIT || resources.configuration.layoutDirection == Configuration.SCREENLAYOUT_LAYOUTDIR_LTR) {
                    rightMargin = insets.right
                }*/

                if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
                    bottomMargin = insets.bottom // (handled by bottom app bar in vertical mode).

                    marginEnd = if (layoutDirection == View.LAYOUT_DIRECTION_LTR)
                        insets.right
                    else insets.left
                }
            }

            // Return CONSUMED if you don't want want the window insets to keep passing
            // down to descendant views.
            //WindowInsetsCompat.CONSUMED
            windowInsets // todo: subtract from them what i've consumed?
        }

        if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
            binding.navView.doOnApplyWindowInsets { view, windowInsets, initialPadding ->
                val cutoutInsets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.displayCutout()
                    or WindowInsetsCompat.Type.systemBars()
                )

                if (isLeftToRight) {
                    view.updatePadding(
                        left = initialPadding.left + cutoutInsets.left
                    )
                } else {
                    view.updatePadding(
                    right = initialPadding.right + cutoutInsets.right
                    )
                }

                windowInsets
            }

        }

    }

}
