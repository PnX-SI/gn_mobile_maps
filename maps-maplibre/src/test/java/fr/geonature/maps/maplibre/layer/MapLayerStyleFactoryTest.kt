package fr.geonature.maps.maplibre.layer

import androidx.test.core.app.ApplicationProvider
import fr.geonature.maps.maplibre.layer.data.MapLayerStyleFactory
import fr.geonature.maps.maplibre.layer.domain.MapLayer
import fr.geonature.maps.settings.LayerPropertiesSettings
import fr.geonature.maps.settings.LayerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.utils.ThreadUtils
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import java.io.File

/**
 * Unit tests about [MapLayerStyleFactory].
 *
 * @author S. Grimault
 */
@RunWith(RobolectricTestRunner::class)
class MapLayerStyleFactoryTest {

    @Test
    @Config(shadows = [ShadowRasterSource::class, ShadowRasterLayer::class])
    fun `style stacks all raster layers in order with unique matching sources`() {
        ThreadUtils.init(ApplicationProvider.getApplicationContext())
        val settings = LayerSettings.Builder.newInstance()
            .label("tiles")
            .addSource("https://a.tile.openstreetmap.org")
            .build()
        val builder = MapLayerStyleFactory.build(
            listOf(
                MapLayer.OnlineTiles(
                    settings,
                    TileUrlTemplates.fromLayerSettings(settings)
                ),
                MapLayer.LocalTiles(
                    settings,
                    File("/maps/first.mbtiles")
                ),
                MapLayer.LocalTiles(
                    settings,
                    File("/maps/second.pmtiles")
                )
            )
        )
        val sources = builder.sources.map { Shadow.extract<ShadowRasterSource>(it) }
        val layers = builder.layers.map { Shadow.extract<ShadowRasterLayer>(it.layer) }

        assertEquals(
            listOf(
                "base-layer-0",
                "base-layer-1",
                "base-layer-2"
            ),
            layers.map { it.id })
        assertEquals(
            listOf(
                "base-layer-source-0",
                "base-layer-source-1",
                "base-layer-source-2"
            ),
            sources.map { it.id })
        assertEquals(
            sources.map { it.id },
            layers.map { it.sourceId })
        assertEquals(
            listOf(
                "mbtiles:///maps/first.mbtiles",
                "pmtiles://file:///maps/second.pmtiles"
            ),
            sources.drop(1)
                .map { it.uri })
        assertEquals(
            emptyList<RasterSource>(),
            MapLayerStyleFactory.build(emptyList()).sources
        )
    }

    @Test
    fun `attributions include online and local notices without duplicates`() {
        val online = LayerSettings.Builder.newInstance()
            .label("online")
            .addSource("https://a.tile.openstreetmap.org")
            .build()
        val local = LayerSettings.Builder.newInstance()
            .label("local")
            .addSource("local.mbtiles")
            .properties(
                LayerPropertiesSettings.Builder.newInstance()
                    .attribution("Local data")
                    .build()
            )
            .build()
        val onlineLayer = MapLayer.OnlineTiles(
            online,
            TileUrlTemplates.fromLayerSettings(online)
        )
        val localLayer = MapLayer.LocalTiles(
            local,
            File("local.mbtiles")
        )

        assertEquals(
            "${MapLayerStyleFactory.attribution(onlineLayer)}<br>Local data",
            MapLayerStyleFactory.attribution(
                listOf(
                    onlineLayer,
                    localLayer,
                    localLayer
                )
            )
        )
        assertNull(MapLayerStyleFactory.attribution(emptyList()))
    }

    @Test
    fun `local source URIs support both embedded tile formats`() {
        val settings = LayerSettings.Builder.newInstance()
            .label("local")
            .addSource("local.mbtiles")
            .build()

        assertEquals(
            "mbtiles:///maps/local.mbtiles",
            MapLayerStyleFactory.localSourceUri(
                MapLayer.LocalTiles(
                    settings,
                    File("/maps/local.mbtiles")
                )
            )
        )
        assertEquals(
            "pmtiles://file:///maps/local.pmtiles",
            MapLayerStyleFactory.localSourceUri(
                MapLayer.LocalTiles(
                    settings,
                    File("/maps/local.pmtiles")
                )
            )
        )
    }

    @Implements(RasterSource::class)
    class ShadowRasterSource {
        lateinit var id: String
        var uri: Any? = null

        @Implementation
        fun initialize(
            id: String,
            uri: Any,
            tileSize: Int
        ) {
            this.id = id
            this.uri = uri
        }

        @Implementation
        fun finalize() = Unit
    }

    @Implements(RasterLayer::class)
    class ShadowRasterLayer {
        lateinit var id: String
        lateinit var sourceId: String

        @Implementation
        fun initialize(
            id: String,
            sourceId: String
        ) {
            this.id = id
            this.sourceId = sourceId
        }

        @Implementation
        fun finalize() = Unit
    }
}
