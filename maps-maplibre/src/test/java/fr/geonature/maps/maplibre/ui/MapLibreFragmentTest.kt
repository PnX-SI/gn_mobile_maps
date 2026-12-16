package fr.geonature.maps.maplibre.ui

import android.content.Context
import android.view.View
import androidx.test.core.app.ApplicationProvider
import fr.geonature.maps.maplibre.layer.domain.MapLayer
import fr.geonature.maps.maplibre.layer.presentation.LayerViewModel
import fr.geonature.maps.maplibre.ui.widget.MyLocationButton
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.camera.CameraUpdate
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.robolectric.RobolectricTestRunner

/**
 * Unit tests about [MapLibreFragment].
 *
 * @author S. Grimault
 */
@RunWith(RobolectricTestRunner::class)
class MapLibreFragmentTest {
    private val fragment = MapLibreFragment()
    private val viewModel = mockk<LayerViewModel>(relaxed = true)
    private val map = mockk<MapLibreMap>(relaxed = true)
    private val mapView = mockk<MapView>(relaxed = true)
    private val locationButton = mockk<MyLocationButton>(relaxed = true)
    private val callbacks = mutableListOf<Style.OnStyleLoaded>()
    private val layers = emptyList<MapLayer>()
    private val focus = LayerViewModel.LayerFocus(
        1,
        LatLngBounds.from(
            49.0,
            5.0,
            43.0,
            2.0
        )
    )
    private val update = mockk<CameraUpdate>()

    private fun setField(
        name: String,
        value: Any
    ) {
        MapLibreFragment::class.java.getDeclaredField(name)
            .apply { isAccessible = true }
            .set(
                fragment,
                value
            )
    }

    private fun showLayers() {
        MapLibreFragment::class.java.getDeclaredMethod(
            "showMapLayers",
            MapLibreMap::class.java,
            List::class.java
        )
            .apply { isAccessible = true }
            .invoke(
                fragment,
                map,
                layers
            )
    }

    @Before
    fun setUp() {
        setField(
            "layerViewModel\$delegate",
            lazyOf(viewModel)
        )
        setField(
            "mapLibreMap",
            map
        )
        setField(
            "mapView",
            mapView
        )
        setField(
            "myLocationButton",
            locationButton
        )
        every { mapView.isLaidOut } returns true
        every { mapView.isLayoutRequested } returns false
        every { mapView.width } returns 800
        every { mapView.height } returns 600
        every { mapView.resources } returns ApplicationProvider.getApplicationContext<Context>().resources
        every { viewModel.focusFor(layers) } returns focus
        every { viewModel.consumeFocus(focus) } answers {
            every { viewModel.focusFor(layers) } returns null
        }
        every {
            map.setStyle(
                any<Style.Builder>(),
                any<Style.OnStyleLoaded>()
            )
        } answers {
            callbacks.add(secondArg())
        }
        mockkStatic(CameraUpdateFactory::class)
        every {
            CameraUpdateFactory.newLatLngBounds(
                any(),
                any<Int>()
            )
        } returns update
        every { CameraUpdateFactory.newLatLng(any()) } returns update
    }

    @After
    fun tearDown() {
        unmockkStatic(CameraUpdateFactory::class)
    }

    @Test
    fun `camera fits only after style loaded and focus is consumed before a later refresh`() {
        showLayers()
        verify(exactly = 0) { map.moveCamera(any()) }
        val style = mockk<Style>()
        callbacks.single()
            .onStyleLoaded(style)
        verify(exactly = 1) { locationButton.onStyleLoaded(style) }
        val padding = (32 * mapView.resources.displayMetrics.density).toInt()
        verify(exactly = 1) {
            CameraUpdateFactory.newLatLngBounds(
                focus.bounds,
                padding
            )
        }
        verify(exactly = 1) { map.moveCamera(update) }
        verify(exactly = 1) { viewModel.consumeFocus(focus) }

        showLayers()
        callbacks.last()
            .onStyleLoaded(mockk())
        verify(exactly = 1) { map.moveCamera(any()) }
    }

    @Test
    fun `stale style callback cannot move camera or consume focus`() {
        showLayers()
        showLayers()
        callbacks.first()
            .onStyleLoaded(mockk())
        verify(exactly = 0) { map.moveCamera(any()) }
        verify(exactly = 0) { viewModel.consumeFocus(any()) }
        verify(exactly = 0) { locationButton.onStyleLoaded(any()) }
        callbacks.last()
            .onStyleLoaded(mockk())
        verify(exactly = 1) { map.moveCamera(update) }
    }

    @Test
    fun `callback for a replaced map view cannot move camera`() {
        showLayers()
        setField(
            "mapView",
            mockk<MapView>()
        )
        callbacks.single()
            .onStyleLoaded(mockk())
        verify(exactly = 0) { map.moveCamera(any()) }
        verify(exactly = 0) { viewModel.consumeFocus(any()) }
    }

    @Test
    fun `ordinary style load without focus leaves camera unchanged`() {
        every { viewModel.focusFor(layers) } returns null
        showLayers()
        callbacks.single()
            .onStyleLoaded(mockk())
        verify(exactly = 0) { map.moveCamera(any()) }
    }

    @Test
    fun `focus waits for layout and rechecks the active style before moving`() {
        every { mapView.isLaidOut } returns false
        val layouts = mutableListOf<View.OnLayoutChangeListener>()
        every { mapView.addOnLayoutChangeListener(any()) } answers { layouts.add(firstArg()) }
        showLayers()
        callbacks.single()
            .onStyleLoaded(mockk())
        verify(exactly = 0) { map.moveCamera(any()) }

        showLayers()
        layouts.first()
            .onLayoutChange(
                mapView,
                0,
                0,
                800,
                600,
                0,
                0,
                0,
                0
            )
        verify(exactly = 0) { map.moveCamera(any()) }
        callbacks.last()
            .onStyleLoaded(mockk())
        layouts.last()
            .onLayoutChange(
                mapView,
                0,
                0,
                800,
                600,
                0,
                0,
                0,
                0
            )
        verify(exactly = 1) { map.moveCamera(update) }
        verify(exactly = 1) { viewModel.consumeFocus(focus) }
    }

    @Test
    fun `small viewport uses a safe margin`() {
        every { mapView.width } returns 80
        every { mapView.height } returns 100
        showLayers()
        callbacks.single()
            .onStyleLoaded(mockk())
        verify(exactly = 1) {
            CameraUpdateFactory.newLatLngBounds(
                focus.bounds,
                20
            )
        }
        verify(exactly = 1) { map.moveCamera(update) }
    }

    @Test
    fun `point extent centers without changing zoom`() {
        val point = LayerViewModel.LayerFocus(
            2,
            LatLngBounds.from(
                45.0,
                5.0,
                45.0,
                5.0
            )
        )
        every { viewModel.focusFor(layers) } returns point
        showLayers()
        callbacks.single()
            .onStyleLoaded(mockk())
        verify(exactly = 1) { CameraUpdateFactory.newLatLng(point.bounds.center) }
        verify(exactly = 0) {
            CameraUpdateFactory.newLatLngBounds(
                any(),
                any<Int>()
            )
        }
        verify(exactly = 1) { map.moveCamera(update) }
        verify(exactly = 1) { viewModel.consumeFocus(point) }
    }
}
