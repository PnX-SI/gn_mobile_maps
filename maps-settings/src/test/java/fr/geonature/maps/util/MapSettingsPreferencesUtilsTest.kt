package fr.geonature.maps.util

import android.content.Context
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import fr.geonature.maps.settings.MapSettings
import fr.geonature.maps.settings.R
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Unit tests about [MapSettingsPreferencesUtils].
 */
@RunWith(RobolectricTestRunner::class)
class MapSettingsPreferencesUtilsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun clearPreferences() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
    }

    @Test
    fun `initializes all missing preferences from map settings without overwriting existing values`() {
        val settings = MapSettings.Builder()
            .useOnlineLayers(false)
            .showCompass(false)
            .showScale(false)
            .showZoom(true)
            .rotationGesture(true)
            .build()
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        preferences.edit().putBoolean(context.getString(R.string.preference_category_map_show_scale_key), true).commit()

        MapSettingsPreferencesUtils.setDefaultPreferences(context, settings)

        assertEquals(false, MapSettingsPreferencesUtils.useOnlineLayers(context))
        assertEquals(false, MapSettingsPreferencesUtils.showCompass(context))
        assertEquals(true, MapSettingsPreferencesUtils.showScale(context))
        assertEquals(true, MapSettingsPreferencesUtils.showZoom(context))
        assertEquals(true, MapSettingsPreferencesUtils.rotationGesture(context))
        MapSettingsPreferencesUtils.setDefaultPreferences(context, MapSettings.Builder().build())
        assertEquals(false, MapSettingsPreferencesUtils.showCompass(context))
        assertEquals(true, MapSettingsPreferencesUtils.showZoom(context))
    }
}
