package fr.geonature.maps.maplibre.layer.data

import android.net.Uri

/**
 * Keeps track of selected layers using the primary source.
 *
 * @author S. Grimault
 */
interface ISelectedLayersLocalDataSource {

    /**
     * Returns the current selected layers.
     *
     * @return a set of selected layers using primary source or an empty set if no selection was
     * made.
     */
    suspend fun getSelectedLayers(): Set<Uri>

    /**
     * Updates the layers selection.
     */
    suspend fun setSelectedLayers(selectedLayers: Set<Uri>)
}
