package fr.geonature.maps.util

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreference
import fr.geonature.maps.settings.MapSettings
import fr.geonature.maps.settings.R
import fr.geonature.mountpoint.util.MountPointUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowEnvironment
import org.robolectric.shadows.ShadowToast
import java.io.File

/**
 * Unit tests about [PreferencesUtils].
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PreferencesUtilsTest {

    @Test
    fun `common screen contains map permissions and storage without an application section`() {
        val (activity, fragment) = createFragment()
        assertNotNull(fragment.findPreference(activity.getString(R.string.preference_category_map_show_scale_key)))
        assertNotNull(fragment.findPreference(activity.getString(R.string.preference_category_permissions_configure_key)))
        assertNotNull(fragment.findPreference(activity.getString(R.string.preference_category_storage_internal_key)))
        assertNull(fragment.findPreference("app_version"))
    }

    @Test
    fun `explicit composition replaces defaults and preserves XML order`() {
        val (activity, fragment) = createFragment(
            fragment = TestPreferencesFragment().apply {
                resourcesToLoad = intArrayOf(R.xml.preferences_storage, R.xml.preferences_permissions)
            }
        )

        assertEquals(2, fragment.preferenceScreen.preferenceCount)
        assertEquals(
            activity.getString(R.string.preference_category_storage),
            fragment.preferenceScreen.getPreference(0).title
        )
        assertEquals(
            activity.getString(R.string.preference_category_permissions),
            fragment.preferenceScreen.getPreference(1).title
        )
        assertNull(fragment.findPreference<Preference>(activity.getString(R.string.preference_category_map_show_scale_key)))
        assertNotNull(fragment.findPreference<Preference>(activity.getString(R.string.preference_category_permissions_configure_key))!!.onPreferenceClickListener)
        assertEquals(
            MountPointUtils.getInternalStorage(activity).mountPath.absolutePath,
            fragment.findPreference<Preference>(activity.getString(R.string.preference_category_storage_internal_key))!!.summary
        )
    }

    @Test
    fun `empty composition creates an empty screen`() {
        val (_, fragment) = createFragment(
            fragment = TestPreferencesFragment().apply { resourcesToLoad = intArrayOf() }
        )
        assertEquals(0, fragment.preferenceScreen.preferenceCount)
    }

    @Test
    fun `configuration preserves existing values and can be called again`() {
        val (activity, fragment) = createFragment()
        val key = activity.getString(R.string.preference_category_map_show_zoom_key)
        PreferenceManager.getDefaultSharedPreferences(activity).edit().putBoolean(key, true).commit()

        PreferencesUtils.configurePreferences(fragment, MapSettings.Builder().showZoom(false).build())

        assertTrue(fragment.findPreference<SwitchPreference>(key)!!.isChecked)
    }

    @Test
    fun `loading and configuration are separate operations`() {
        val (activity, fragment) = createFragment(fragment = TestPreferencesFragment().apply {
            configureOnCreate = false
        })
        val permissions = fragment.findPreference<Preference>(
            activity.getString(R.string.preference_category_permissions_configure_key)
        )!!
        assertEquals(3, fragment.preferenceScreen.preferenceCount)
        assertNull(permissions.onPreferenceClickListener)

        PreferencesUtils.configurePreferences(fragment, MapSettings.Builder().build())

        assertNotNull(permissions.onPreferenceClickListener)
    }

    @Test
    @Config(sdk = [23])
    fun `Android 6 app permissions open app details`() {
        val (activity, fragment) = createFragment()

        fragment.findPreference<Preference>(
            activity.getString(R.string.preference_category_permissions_configure_key)
        )!!.performClick()

        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, activity.startedIntents.single().action)
    }

    @Test
    fun `map settings initialize switches and unavailable online layers disable their switch`() {
        val settings = MapSettings.Builder().useOnlineLayers(false).showZoom(true).build()
        val (activity, fragment) = createFragment(settings)
        val online = fragment.findPreference<SwitchPreference>(
            activity.getString(R.string.preference_category_map_use_online_layers_key)
        )!!
        val zoom = fragment.findPreference<SwitchPreference>(
            activity.getString(R.string.preference_category_map_show_zoom_key)
        )!!
        assertFalse(online.isEnabled)
        assertFalse(online.isChecked)
        assertTrue(zoom.isChecked)
        assertTrue(PreferenceManager.getDefaultSharedPreferences(activity).getBoolean(zoom.key, false))
    }

    @Test
    @Config(sdk = [29])
    fun `unavailable app permissions settings fall back to app details`() {
        val (activity, fragment) = createFragment()
        activity.unavailableActions = setOf("android.intent.action.MANAGE_APP_PERMISSIONS")

        fragment.findPreference<Preference>(activity.getString(R.string.preference_category_permissions_configure_key))!!.performClick()

        val intent = activity.startedIntents.single()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
        assertEquals("package:${activity.packageName}", intent.data.toString())
    }

    @Test
    @Config(sdk = [33])
    fun `denied app permissions settings fall back to app details`() {
        val (activity, fragment) = createFragment()
        activity.deniedActions = setOf("android.intent.action.MANAGE_APP_PERMISSIONS")

        fragment.findPreference<Preference>(
            activity.getString(R.string.preference_category_permissions_configure_key)
        )!!.performClick()

        val intent = activity.startedIntents.single()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
        assertEquals("package:${activity.packageName}", intent.data.toString())
    }

    @Test
    @Config(sdk = [29])
    fun `all files access is hidden before Android 11 and app settings remain available`() {
        val (activity, fragment) = createFragment()

        assertFalse(allFilesPreference(fragment).isVisible)
        fragment.findPreference<Preference>(activity.getString(R.string.preference_category_permissions_configure_key))!!.performClick()
        val intent = activity.startedIntents.single()
        assertEquals("android.intent.action.MANAGE_APP_PERMISSIONS", intent.action)
        assertEquals(activity.packageName, intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME))
    }

    @Test
    @Config(sdk = [30, 33])
    fun `all files access opens application settings`() {
        val (activity, fragment) = createFragment()

        assertTrue(allFilesPreference(fragment).isVisible)
        allFilesPreference(fragment).performClick()
        val intent = activity.startedIntents.single()
        assertEquals(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, intent.action)
        assertEquals("package:${activity.packageName}", intent.data.toString())
    }

    @Test
    @Config(sdk = [30])
    fun `unavailable application settings fall back to general settings`() {
        val (activity, fragment) = createFragment()
        activity.unavailableActions = setOf(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)

        allFilesPreference(fragment).performClick()

        assertEquals(
            Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION,
            activity.startedIntents.single().action
        )
    }

    @Test
    @Config(sdk = [30])
    fun `unavailable settings show a message`() {
        val (activity, fragment) = createFragment()
        activity.unavailableActions = setOf(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION
        )

        allFilesPreference(fragment).performClick()

        assertTrue(activity.startedIntents.isEmpty())
        assertEquals(
            activity.getString(R.string.preference_permissions_settings_unavailable),
            ShadowToast.getTextOfLatestToast()
        )
    }

    private fun createFragment(
        mapSettings: MapSettings? = null,
        fragment: TestPreferencesFragment = TestPreferencesFragment().apply {
            settings = mapSettings ?: MapSettings.Builder().build()
        }
    ): Pair<TestActivity, TestPreferencesFragment> {
        val activity = Robolectric.buildActivity(TestActivity::class.java).setup().get()
        ShadowEnvironment.setExternalStorageState(MountPointUtils.getInternalStorage(activity).mountPath, Environment.MEDIA_MOUNTED)
        ShadowEnvironment.setExternalStorageState(File("/"), Environment.MEDIA_MOUNTED)
        activity.supportFragmentManager.beginTransaction()
            .add(android.R.id.content, fragment)
            .commitNow()
        return activity to fragment
    }

    private fun allFilesPreference(fragment: PreferenceFragmentCompat): Preference =
        checkNotNull(fragment.findPreference(fragment.getString(R.string.preference_category_permissions_all_files_key)))

    class TestPreferencesFragment : PreferenceFragmentCompat() {
        var resourcesToLoad: IntArray? = null
        var settings: MapSettings = MapSettings.Builder().build()
        var configureOnCreate = true

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            val resources = resourcesToLoad
            if (resources == null) {
                PreferencesUtils.loadPreferences(this)
            } else {
                preferenceScreen = preferenceManager.createPreferenceScreen(requireContext())
                resources.forEach { addPreferencesFromResource(it) }
            }
        }

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            if (configureOnCreate) PreferencesUtils.configurePreferences(this, settings)
        }
    }

    class TestActivity : AppCompatActivity() {
        val startedIntents = mutableListOf<Intent>()
        var unavailableActions = emptySet<String>()
        var deniedActions = emptySet<String>()

        override fun onCreate(savedInstanceState: Bundle?) {
            setTheme(androidx.appcompat.R.style.Theme_AppCompat)
            super.onCreate(savedInstanceState)
        }

        @Deprecated("Deprecated in Java")
        override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
            if (intent.action in unavailableActions) throw ActivityNotFoundException()
            if (intent.action in deniedActions) throw SecurityException()
            startedIntents.add(intent)
        }
    }
}
