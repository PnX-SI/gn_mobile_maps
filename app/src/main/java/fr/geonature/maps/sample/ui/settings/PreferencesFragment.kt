package fr.geonature.maps.sample.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.core.os.BundleCompat
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import fr.geonature.maps.sample.R
import fr.geonature.maps.sample.util.PreferencesUtils.updatePreferences
import fr.geonature.maps.settings.MapSettings
import fr.geonature.maps.util.MapSettingsPreferencesUtils
import org.tinylog.kotlin.Logger

/**
 * Global settings.
 *
 * @author S. Grimault
 */
class PreferencesFragment : PreferenceFragmentCompat() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setDefaultPreferences(arguments?.let {
            BundleCompat.getParcelable(
                it,
                ARG_MAP_SETTINGS,
                MapSettings::class.java
            )
        })
        updatePreferences(preferenceScreen)
        configurePermissions()
    }

    override fun onCreatePreferences(
        savedInstanceState: Bundle?,
        rootKey: String?
    ) {
        addPreferencesFromResource(fr.geonature.maps.osmdroid.R.xml.map_preferences)
        addPreferencesFromResource(R.xml.preferences_permissions)
        addPreferencesFromResource(R.xml.preferences_storage)
        addPreferencesFromResource(R.xml.preferences_about)
    }

    private fun setDefaultPreferences(appSettings: MapSettings?) {
        val context = context ?: return

        MapSettingsPreferencesUtils.setDefaultPreferences(
            context,
            MapSettings.Builder()
                .from(appSettings)
                .build(),
            preferenceScreen
        )
    }

    private fun configurePermissions() {
        preferenceScreen.findPreference<Preference>(getString(R.string.preference_category_permissions_configure_key))
            ?.apply {
                onPreferenceClickListener = Preference.OnPreferenceClickListener { preference ->
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            startActivity(
                                Intent(ACTION_MANAGE_APP_PERMISSIONS).putExtra(
                                    Intent.EXTRA_PACKAGE_NAME,
                                    preference.context.packageName
                                )
                            )
                        } else {
                            throw ActivityNotFoundException("app permissions settings unavailable")
                        }
                    }.onFailure { error ->
                        Logger.warn(error) { "app permissions settings unavailable, opening app details instead..." }
                        startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", preference.context.packageName, null)
                            )
                        )
                    }

                    true
                }
            }

        preferenceScreen.findPreference<Preference>(getString(R.string.preference_category_permissions_all_files_key))
            ?.apply {
                isVisible = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                onPreferenceClickListener =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Preference.OnPreferenceClickListener {
                        runCatching {
                            startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.fromParts(
                                        "package",
                                        it.context.packageName,
                                        null
                                    )
                                )
                            )
                        }.recoverCatching { error ->
                            Logger.warn(error) { "app-specific all files access settings unavailable" }
                            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }
                            .onFailure { error ->
                                Logger.error(error) { "all files access settings unavailable" }
                                Toast.makeText(
                                    it.context,
                                    R.string.preference_permissions_settings_unavailable,
                                    Toast.LENGTH_LONG
                                )
                                    .show()
                            }

                        true
                    } else null
            }
    }

    companion object {

        private const val ACTION_MANAGE_APP_PERMISSIONS =
            "android.intent.action.MANAGE_APP_PERMISSIONS"
        private const val ARG_MAP_SETTINGS = "arg_map_settings"

        /**
         * Use this factory method to create a new instance of [PreferencesFragment].
         *
         * @return A new instance of [PreferencesFragment]
         */
        @JvmStatic
        fun newInstance(mapSettings: MapSettings? = null) = PreferencesFragment().apply {
            arguments = Bundle().apply {
                putParcelable(
                    ARG_MAP_SETTINGS,
                    mapSettings
                )
            }
        }
    }
}
