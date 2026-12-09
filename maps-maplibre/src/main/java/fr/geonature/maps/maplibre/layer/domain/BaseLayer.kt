package fr.geonature.maps.maplibre.layer.domain

import fr.geonature.maps.settings.LayerSettings
import java.io.File

/**
 * A base tiles layer to show on the map, possibly stacked with other base layers.
 *
 * @author S. Grimault
 */
sealed class BaseLayer {

    abstract val settings: LayerSettings

    /**
     * An online raster tiles layer, described by one or more `{z}/{x}/{y}` tile URL templates.
     */
    data class Online(
        override val settings: LayerSettings,
        val tileUrls: List<String>
    ) : BaseLayer()

    /**
     * An embedded tiles layer (`mbtiles` or `pmtiles`) read from the local storage.
     */
    data class Local(
        override val settings: LayerSettings,
        val file: File
    ) : BaseLayer()
}
