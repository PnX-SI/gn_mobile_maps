package fr.geonature.maps.maplibre.layer.presentation

import android.app.Application
import android.net.Uri
import androidx.core.net.toFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.liveData
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.geonature.maps.maplibre.layer.domain.BaseLayer
import fr.geonature.maps.maplibre.layer.TileUrlTemplates
import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.maplibre.layer.repository.ILayerRepository
import fr.geonature.maps.settings.LayerType
import fr.geonature.maps.settings.MapSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.tinylog.kotlin.Logger
import javax.inject.Inject

/**
 * [LayerState] view model: resolves all layers declared in [MapSettings], keeps track of the
 * selected ones and exposes the [BaseLayer] list to show on the map, from bottom to top.
 *
 * @author S. Grimault
 */
@HiltViewModel
class LayerViewModel @Inject constructor(
    application: Application,
    private val layerRepository: ILayerRepository
) : AndroidViewModel(application) {

    private val _allLayers = MutableLiveData<Set<LayerState>>()
    val allLayers: LiveData<Set<LayerState>> = _allLayers

    private val _selectedLayers = MutableLiveData<Set<LayerState.SelectedLayer>>()
    val selectedLayers: LiveData<Set<LayerState.SelectedLayer>> = _selectedLayers

    private val _baseLayers = MutableLiveData<List<BaseLayer>>()
    val baseLayers: LiveData<List<BaseLayer>> = _baseLayers

    private val layers = mutableSetOf<LayerState>()
    private var initialized = false
    private var initializationJob: Job? = null
    private var globalOnlineLayers: Boolean? = null

    val isInitialized: Boolean
        get() = initialized

    /**
     * Loads and prepares all layers defined in [MapSettings].
     *
     * Does nothing if already initialized.
     */
    fun init(mapSettings: MapSettings) {
        if (initialized) return
        initialized = true
        globalOnlineLayers = mapSettings.useOnlineLayers

        Logger.info {
            "preparing all layers:\n${
                mapSettings.layersSettings.joinToString(
                    separator = "\n",
                    postfix = ",\nusing online layers: ${mapSettings.useOnlineLayers}"
                ) { "\t'${it.label}': ${it.source}" }
            }..."
        }

        with(layers) {
            clear()
            addAll(mapSettings.layersSettings.map { LayerState.Loading(it) })
        }
        _allLayers.postValue(layers.toSet())

        initializationJob = viewModelScope.launch {
            val persistedSelectedSources = layerRepository.getSelectedLayers()
                .flatMap { it.getLayerSettings().source }
                .toSet()

            mapSettings.layersSettings.forEach { layerSettings ->
                val resolved = layerRepository.prepareLayerFromSettings(
                    layerSettings,
                    mapSettings.baseTilesPath
                )

                with(layers) {
                    removeAll { it.isSame(resolved) }
                    add(resolved)
                }

                _allLayers.postValue(layers.toSet())
            }

            val allValidLayers = layers.filterIsInstance<LayerState.Layer>()
            val existingSelectedLayers =
                allValidLayers.filter { layer -> layer.getLayerSettings().source.any { it in persistedSelectedSources } }
                    .map { it.select() }
            val selectedLayers = existingSelectedLayers.ifEmpty {
                val onlineCandidates = listOfNotNull(allValidLayers.firstOrNull { it.settings.isOnline() && it.settings.properties.shownByDefault }
                    ?: allValidLayers.firstOrNull { it.settings.isOnline() })
                val localCandidates =
                    allValidLayers.filter { !it.settings.isOnline() && it.settings.properties.shownByDefault }
                        .takeIf { it.isNotEmpty() }
                        ?: listOfNotNull(allValidLayers.firstOrNull { !it.settings.isOnline() && it.settings.getType() == LayerType.TILES })

                (onlineCandidates + localCandidates).map { it.select() }
            }.map {
                it.copy(active = globalOnlineLayers != false || !it.settings.isOnline())
            }

            with(layers) {
                retainAll { layer -> selectedLayers.none { it.isSame(layer) } }
                addAll(selectedLayers)
            }

            useOnlineLayers(globalOnlineLayers != false)
            publish()
        }
    }

    /**
     * Retries configured local layers that could not be resolved before storage access was granted.
     */
    suspend fun retryLocalLayers(mapSettings: MapSettings) {
        initializationJob?.join()

        val failedLocalLayers = layers.filterIsInstance<LayerState.Error>()
            .filter { !it.error.layerSettings.isOnline() }
        if (failedLocalLayers.isEmpty()) return

        val recovered = mutableListOf<LayerState.Layer>()
        for (failedLayer in failedLocalLayers) {
            val resolved = layerRepository.prepareLayerFromSettings(
                failedLayer.error.layerSettings,
                mapSettings.baseTilesPath
            )
            layers.remove(failedLayer)
            layers.add(resolved)
            if (resolved is LayerState.Layer) recovered.add(resolved)
        }

        if (getSelectedLayers().none { !it.settings.isOnline() }) {
            val defaults = recovered.filter { it.settings.properties.shownByDefault }
                .ifEmpty { listOfNotNull(recovered.firstOrNull { it.settings.getType() == LayerType.TILES }) }
            defaults.forEach {
                layers.remove(it)
                layers.add(it.select())
            }
        }
        publish()
    }

    /**
     * Whether we want to use online layers.
     */
    fun useOnlineLayers(useOnlineLayers: Boolean) {
        layers.map {
            when (it) {
                is LayerState.Loading -> it
                is LayerState.Layer -> it.copy(active = if (it.settings.isOnline()) useOnlineLayers else true)
                is LayerState.SelectedLayer -> it.copy(active = if (it.settings.isOnline()) useOnlineLayers else true)
                is LayerState.Error -> it
            }

        }
            .also {
                with(layers) {
                    clear()
                    addAll(it)
                }
            }
    }

    /**
     * Applies a changed global preference without discarding selected online layers.
     */
    fun applyGlobalOnlineLayers(useOnlineLayers: Boolean) {
        globalOnlineLayers = useOnlineLayers
        if (!initialized) return
        viewModelScope.launch {
            initializationJob?.join()
            useOnlineLayers(globalOnlineLayers ?: return@launch)
            publish()
        }
    }

    /**
     * Shows the given selected layers on the map.
     */
    suspend fun load(selectedLayers: List<LayerState.SelectedLayer>): List<LayerState> {
        Logger.info {
            "loading selected layers:\n${
                selectedLayers.joinToString("\n") { "\t'${it.settings.label}': ${it.source}" }
            }"
        }

        layers.map { layer ->
            when (layer) {
                is LayerState.SelectedLayer -> selectedLayers.firstOrNull { it.isSame(layer) }
                    ?: layer.toLayer()

                is LayerState.Layer -> selectedLayers.firstOrNull { it.isSame(layer) } ?: layer
                else -> layer
            }
        }
            .also {
                with(layers) {
                    clear()
                    addAll(it)
                }
            }

        publish()

        return layers.toList()
    }

    /**
     * Adds a new layer from the given URI and selects it.
     */
    fun addLayer(uri: Uri): LiveData<LayerState> = liveData {
        val newLayer = layerRepository.addLayerFromURI(uri)

        if (newLayer is LayerState.Error) {
            emit(newLayer)
            return@liveData
        }

        val selectedLayer = newLayer as? LayerState.SelectedLayer
            ?: (newLayer as LayerState.Layer).select()

        with(layers) {
            retainAll { !it.isSame(selectedLayer) }
            add(selectedLayer)
        }

        publish()

        emit(selectedLayer)
    }

    fun getAllLayers(): List<LayerState> {
        return layers.toList()
    }

    fun getSelectedLayers(): List<LayerState.SelectedLayer> {
        return layers.filterIsInstance<LayerState.SelectedLayer>()
    }

    private suspend fun publish() {
        val selected = getSelectedLayers()

        layerRepository.setSelectedLayers(selected)

        _allLayers.postValue(layers.toSet())
        _selectedLayers.postValue(selected.toSet())
        _baseLayers.postValue(toBaseLayers(selected))
    }

    companion object {

        /**
         * Gets active tiles layers from bottom to top: one online layer, then all readable local
         * tiles sources. Local layers follow the settings order regardless of selection order.
         */
        internal fun toBaseLayers(selectedLayers: List<LayerState.SelectedLayer>): List<BaseLayer> {
            val tilesLayers = selectedLayers.filter { it.active && it.settings.getType() == LayerType.TILES }
                .sorted()
            val onlineLayer = tilesLayers.filter { it.settings.isOnline() }
                .firstNotNullOfOrNull { layer ->
                    TileUrlTemplates.fromLayerSettings(layer.settings)
                        .takeIf { it.isNotEmpty() }
                        ?.let { BaseLayer.Online(layer.settings, it) }
                }
            val localLayers = tilesLayers.filter { !it.settings.isOnline() }
                .flatMap { layer ->
                    layer.source.mapNotNull { uri ->
                        uri.takeIf { it.scheme == "file" }?.toFile()
                            ?.takeIf { it.isFile && it.canRead() }
                            ?.let { BaseLayer.Local(layer.settings, it) }
                    }
                }

            return listOfNotNull(onlineLayer) + localLayers
        }
    }
}
