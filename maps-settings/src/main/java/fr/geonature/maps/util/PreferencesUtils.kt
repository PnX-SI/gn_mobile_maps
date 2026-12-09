package fr.geonature.maps.util

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen
import fr.geonature.maps.settings.MapSettings
import fr.geonature.maps.settings.R
import fr.geonature.mountpoint.util.MountPointUtils.getExternalStorage
import fr.geonature.mountpoint.util.MountPointUtils.getInternalStorage
import org.tinylog.kotlin.Logger

/**
 * Helper about application maps settings through [Preference].
 *
 * @author S. Grimault
 */
object PreferencesUtils {

    /**
     * Appends the common map, permissions and storage sections to the fragment's screen.
     */
    fun loadPreferences(fragment: PreferenceFragmentCompat) {
        fragment.addPreferencesFromResource(R.xml.preferences_map)
        fragment.addPreferencesFromResource(R.xml.preferences_permissions)
        fragment.addPreferencesFromResource(R.xml.preferences_storage)
    }

    /**
     * Configures common entries after the application has loaded its preference resources.
     */
    fun configurePreferences(fragment: PreferenceFragmentCompat, mapSettings: MapSettings) {
        MapSettingsPreferencesUtils.setDefaultPreferences(
            fragment.requireContext(),
            mapSettings,
            fragment.preferenceScreen
        )
        configureStorage(fragment.preferenceScreen)
        configurePermissions(fragment)
    }

    /**
     * Configures entries that open Android's application permission settings.
     */
    private fun configurePermissions(fragment: PreferenceFragmentCompat) {
        fragment.findPreference<Preference>(fragment.getString(R.string.preference_category_permissions_configure_key))
            ?.onPreferenceClickListener = Preference.OnPreferenceClickListener { preference ->
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        // tries to access directly to app permissions settings...
                        fragment.startActivity(
                            Intent("android.intent.action.MANAGE_APP_PERMISSIONS").putExtra(
                                Intent.EXTRA_PACKAGE_NAME,
                                preference.context.packageName
                            )
                        )
                    } else {
                        throw ActivityNotFoundException("app permissions settings unavailable")
                    }
                }.onFailure { error ->
                    Logger.warn(error) { "app permissions settings unavailable, opening app details instead..." }
                    fragment.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", preference.context.packageName, null)
                        )
                    )
                }
                true
            }

        fragment.findPreference<Preference>(fragment.getString(R.string.preference_category_permissions_all_files_key))
            ?.apply {
                isVisible = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                onPreferenceClickListener =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Preference.OnPreferenceClickListener {
                        runCatching {
                            fragment.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.fromParts("package", it.context.packageName, null)
                                )
                            )
                        }.recoverCatching { error ->
                            Logger.warn(error) { "app-specific all files access settings unavailable" }
                            fragment.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }.onFailure { error ->
                            Logger.error(error) { "all files access settings unavailable" }
                            Toast.makeText(
                                it.context,
                                R.string.preference_permissions_settings_unavailable,
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        true
                    } else null
            }
    }

    /**
     * Displays the internal and external storage mount paths on the storage preferences.
     */
    private fun configureStorage(preferenceScreen: PreferenceScreen) {
        val context = preferenceScreen.context

        preferenceScreen.findPreference<Preference?>(context.getString(R.string.preference_category_storage_internal_key))
            ?.summary = getInternalStorage(preferenceScreen.context).mountPath.absolutePath
        preferenceScreen.findPreference<Preference>(context.getString(R.string.preference_category_storage_external_key))
            ?.also { preference ->
                getExternalStorage(
                    context,
                    Environment.MEDIA_MOUNTED,
                    Environment.MEDIA_MOUNTED_READ_ONLY
                )?.also { mountPoint ->
                    preference.summary = mountPoint.mountPath.absolutePath
                    preference.isEnabled = true
                }
            }
    }
}
