package fr.geonature.maps.maplibre.layer.domain

import android.net.Uri
import android.os.Parcelable
import fr.geonature.maps.maplibre.layer.error.LayerException
import fr.geonature.maps.settings.LayerSettings
import kotlinx.parcelize.Parcelize

/**
 * Describes the different statuses of a geographical layer source.
 * @see LayerSettings
 *
 * @author S. Grimault
 */
sealed class LayerState : Parcelable, Comparable<LayerState> {

    override fun compareTo(other: LayerState): Int {
        return getLayerSettings().compareTo(other.getLayerSettings())
    }

    /**
     * Gets the underlying [LayerSettings].
     */
    fun getLayerSettings(): LayerSettings {
        return when (this) {
            is Loading -> settings
            is Layer -> settings
            is SelectedLayer -> settings
            is Error -> error.layerSettings
        }
    }

    /**
     * Whether this given [LayerState] should be considered as the same as this one by comparing
     * declared URIs.
     */
    fun isSame(layerState: LayerState): Boolean {
        return getLayerSettings().source.any { layerState.getLayerSettings().source.contains(it) }
    }

    /**
     * Describes a layer whose resolution is still in progress.
     */
    @Parcelize
    data class Loading(val settings: LayerSettings) : LayerState()

    /**
     * Describes a valid layer with its layer sources as valid URIs, not selected to be shown on
     * the map.
     */
    @Parcelize
    data class Layer(
        val settings: LayerSettings,
        val source: List<Uri>,

        /**
         * Whether this layer is active or not (default: `true`).
         */
        val active: Boolean = true
    ) : LayerState() {

        /**
         * Marks this [Layer] as [SelectedLayer].
         */
        fun select(): SelectedLayer {
            return SelectedLayer(
                settings = settings,
                source = source
            )
        }
    }

    /**
     * Describes a layer selected to be shown on the map.
     */
    @Parcelize
    data class SelectedLayer(
        val settings: LayerSettings,
        val source: List<Uri>,

        /**
         * Whether this layer is active or not (default: `true`).
         */
        val active: Boolean = true
    ) : LayerState() {

        /**
         * Converts this [SelectedLayer] to [Layer].
         */
        fun toLayer(): Layer {
            return Layer(
                settings = settings,
                source = source
            )
        }
    }

    /**
     * In case of errors, embeds original [LayerException]. Such layer can't be selected.
     */
    @Parcelize
    data class Error(val error: LayerException) : LayerState()
}
