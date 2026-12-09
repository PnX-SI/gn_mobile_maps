package fr.geonature.maps.maplibre.layer.data

import fr.geonature.maps.maplibre.layer.TileUrlTemplates
import fr.geonature.maps.maplibre.layer.domain.BaseLayer
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet

/**
 * Builds a MapLibre [Style.Builder] from base layers ordered from bottom to top.
 *
 * @author S. Grimault
 */
object BaseLayerStyleFactory {

    private const val SOURCE_ID = "base-layer-source"
    private const val LAYER_ID = "base-layer"
    private const val DEFAULT_TILE_SIZE = 256
    private const val DEFAULT_MAX_ZOOM = 22
    private const val EMPTY_STYLE = """{"version":8,"sources":{},"layers":[]}"""

    fun build(baseLayer: BaseLayer?): Style.Builder {
        return build(listOfNotNull(baseLayer))
    }

    fun build(baseLayers: List<BaseLayer>): Style.Builder {
        val builder = Style.Builder().fromJson(EMPTY_STYLE)

        baseLayers.forEachIndexed { index, baseLayer ->
            val sourceId = "$SOURCE_ID-$index"
            builder.withSource(source(baseLayer, sourceId))
                .withLayer(RasterLayer("$LAYER_ID-$index", sourceId))
        }

        return builder
    }

    private fun source(baseLayer: BaseLayer, sourceId: String): RasterSource {
        val tileSize = baseLayer.settings.properties.tileSizePixels.takeIf { it > 0 } ?: DEFAULT_TILE_SIZE
        return when (baseLayer) {
            is BaseLayer.Online -> RasterSource(
                sourceId,
                TileSet(
                    "2.1.0",
                    *baseLayer.tileUrls.toTypedArray()
                ).apply {
                    minZoom = baseLayer.settings.properties.minZoomLevel.coerceAtLeast(0)
                        .toFloat()
                    maxZoom = baseLayer.settings.properties.maxZoomLevel.takeIf { it >= 0 }
                        ?.toFloat() ?: DEFAULT_MAX_ZOOM.toFloat()
                    attribution = attribution(baseLayer)
                },
                tileSize
            )
            is BaseLayer.Local -> RasterSource(
                sourceId,
                localSourceUri(baseLayer),
                tileSize
            )
        }
    }

    /**
     * Gets distinct attribution notices for all visible base layers.
     */
    fun attribution(baseLayers: List<BaseLayer>): String? {
        return baseLayers.mapNotNull { attribution(it) }
            .distinct()
            .joinToString("<br>")
            .takeIf { it.isNotBlank() }
    }

    /**
     * Gets the attribution notice of the given base layer, if any.
     */
    fun attribution(baseLayer: BaseLayer?): String? {
        return when (baseLayer) {
            null -> null
            is BaseLayer.Online -> baseLayer.settings.properties.attribution?.takeIf { it.isNotBlank() }
                ?: baseLayer.tileUrls.firstNotNullOfOrNull { TileUrlTemplates.defaultAttribution(it) }
            is BaseLayer.Local -> baseLayer.settings.properties.attribution?.takeIf { it.isNotBlank() }
        }
    }

    internal fun localSourceUri(baseLayer: BaseLayer.Local): String {
        return when {
            baseLayer.file.name.endsWith(".pmtiles") -> "pmtiles://file://${baseLayer.file.absolutePath}"
            else -> "mbtiles://${baseLayer.file.absolutePath}"
        }
    }
}
