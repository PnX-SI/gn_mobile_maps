package fr.geonature.maps.maplibre.ui.widget

import android.view.ContextThemeWrapper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * Unit tests about [RotateCompassButton].
 *
 * @author S. Grimault
 */
@RunWith(RobolectricTestRunner::class)
class RotateCompassButtonTest {

    private val button = RotateCompassButton(
        ContextThemeWrapper(
            ApplicationProvider.getApplicationContext(),
            com.google.android.material.R.style.Theme_MaterialComponents_Light
        )
    )

    @Test
    fun `should be hidden by default`() {
        assertEquals(
            View.GONE,
            button.visibility
        )
        assertEquals(
            0f,
            button.alpha
        )
    }

    @Test
    fun `should normalize bearing`() {
        assertEquals(
            0.0,
            RotateCompassButton.normalizeBearing(360.0),
            0.0001
        )
        assertEquals(
            -90.0,
            RotateCompassButton.normalizeBearing(270.0),
            0.0001
        )
        assertEquals(
            90.0,
            RotateCompassButton.normalizeBearing(-270.0),
            0.0001
        )
        assertEquals(
            180.0,
            RotateCompassButton.normalizeBearing(180.0),
            0.0001
        )
    }

    @Test
    fun `should detect north orientation`() {
        assertTrue(RotateCompassButton.isNorth(0.0))
        assertTrue(RotateCompassButton.isNorth(359.8))
        assertTrue(RotateCompassButton.isNorth(0.2))
        assertFalse(RotateCompassButton.isNorth(1.0))
        assertFalse(RotateCompassButton.isNorth(358.0))
        assertFalse(RotateCompassButton.isNorth(180.0))
    }

    @Test
    fun `should rotate the needle following the map bearing`() {
        button.onBearingChanged(45.0)

        assertEquals(
            -45f,
            button.needleRotation
        )
    }

    @Test
    fun `should show when the map is rotated`() {
        button.onBearingChanged(30.0)

        assertEquals(
            View.VISIBLE,
            button.visibility
        )
    }

    @Test
    fun `should hide when the map is back to the north`() {
        button.onBearingChanged(30.0)
        button.onBearingChanged(0.0)
        button.onCameraIdle(0.0)
        ShadowLooper.idleMainLooper(
            1,
            TimeUnit.SECONDS
        )

        assertEquals(
            View.GONE,
            button.visibility
        )
    }

    @Test
    fun `should stay hidden when disabled`() {
        button.isCompassEnabled = false
        button.onBearingChanged(30.0)

        assertEquals(
            View.GONE,
            button.visibility
        )
    }
}
