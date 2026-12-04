package fr.geonature.maps.maplibre.layer.repository

import android.net.Uri
import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.settings.LayerSettings

/**
 * [LayerState] repository.
 *
 * @author S. Grimault
 */
interface ILayerRepository {

    /**
     * Resolves a single [LayerSettings] into its final [LayerState] ([LayerState.Layer] or
     * [LayerState.Error]).
     */
    suspend fun prepareLayerFromSettings(
        layerSettings: LayerSettings,
        basePath: String? = null
    ): LayerState

    /**
     * Gets all known layers.
     */
    suspend fun getAllLayers(): List<LayerState>

    /**
     * Creates and adds a layer from the given URI.
     */
    suspend fun addLayerFromURI(uri: Uri): LayerState

    /**
     * Returns the current selected layers.
     *
     * @return the selected layers or an empty list if no selection was made.
     */
    suspend fun getSelectedLayers(): List<LayerState.SelectedLayer>

    /**
     * Updates the layers selection.
     */
    suspend fun setSelectedLayers(selectedLayers: List<LayerState.SelectedLayer>)
}
