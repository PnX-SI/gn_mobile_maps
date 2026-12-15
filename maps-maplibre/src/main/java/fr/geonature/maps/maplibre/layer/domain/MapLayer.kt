package fr.geonature.maps.maplibre.layer.domain

import fr.geonature.maps.settings.LayerSettings
import java.io.File

/**
 * A resolved layer to show on the map.
 *
 * Layers are ordered using their [LayerSettings].
 *
 * @author S. Grimault
 */
sealed class MapLayer : Comparable<MapLayer> {

    abstract val settings: LayerSettings

    override fun compareTo(other: MapLayer): Int = settings.compareTo(other.settings)

    /**
     * An online raster tiles layer, described by one or more `{z}/{x}/{y}` tile URL templates.
     */
    data class OnlineTiles(
        override val settings: LayerSettings,
        val tileUrls: List<String>
    ) : MapLayer()

    /**
     * An embedded tiles layer (`mbtiles` or `pmtiles`) read from the local storage.
     */
    data class LocalTiles(
        override val settings: LayerSettings,
        val file: File
    ) : MapLayer()

    /**
     * A local GeoJSON layer ready to be added to a MapLibre style.
     */
    data class GeoJson(
        override val settings: LayerSettings,
        val geoJson: String
    ) : MapLayer()
}
