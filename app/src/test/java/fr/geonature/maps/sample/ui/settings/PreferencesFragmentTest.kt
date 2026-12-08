package fr.geonature.maps.sample.ui.settings

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.Preference
import fr.geonature.maps.sample.R
import fr.geonature.mountpoint.util.MountPointUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Unit tests about [PreferencesFragment].
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PreferencesFragmentTest {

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

    private fun createFragment(): Pair<TestActivity, PreferencesFragment> {
        val activity = Robolectric.buildActivity(TestActivity::class.java).setup().get()
        ShadowEnvironment.setExternalStorageState(MountPointUtils.getInternalStorage(activity).mountPath, Environment.MEDIA_MOUNTED)
        ShadowEnvironment.setExternalStorageState(File("/"), Environment.MEDIA_MOUNTED)
        val fragment = PreferencesFragment.newInstance()
        activity.supportFragmentManager.beginTransaction()
            .add(android.R.id.content, fragment)
            .commitNow()
        return activity to fragment
    }

    private fun allFilesPreference(fragment: PreferencesFragment): Preference =
        checkNotNull(fragment.findPreference(fragment.getString(R.string.preference_category_permissions_all_files_key)))

    class TestActivity : AppCompatActivity() {
        val startedIntents = mutableListOf<Intent>()
        var unavailableActions = emptySet<String>()
        var deniedActions = emptySet<String>()

        @Deprecated("Deprecated in Java")
        override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
            if (intent.action in unavailableActions) throw ActivityNotFoundException()
            if (intent.action in deniedActions) throw SecurityException()
            startedIntents.add(intent)
        }
    }
}
