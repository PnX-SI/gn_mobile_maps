package fr.geonature.maps.maplibre.layer.data

import fr.geonature.maps.maplibre.layer.TileUrlTemplates
import fr.geonature.maps.maplibre.layer.domain.MapLayer
import fr.geonature.maps.settings.LayerStyleSettings
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet

/**
 * Builds a MapLibre [Style.Builder] from tile layers followed by GeoJSON vector layers.
 *
 * @author S. Grimault
 */
object MapLayerStyleFactory {

    private const val SOURCE_ID = "base-layer-source"
    private const val LAYER_ID = "base-layer"
    private const val DEFAULT_TILE_SIZE = 256
    private const val DEFAULT_MAX_ZOOM = 22
    private const val EMPTY_STYLE = """{"version":8,"sources":{},"layers":[]}"""
    private const val VECTOR_SOURCE_ID = "vector-layer-source"
    private const val VECTOR_FILL_LAYER_ID = "vector-layer-fill"
    private const val VECTOR_POLYGON_OUTLINE_LAYER_ID = "vector-layer-polygon-outline"
    private const val VECTOR_LINE_LAYER_ID = "vector-layer-line"
    private const val VECTOR_CIRCLE_LAYER_ID = "vector-layer-circle"

    fun build(mapLayer: MapLayer?): Style.Builder {
        return build(listOfNotNull(mapLayer))
    }

    fun build(mapLayers: List<MapLayer>): Style.Builder {
        val builder = Style.Builder().fromJson(EMPTY_STYLE)
        var rasterIndex = 0
        var vectorIndex = 0

        mapLayers.sorted()
            .forEach { mapLayer ->
                when (mapLayer) {
                    is MapLayer.OnlineTiles -> {
                        val sourceId = "$SOURCE_ID-$rasterIndex"
                        builder.withSource(source(mapLayer, sourceId))
                            .withLayer(RasterLayer("$LAYER_ID-$rasterIndex", sourceId))
                        rasterIndex++
                    }

                    is MapLayer.LocalTiles -> {
                        val sourceId = "$SOURCE_ID-$rasterIndex"
                        builder.withSource(source(mapLayer, sourceId))
                            .withLayer(RasterLayer("$LAYER_ID-$rasterIndex", sourceId))
                        rasterIndex++
                    }

                    is MapLayer.GeoJson -> {
                        addGeoJsonLayer(builder, mapLayer, vectorIndex)
                        vectorIndex++
                    }
                }
            }

        return builder
    }

    private fun addGeoJsonLayer(
        builder: Style.Builder,
        mapLayer: MapLayer.GeoJson,
        index: Int
    ) {
        val sourceId = "$VECTOR_SOURCE_ID-$index"
        builder.withSource(GeoJsonSource(sourceId, mapLayer.geoJson))

        val style = mapLayer.settings.properties.style ?: LayerStyleSettings.Builder().build()

        if (style.fill) {
            builder.withLayer(
                FillLayer("$VECTOR_FILL_LAYER_ID-$index", sourceId)
                    .withProperties(PropertyFactory.fillColor(style.fillColor))
                    .withFilter(geometryTypeFilter("Polygon"))
            )
        }
        if (style.stroke) {
            builder.withLayer(
                LineLayer("$VECTOR_POLYGON_OUTLINE_LAYER_ID-$index", sourceId)
                    .withProperties(
                        PropertyFactory.lineColor(style.color),
                        PropertyFactory.lineWidth(style.weight.toFloat())
                    )
                    .withFilter(geometryTypeFilter("Polygon"))
            )
            builder.withLayer(
                LineLayer("$VECTOR_LINE_LAYER_ID-$index", sourceId)
                    .withProperties(
                        PropertyFactory.lineColor(style.color),
                        PropertyFactory.lineWidth(style.weight.toFloat())
                    )
                    .withFilter(geometryTypeFilter("LineString"))
            )
        }

        builder.withLayer(
            CircleLayer("$VECTOR_CIRCLE_LAYER_ID-$index", sourceId)
                .withProperties(
                    PropertyFactory.circleColor(style.color),
                    PropertyFactory.circleOpacity(0f),
                    PropertyFactory.circleStrokeColor(style.color),
                    PropertyFactory.circleStrokeOpacity(1f),
                    PropertyFactory.circleStrokeWidth(style.weight.toFloat()),
                    PropertyFactory.circleRadius(style.weight.toFloat() * 1.5F)
                )
                .withFilter(geometryTypeFilter("Point"))
        )
    }

    private fun geometryTypeFilter(geometryType: String) =
        Expression.eq(Expression.geometryType(), geometryType)

    private fun source(mapLayer: MapLayer.OnlineTiles, sourceId: String): RasterSource {
        val tileSize = mapLayer.settings.properties.tileSizePixels.takeIf { it > 0 } ?: DEFAULT_TILE_SIZE
        return RasterSource(
            sourceId,
            TileSet(
                "2.1.0",
                *mapLayer.tileUrls.toTypedArray()
            ).apply {
                minZoom = mapLayer.settings.properties.minZoomLevel.coerceAtLeast(0)
                    .toFloat()
                maxZoom = mapLayer.settings.properties.maxZoomLevel.takeIf { it >= 0 }
                    ?.toFloat() ?: DEFAULT_MAX_ZOOM.toFloat()
                attribution = attribution(mapLayer)
            },
            tileSize
        )
    }

    private fun source(mapLayer: MapLayer.LocalTiles, sourceId: String): RasterSource {
        val tileSize = mapLayer.settings.properties.tileSizePixels.takeIf { it > 0 } ?: DEFAULT_TILE_SIZE
        return RasterSource(
            sourceId,
            localSourceUri(mapLayer),
            tileSize
        )
    }

    /**
     * Gets distinct attribution notices for all visible tile layers.
     */
    fun attribution(mapLayers: List<MapLayer>): String? {
        return mapLayers.mapNotNull { attribution(it) }
            .distinct()
            .joinToString("<br>")
            .takeIf { it.isNotBlank() }
    }

    /**
     * Gets the attribution notice of the given tile layer, if any.
     */
    fun attribution(mapLayer: MapLayer?): String? {
        return when (mapLayer) {
            null -> null
            is MapLayer.OnlineTiles -> mapLayer.settings.properties.attribution?.takeIf { it.isNotBlank() }
                ?: mapLayer.tileUrls.firstNotNullOfOrNull { TileUrlTemplates.defaultAttribution(it) }
            is MapLayer.LocalTiles -> mapLayer.settings.properties.attribution?.takeIf { it.isNotBlank() }
            is MapLayer.GeoJson -> null
        }
    }

    internal fun localSourceUri(mapLayer: MapLayer.LocalTiles): String {
        return when {
            mapLayer.file.name.endsWith(".pmtiles") -> "pmtiles://file://${mapLayer.file.absolutePath}"
            else -> "mbtiles://${mapLayer.file.absolutePath}"
        }
    }
}
