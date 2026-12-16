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
import fr.geonature.maps.maplibre.layer.TileUrlTemplates
import fr.geonature.maps.maplibre.layer.data.LocalLayerBoundsReader
import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.maplibre.layer.domain.MapLayer
import fr.geonature.maps.maplibre.layer.repository.ILayerRepository
import fr.geonature.maps.settings.LayerType
import fr.geonature.maps.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLngBounds
import org.tinylog.kotlin.Logger
import java.io.IOException
import javax.inject.Inject

/**
 * [LayerState] view model: resolves all layers declared in [MapSettings], keeps track of the
 * selected ones and exposes the ordered map layers to show on the map.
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

    private val _mapLayers = MutableLiveData<List<MapLayer>>()
    val mapLayers: LiveData<List<MapLayer>> = _mapLayers

    private val layers = mutableSetOf<LayerState>()
    private var initialized = false
    private var initializationJob: Job? = null
    private var globalOnlineLayers: Boolean? = null
    private var focusSequence = 0L
    private var focusTarget: LayerState.SelectedLayer? = null
    private var preparedFocus: LayerFocus? = null

    internal data class LayerFocus(val id: Long, val bounds: LatLngBounds)

    /**
     * The focus belongs to this exact publication, not to an independently observed event.
     */
    internal fun focusFor(mapLayers: List<MapLayer>): LayerFocus? =
        preparedFocus.takeIf { _mapLayers.value === mapLayers && focusTarget != null }

    internal fun consumeFocus(focus: LayerFocus) {
        if (preparedFocus != focus) return

        focusTarget = null
        preparedFocus = null
    }

    /**
     * Monotonically increasing revision used to discard stale layer publications.
     */
    @Volatile
    private var mapLayersRevision = 0L

    /**
     * Whether layer initialization has started.
     */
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

        focusSequence++
        focusTarget = selectedLayer
        preparedFocus = null
        publish()

        emit(selectedLayer)
    }

    /**
     * Gets every currently known layer, including loading and error states.
     */
    fun getAllLayers(): List<LayerState> {
        return layers.toList()
    }

    /**
     * Gets the currently selected layer states.
     */
    fun getSelectedLayers(): List<LayerState.SelectedLayer> {
        return layers.filterIsInstance<LayerState.SelectedLayer>()
    }

    /**
     * Persists the selected layers and publishes the resolved map layers in display order.
     */
    private suspend fun publish() {
        val revision = ++mapLayersRevision
        val selected = getSelectedLayers()
        val target = focusTarget
        val focusId = focusSequence
        val cachedFocus = preparedFocus

        layerRepository.setSelectedLayers(selected)

        _allLayers.postValue(layers.toSet())
        _selectedLayers.postValue(selected.toSet())
        viewModelScope.launch(Dispatchers.IO) {
            val mapLayers = toMapLayers(selected)
            val targetLayer = target?.let { selectedTarget ->
                mapLayers.firstOrNull { layer ->
                    layer.settings.source.any { it in selectedTarget.settings.source }
                }
            }

            val focus = targetLayer?.let { layer ->
                cachedFocus ?: LocalLayerBoundsReader.read(layer)?.let { LayerFocus(focusId, it) }
            }

            withContext(Dispatchers.Main.immediate) {
                if (revision != mapLayersRevision) return@withContext

                if (focusId == focusSequence && focusTarget === target) {
                    preparedFocus = focus
                    if (target != null && focus == null) {
                        if (targetLayer == null) {
                            Logger.warn { "added layer '${target.settings.label}' is not displayed; keeping camera unchanged" }
                        }
                        focusTarget = null
                    }
                }

                _mapLayers.value = mapLayers
            }
        }
    }

    companion object {

        /**
         * Gets all active map layers in their display order. Layers of the same kind follow their
         * settings order, and local files from one setting retain their source order.
         */
        internal fun toMapLayers(selectedLayers: List<LayerState.SelectedLayer>): List<MapLayer> {
            val tileLayers = toTileLayers(selectedLayers)
            val geoJsonLayers = toGeoJsonLayers(selectedLayers)

            return (tileLayers + geoJsonLayers)
                .sorted()
        }

        private fun toTileLayers(selectedLayers: List<LayerState.SelectedLayer>): List<MapLayer> {
            val tilesLayers = selectedLayers.filter { it.active && it.settings.getType() == LayerType.TILES }
                .sorted()
            val onlineLayer = tilesLayers.filter { it.settings.isOnline() }
                .firstNotNullOfOrNull { layer ->
                    TileUrlTemplates.fromLayerSettings(layer.settings)
                        .takeIf { it.isNotEmpty() }
                        ?.let { MapLayer.OnlineTiles(layer.settings, it) }
                }
            val localLayers = tilesLayers.filter { !it.settings.isOnline() }
                .flatMap { layer ->
                    layer.source.mapNotNull { uri ->
                        uri.takeIf { it.scheme == "file" }?.toFile()
                            ?.takeIf { it.isFile && it.canRead() }
                            ?.let { MapLayer.LocalTiles(layer.settings, it) }
                    }
                }

            return listOfNotNull(onlineLayer) + localLayers
        }

        /**
         * Reads active GeoJSON layers in settings order. These are appended to the style after all
         * tile layers, so vectors always render above the map.
         */
        private fun toGeoJsonLayers(selectedLayers: List<LayerState.SelectedLayer>): List<MapLayer> {
            return selectedLayers
                .filter { it.active && it.settings.getType() == LayerType.VECTOR }
                .sorted()
                .flatMap { layer ->
                    layer.source.mapNotNull { uri ->
                        if (uri.scheme != "file") {
                            Logger.warn { "GeoJSON source for '${layer.settings.label}' is unavailable: $uri" }
                            return@mapNotNull null
                        }

                        try {
                            val file = uri.toFile()
                            if (!file.isFile || !file.canRead()) {
                                Logger.warn { "GeoJSON source for '${layer.settings.label}' is unavailable: $file" }
                                null
                            } else {
                                MapLayer.GeoJson(layer.settings, file.readText())
                            }
                        } catch (error: IOException) {
                            Logger.error(error) { "failed to read GeoJSON source '$uri'" }
                            null
                        } catch (error: SecurityException) {
                            Logger.error(error) { "permission denied reading GeoJSON source '$uri'" }
                            null
                        }
                    }
                }
        }
    }
}
