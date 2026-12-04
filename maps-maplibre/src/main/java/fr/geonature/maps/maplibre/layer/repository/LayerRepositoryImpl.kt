package fr.geonature.maps.maplibre.layer.repository

import android.net.Uri
import fr.geonature.maps.maplibre.layer.TileUrlTemplates
import fr.geonature.maps.maplibre.layer.data.ILayerLocalDataSource
import fr.geonature.maps.maplibre.layer.data.ISelectedLayersLocalDataSource
import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.maplibre.layer.error.LayerException
import fr.geonature.maps.settings.LayerSettings
import org.tinylog.kotlin.Logger

/**
 * Default implementation of [ILayerRepository].
 *
 * @author S. Grimault
 */
class LayerRepositoryImpl(
    private val localLayerDataSource: ILayerLocalDataSource,
    private val selectedLayersLocalDataSource: ISelectedLayersLocalDataSource
) : ILayerRepository {

    private val layers = mutableSetOf<LayerState>()

    override suspend fun prepareLayerFromSettings(
        layerSettings: LayerSettings,
        basePath: String?
    ): LayerState {
        val result = if (layerSettings.isOnline()) {
            if (TileUrlTemplates.fromLayerSettings(layerSettings).isNotEmpty()) {
                LayerState.Layer(
                    settings = layerSettings,
                    source = layerSettings.getSourcesAsUri(),
                )
            } else LayerState.Error(LayerException.InvalidOnlineLayerException(layerSettings))
        } else {
            runCatching {
                localLayerDataSource.resolvesLocalLayerFromLayerSettings(
                    layerSettings,
                    basePath
                )
            }.fold(
                onSuccess = {
                    LayerState.Layer(
                        layerSettings,
                        it
                    )
                },
                onFailure = {
                    LayerState.Error(it as? LayerException ?: LayerException.IOException(
                        layerSettings,
                        it
                    ))
                }
            )
        }

        with(layers) {
            removeAll { it.isSame(result) }
            add(result)
        }

        return result
    }

    override suspend fun getAllLayers(): List<LayerState> {
        return layers.toList()
    }

    override suspend fun addLayerFromURI(uri: Uri): LayerState {
        Logger.info { "loading layer from URI '$uri'..." }

        return localLayerDataSource.buildLocalLayerFromUri(uri)
            .also {
                when (it) {
                    is LayerState.Error -> Logger.error {
                        it.error.message ?: "failed to load local layer from URI '$uri'"
                    }

                    else -> layers.add(it)
                }
            }
    }

    override suspend fun getSelectedLayers(): List<LayerState.SelectedLayer> {
        return selectedLayersLocalDataSource.getSelectedLayers()
            .mapNotNull { uri ->
                layers.filterIsInstance<LayerState.Layer>()
                    .firstOrNull { it.source.contains(uri) }
                    ?.select()
            }
    }

    override suspend fun setSelectedLayers(selectedLayers: List<LayerState.SelectedLayer>) {
        selectedLayersLocalDataSource.setSelectedLayers(
            selectedLayers.mapNotNull { layer -> layer.source.firstOrNull() }
                .toSet()
        )
    }
}
