package fr.geonature.maps.sample.ui.settings

import android.os.Bundle
import androidx.core.os.BundleCompat
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import fr.geonature.maps.sample.BuildConfig
import fr.geonature.maps.sample.R
import fr.geonature.maps.settings.MapSettings
import fr.geonature.maps.util.PreferencesUtils
import java.text.DateFormat
import java.util.Date

/**
 * Application settings, including the common map preferences.
 *
 * @author S. Grimault
 */
class PreferencesFragment : PreferenceFragmentCompat() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val mapSettings = arguments?.let {
            BundleCompat.getParcelable(it, ARG_MAP_SETTINGS, MapSettings::class.java)
        } ?: MapSettings.Builder().build()
        PreferencesUtils.configurePreferences(this, mapSettings)
        findPreference<Preference>(getString(R.string.preference_category_about_app_version_key))?.summary =
            getString(
                R.string.app_version,
                BuildConfig.VERSION_NAME,
                BuildConfig.VERSION_CODE,
                DateFormat.getDateTimeInstance().format(Date(BuildConfig.BUILD_DATE.toLong()))
            )
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        PreferencesUtils.loadPreferences(this)
        addPreferencesFromResource(R.xml.preferences_about)
    }

    companion object {
        private const val ARG_MAP_SETTINGS = "arg_map_settings"

        @JvmStatic
        fun newInstance(mapSettings: MapSettings? = null) = PreferencesFragment().apply {
            arguments = Bundle().apply {
                putParcelable(ARG_MAP_SETTINGS, mapSettings)
            }
        }
    }
}
