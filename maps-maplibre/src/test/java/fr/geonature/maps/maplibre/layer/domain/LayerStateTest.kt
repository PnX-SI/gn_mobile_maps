package fr.geonature.maps.maplibre.layer.domain

import android.net.Uri
import fr.geonature.maps.maplibre.layer.presentation.LayerViewModel
import fr.geonature.maps.settings.LayerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Unit tests about [LayerState] and [LayerViewModel.toBaseLayer].
 *
 * @author S. Grimault
 */
@RunWith(RobolectricTestRunner::class)
class LayerStateTest {

    private val settings = LayerSettings.Builder.newInstance()
        .label("OSM")
        .addSource("https://a.tile.openstreetmap.org")
        .build()

    @Test
    fun `should convert between layer and selected layer`() {
        val layer = LayerState.Layer(settings, listOf(Uri.parse("https://a.tile.openstreetmap.org")))
        val selected = layer.select()

        assertEquals(layer, selected.toLayer())
        assertTrue(layer.isSame(selected))
    }

    @Test
    fun `should select an online base layer`() {
        val selected = LayerState.SelectedLayer(settings, listOf(Uri.parse("https://a.tile.openstreetmap.org")))

        assertTrue(LayerViewModel.toBaseLayer(listOf(selected)) is BaseLayer.Online)
    }

    @Test
    fun `should not select inactive layers`() {
        val selected = LayerState.SelectedLayer(settings, emptyList(), active = false)

        assertNull(LayerViewModel.toBaseLayer(listOf(selected)))
    }
}
