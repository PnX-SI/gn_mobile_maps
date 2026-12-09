package fr.geonature.maps.maplibre.layer

import androidx.test.core.app.ApplicationProvider
import fr.geonature.maps.maplibre.layer.data.BaseLayerStyleFactory
import fr.geonature.maps.maplibre.layer.domain.BaseLayer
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
 * Unit tests about [BaseLayerStyleFactory].
 *
 * @author S. Grimault
 */
@RunWith(RobolectricTestRunner::class)
class BaseLayerStyleFactoryTest {

    @Test
    @Config(shadows = [ShadowRasterSource::class, ShadowRasterLayer::class])
    fun `style stacks all raster layers in order with unique matching sources`() {
        ThreadUtils.init(ApplicationProvider.getApplicationContext())
        val settings = LayerSettings.Builder.newInstance()
            .label("tiles")
            .addSource("https://a.tile.openstreetmap.org")
            .build()
        val builder = BaseLayerStyleFactory.build(
            listOf(
                BaseLayer.Online(settings, TileUrlTemplates.fromLayerSettings(settings)),
                BaseLayer.Local(settings, File("/maps/first.mbtiles")),
                BaseLayer.Local(settings, File("/maps/second.pmtiles"))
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
            layers.map { it.id }
        )
        assertEquals(
            listOf(
                "base-layer-source-0",
                "base-layer-source-1",
                "base-layer-source-2"
            ),
            sources.map { it.id }
        )
        assertEquals(sources.map { it.id }, layers.map { it.sourceId })
        assertEquals(
            listOf(
                "mbtiles:///maps/first.mbtiles",
                "pmtiles://file:///maps/second.pmtiles"
            ),
            sources.drop(1).map { it.uri }
        )
        assertEquals(emptyList<RasterSource>(), BaseLayerStyleFactory.build(emptyList()).sources)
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
            .properties(LayerPropertiesSettings.Builder.newInstance().attribution("Local data").build())
            .build()
        val onlineLayer = BaseLayer.Online(online, TileUrlTemplates.fromLayerSettings(online))
        val localLayer = BaseLayer.Local(local, File("local.mbtiles"))

        assertEquals(
            "${BaseLayerStyleFactory.attribution(onlineLayer)}<br>Local data",
            BaseLayerStyleFactory.attribution(listOf(onlineLayer, localLayer, localLayer))
        )
        assertNull(BaseLayerStyleFactory.attribution(emptyList()))
    }

    @Test
    fun `local source URIs support both embedded tile formats`() {
        val settings = LayerSettings.Builder.newInstance()
            .label("local")
            .addSource("local.mbtiles")
            .build()

        assertEquals(
            "mbtiles:///maps/local.mbtiles",
            BaseLayerStyleFactory.localSourceUri(BaseLayer.Local(settings, File("/maps/local.mbtiles")))
        )
        assertEquals(
            "pmtiles://file:///maps/local.pmtiles",
            BaseLayerStyleFactory.localSourceUri(BaseLayer.Local(settings, File("/maps/local.pmtiles")))
        )
    }

    @Implements(RasterSource::class)
    class ShadowRasterSource {
        lateinit var id: String
        var uri: Any? = null

        @Implementation
        fun initialize(id: String, uri: Any, tileSize: Int) {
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
        fun initialize(id: String, sourceId: String) {
            this.id = id
            this.sourceId = sourceId
        }

        @Implementation
        fun finalize() = Unit
    }
}
