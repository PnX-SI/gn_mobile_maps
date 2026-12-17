package fr.geonature.maps.maplibre.ui.dialog

import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.maplibre.layer.error.LayerException
import fr.geonature.maps.settings.LayerSettings
import fr.geonature.maps.settings.MapSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Unit tests about [LayerSettingsRecyclerViewAdapter].
 *
 * @author S. Grimault
 */
@RunWith(RobolectricTestRunner::class)
class LayerSettingsRecyclerViewAdapterTest {

    @Test
    fun `selecting local layers keeps the online selection and switching online keeps local selections`() {
        val settings = MapSettings.Builder()
            .addLayer(
                "online",
                "https://a.tile.openstreetmap.org"
            )
            .addLayer(
                "other online",
                "https://tile.opentopomap.org"
            )
            .addLayer(
                "local",
                "local.mbtiles"
            )
            .addLayer(
                "other local",
                "local.pmtiles"
            )
            .addLayer(
                "GeoJSON",
                "features.geojson"
            )
            .build()
        val online = settings.layersSettings.filter { it.isOnline() }
        val local = settings.layersSettings.filterNot { it.isOnline() }
        var selection = emptyList<LayerState.SelectedLayer>()
        val adapter = LayerSettingsRecyclerViewAdapter(object :
            LayerSettingsRecyclerViewAdapter.OnLayerRecyclerViewAdapterListener {
            override fun onSelectedLayers(
                layers: List<LayerState.SelectedLayer>,
                useOnlineLayers: Boolean
            ) {
                selection = layers
            }

            override fun showEmptyTextView(show: Boolean) = Unit
        })

        adapter.setItems(settings.layersSettings.map {
            LayerState.Layer(
                it,
                it.getSourcesAsUri()
            )
        }
            .toSet())

        val parent = FrameLayout(
            ContextThemeWrapper(
                ApplicationProvider.getApplicationContext(),
                androidx.appcompat.R.style.Theme_AppCompat
            )
        )

        fun click(settings: LayerSettings) {
            val holder = (0 until adapter.itemCount).map { position ->
                adapter.onCreateViewHolder(
                    parent,
                    adapter.getItemViewType(position)
                )
                    .also {
                        adapter.onBindViewHolder(
                            it,
                            position
                        )
                    }
            }
                .single { it.itemView.tag == settings }
            assertEquals(
                true,
                holder.itemView.performClick()
            )
        }

        click(online[0])
        click(local[0])
        click(local[1])
        click(local[2])
        assertEquals(
            (listOf(online[0]) + local).toSet(),
            selection.map { it.settings }
                .toSet()
        )

        click(online[1])
        assertEquals(
            (listOf(online[1]) + local).toSet(),
            selection.map { it.settings }
                .toSet()
        )

        click(local[0])
        assertEquals(
            setOf(
                online[1],
                local[1],
                local[2]
            ),
            selection.map { it.settings }
                .toSet()
        )
    }

    @Test
    fun `notifications retain inactive selections separately from online availability`() {
        val settings = MapSettings.Builder()
            .addLayer(
                "online",
                "https://a.tile.openstreetmap.org"
            )
            .build()
        val online = settings.layersSettings.single()
        val selected = LayerState.SelectedLayer(
            online,
            online.getSourcesAsUri(),
            active = false
        )
        var result: List<LayerState.SelectedLayer>? = null
        var onlineEnabled = true
        val adapter = LayerSettingsRecyclerViewAdapter(object :
            LayerSettingsRecyclerViewAdapter.OnLayerRecyclerViewAdapterListener {
            override fun onSelectedLayers(
                layers: List<LayerState.SelectedLayer>,
                useOnlineLayers: Boolean
            ) {
                result = layers
                onlineEnabled = useOnlineLayers
            }

            override fun showEmptyTextView(show: Boolean) = Unit
        })

        adapter.setItems(
            setOf(selected),
            notify = true
        )

        assertEquals(
            listOf(selected),
            result
        )
        assertFalse(onlineEnabled)
    }

    @Test
    fun `unsupported layers are displayed as disabled errors and never selected`() {
        val settings = LayerSettings("unsupported", listOf("old.pmtiles"))
        var selection = emptyList<LayerState.SelectedLayer>()
        val adapter = LayerSettingsRecyclerViewAdapter(object :
            LayerSettingsRecyclerViewAdapter.OnLayerRecyclerViewAdapterListener {
            override fun onSelectedLayers(layers: List<LayerState.SelectedLayer>, useOnlineLayers: Boolean) {
                selection = layers
            }

            override fun showEmptyTextView(show: Boolean) = Unit
        })
        adapter.setItems(setOf(LayerState.Error(LayerException.NotSupportedException(settings))), notify = true)

        val parent = FrameLayout(ContextThemeWrapper(
            ApplicationProvider.getApplicationContext(),
            androidx.appcompat.R.style.Theme_AppCompat
        ))
        val position = (0 until adapter.itemCount).single {
            adapter.getItemViewType(it) == LayerSettingsRecyclerViewAdapter.ViewType.LAYER_ERROR.ordinal
        }
        val holder = adapter.onCreateViewHolder(parent, adapter.getItemViewType(position))
        adapter.onBindViewHolder(holder, position)

        assertTrue(holder is LayerSettingsRecyclerViewAdapter.LayerErrorViewHolder)
        assertEquals(settings.label, holder.itemView.findViewById<TextView>(android.R.id.title).text.toString())
        assertFalse(holder.itemView.isEnabled)
        assertFalse(holder.itemView.performClick())
        assertTrue(selection.isEmpty())
    }
}
