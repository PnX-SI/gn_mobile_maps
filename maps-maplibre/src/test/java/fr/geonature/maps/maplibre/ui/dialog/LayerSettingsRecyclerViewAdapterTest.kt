package fr.geonature.maps.maplibre.ui.dialog

import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.settings.MapSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Unit tests about [LayerSettingsRecyclerViewAdapter].
 */
@RunWith(RobolectricTestRunner::class)
class LayerSettingsRecyclerViewAdapterTest {
    @Test
    fun `notifications retain inactive selections separately from online availability`() {
        val settings = MapSettings.Builder().addLayer("online", "https://a.tile.openstreetmap.org").build()
        val online = settings.layersSettings.single()
        val selected = LayerState.SelectedLayer(online, online.getSourcesAsUri(), active = false)
        var result: List<LayerState.SelectedLayer>? = null
        var onlineEnabled = true
        val adapter = LayerSettingsRecyclerViewAdapter(object :
            LayerSettingsRecyclerViewAdapter.OnLayerRecyclerViewAdapterListener {
            override fun onSelectedLayers(layers: List<LayerState.SelectedLayer>, useOnlineLayers: Boolean) {
                result = layers
                onlineEnabled = useOnlineLayers
            }

            override fun showEmptyTextView(show: Boolean) = Unit
        })

        adapter.setItems(setOf(selected), notify = true)

        assertEquals(listOf(selected), result)
        assertFalse(onlineEnabled)
    }
}
