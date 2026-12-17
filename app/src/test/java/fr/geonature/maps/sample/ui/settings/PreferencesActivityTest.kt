package fr.geonature.maps.sample.ui.settings

import android.app.Application
import android.os.Environment
import androidx.preference.Preference
import androidx.preference.SwitchPreference
import androidx.preference.PreferenceManager
import fr.geonature.maps.settings.MapSettings
import fr.geonature.maps.sample.R
import fr.geonature.mountpoint.util.MountPointUtils
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowEnvironment
import java.io.File

/**
 * Unit tests about [PreferencesActivity].
 *
 * @author S. Grimault
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PreferencesActivityTest {

    @Test
    fun `activity passes map settings and preserves user values after recreation`() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        ShadowEnvironment.setExternalStorageState(
            MountPointUtils.getInternalStorage(context).mountPath,
            Environment.MEDIA_MOUNTED
        )
        ShadowEnvironment.setExternalStorageState(
            File("/"),
            Environment.MEDIA_MOUNTED
        )
        val settings = MapSettings.Builder()
            .showZoom(true)
            .showCompass(false)
            .build()
        val controller = Robolectric.buildActivity(
            PreferencesActivity::class.java,
            PreferencesActivity.newIntent(context, settings)
        ).setup()

        fun assertMapSettings() {
            val activity = controller.get()
            val fragment = activity.supportFragmentManager.findFragmentById(android.R.id.content) as PreferencesFragment
            assertTrue(fragment.findPreference<SwitchPreference>(context.getString(fr.geonature.maps.settings.R.string.preference_category_map_show_zoom_key))!!.isChecked)
            assertEquals(
                false,
                fragment.findPreference<SwitchPreference>(context.getString(fr.geonature.maps.settings.R.string.preference_category_map_show_compass_key))!!.isChecked
            )
        }

        assertMapSettings()
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putBoolean(context.getString(fr.geonature.maps.settings.R.string.preference_category_map_show_scale_key), false)
            .commit()
        controller.recreate()
        assertMapSettings()
        val fragment = controller.get().supportFragmentManager.findFragmentById(android.R.id.content) as PreferencesFragment
        assertEquals(
            false,
            fragment.findPreference<SwitchPreference>(context.getString(fr.geonature.maps.settings.R.string.preference_category_map_show_scale_key))!!.isChecked
        )
    }

    @Test
    fun `application adds its version section and retains it after recreation`() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        ShadowEnvironment.setExternalStorageState(
            MountPointUtils.getInternalStorage(context).mountPath,
            Environment.MEDIA_MOUNTED
        )
        ShadowEnvironment.setExternalStorageState(
            File("/"),
            Environment.MEDIA_MOUNTED
        )
        val controller = Robolectric.buildActivity(
            PreferencesActivity::class.java,
            PreferencesActivity.newIntent(context)
        ).setup()

        fun assertVersionVisible() {
            val activity = controller.get()
            val fragment = activity.supportFragmentManager.findFragmentById(android.R.id.content) as PreferencesFragment
            assertEquals(4, fragment.preferenceScreen.preferenceCount)
            assertEquals(context.getString(R.string.preference_category_about), fragment.preferenceScreen.getPreference(3).title)
            val version = fragment.findPreference<Preference>(activity.getString(R.string.preference_category_about_app_version_key))
            assertNotNull(version)
            assertTrue(version!!.summary.toString().contains(fr.geonature.maps.sample.BuildConfig.VERSION_NAME))
        }

        assertVersionVisible()
        controller.recreate()
        assertVersionVisible()
    }
}
