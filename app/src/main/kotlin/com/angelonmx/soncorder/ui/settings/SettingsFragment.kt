package com.angelonmx.soncorder.ui.settings

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import com.permissionx.guolindev.PermissionX
import dagger.hilt.android.AndroidEntryPoint
import com.angelonmx.soncorder.BuildConfig
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.recorder.domain.settings.UserSettingsReadRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@AndroidEntryPoint
class SettingsFragment : PreferenceFragmentCompat() {

    @Inject
    lateinit var settings: UserSettingsReadRepository

    @Inject
    lateinit var importHandler: ImportFileSettingHandler

    @Inject
    lateinit var backupManager: com.angelonmx.soncorder.backup.BackupManager

    private val createProfilesFile = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri ?: return@registerForActivityResult
        writeTo(uri, backupManager.exportProfilesJson(), R.string.settings_export_profiles_done)
    }

    private val createBackupFile = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri ?: return@registerForActivityResult
        writeTo(uri, backupManager.exportBackupJson(), R.string.settings_export_backup_done)
    }

    private val openProfilesFile = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@registerForActivityResult
        val raw = readFrom(uri) ?: return@registerForActivityResult
        backupManager.importProfilesJson(raw)
            .onSuccess { count ->
                toast(getString(R.string.settings_import_profiles_done, count))
            }
            .onFailure { error ->
                toast(error.message ?: getString(R.string.settings_import_failed))
            }
    }

    private val openBackupFile = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@registerForActivityResult
        val raw = readFrom(uri) ?: return@registerForActivityResult
        backupManager.importBackupJson(raw)
            .onSuccess { result ->
                toast(
                    getString(
                        R.string.settings_import_backup_done,
                        result.profilesImported,
                        result.foldersImported,
                    )
                )
            }
            .onFailure { error ->
                toast(error.message ?: getString(R.string.settings_import_failed))
            }
    }

    private fun writeTo(uri: android.net.Uri, content: String, messageRes: Int) {
        runCatching {
            requireContext().contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(content.toByteArray())
            }
        }.onSuccess { toast(getString(messageRes)) }
            .onFailure { toast(getString(R.string.settings_export_failed)) }
    }

    private fun readFrom(uri: android.net.Uri): String? = runCatching {
        requireContext().contentResolver.openInputStream(uri)?.use { stream ->
            stream.readBytes().toString(Charsets.UTF_8)
        }
    }.onFailure { toast(getString(R.string.settings_import_failed)) }.getOrNull()

    private fun toast(text: String) {
        android.widget.Toast.makeText(requireContext(), text, android.widget.Toast.LENGTH_LONG).show()
    }

    private var rootKey: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        importHandler.attach(this@SettingsFragment)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewLifecycleOwner.lifecycleScope.launch {
            delay(150.milliseconds) // let animation finish

            setPreferencesFromResource(R.xml.preferences, rootKey)

            findPreference<SwitchPreferenceCompat>(getString(R.string.pause_on_call_pref_key))?.run {

                // MediaRecorder doesn't support pausing before N.
                // once we re-implement recording with AudioRecord + MediaCodec, we can
                // remove this
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                    this.isChecked = false
                    this.isEnabled = false
                }

                // todo: check if the permission was not removed
                //  bc the app was accessed too long ago? or better yet
                //   reimpl with audio context

                onPreferenceChangeListener =
                    Preference.OnPreferenceChangeListener { pref, newValue ->
                        if (newValue == false) return@OnPreferenceChangeListener true

                        // make sure we have the permission to monitor calls.
                        // todo: re-implement with audio focus and we will not need the permission

                        val permissionCheck = ContextCompat.checkSelfPermission(
                            requireContext(),
                            android.Manifest.permission.READ_PHONE_STATE
                        )

                        if (permissionCheck == PackageManager.PERMISSION_GRANTED) {
                            true
                        } else {
                            PermissionX.init(this@SettingsFragment)
                                .permissions(android.Manifest.permission.READ_PHONE_STATE)
                                .onExplainRequestReason { scope, deniedList ->
                                    scope.showRequestReasonDialog(
                                        deniedList,
                                        message = getString(R.string.phone_state_permission_rationale),
                                        positiveText = getString(android.R.string.ok)
                                    )
                                }.onForwardToSettings { scope, deniedList ->
                                    scope.showForwardToSettingsDialog(
                                        deniedList,
                                        message = getString(
                                            R.string.permissions_rationale_grant_in_settings,
                                            getString(R.string.phone_state_permission_rationale)
                                        ),
                                        positiveText = getString(android.R.string.ok),
                                        negativeText = getString(android.R.string.cancel)
                                    )
                                }.request { allGranted: Boolean, grantedList, deniedList ->


                                    if (allGranted) {
                                        // enable the setting
                                        preferenceManager.sharedPreferences?.edit {
                                            putBoolean(
                                                getString(R.string.pause_on_call_pref_key),
                                                true
                                            )
                                        }
                                        findPreference<SwitchPreferenceCompat>(getString(R.string.pause_on_call_pref_key))!!.isChecked =
                                            true
                                    }
                                }

                            false // do not enable until permission is granted
                        }
                    }
            }

            findPreference<Preference>("export_profiles")?.setOnPreferenceClickListener {
                createProfilesFile.launch(backupManager.profilesFileName())
                true
            }

            findPreference<Preference>("import_profiles")?.setOnPreferenceClickListener {
                openProfilesFile.launch(arrayOf("application/json", "*/*"))
                true
            }

            findPreference<Preference>("export_backup")?.setOnPreferenceClickListener {
                createBackupFile.launch(backupManager.backupFileName())
                true
            }

            findPreference<Preference>("import_backup")?.setOnPreferenceClickListener {
                openBackupFile.launch(arrayOf("application/json", "*/*"))
                true
            }

            findPreference<Preference>("permissions_screen")?.setOnPreferenceClickListener {
                androidx.navigation.fragment.NavHostFragment.findNavController(this@SettingsFragment)
                    .navigate(R.id.navigation_permissions)
                true
            }

            findPreference<Preference>("import_audio_file")?.setOnPreferenceClickListener {
                importHandler.launchImport()
                true
            }

            findPreference<Preference>("recordings_location")?.apply {
                val path = com.angelonmx.soncorder.recording.StoragePaths.baseRelativePath
                    .trimEnd('/')
                summary = path
                setOnPreferenceClickListener {
                    val clipboard = requireContext()
                        .getSystemService(android.content.ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(
                        android.content.ClipData.newPlainText(
                            getString(R.string.recordings_location_title),
                            path,
                        )
                    )
                    toast(getString(R.string.recordings_location_copied))
                    true
                }
            }
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        this.rootKey = rootKey
    }

}
