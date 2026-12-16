package fr.geonature.maps.maplibre.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.BundleCompat
import androidx.core.view.doOnLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import fr.geonature.maps.maplibre.R
import fr.geonature.maps.maplibre.layer.data.MapLayerStyleFactory
import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.maplibre.layer.domain.MapLayer
import fr.geonature.maps.maplibre.layer.error.LayerException
import fr.geonature.maps.maplibre.layer.presentation.LayerViewModel
import fr.geonature.maps.maplibre.settings.toMapLibreLatLng
import fr.geonature.maps.maplibre.settings.toMapLibreLatLngBounds
import fr.geonature.maps.maplibre.ui.dialog.LayerSettingsBottomSheetDialogFragment
import fr.geonature.maps.maplibre.ui.widget.AttributionButton
import fr.geonature.maps.maplibre.ui.widget.MyLocationButton
import fr.geonature.maps.maplibre.ui.widget.RotateCompassButton
import fr.geonature.maps.maplibre.ui.widget.ScaleBarView
import fr.geonature.maps.maplibre.ui.widget.ZoomButton
import fr.geonature.maps.maplibre.util.ManageExternalStoragePermission
import fr.geonature.maps.settings.MapSettings
import fr.geonature.maps.util.MapSettingsPreferencesUtils
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.tinylog.kotlin.Logger
import kotlin.math.roundToInt

/**
 * Displays a base map with [MapLibre](https://maplibre.org), configured from [MapSettings].
 *
 * Supported settings: `center`, `zoom`, `minZoomLevel`, `maxZoomLevel`, `maxBounds`, `showCompass`,
 * `showScale`, `showZoom`, `rotationGesture`, `useOnlineLayers` and the layers' definition.
 * Edit mode settings are ignored.
 *
 * Layers can be selected with a [LayerSettingsBottomSheetDialogFragment] and local layers can be
 * added from the device storage. The base layer is the selected online layer, when enabled,
 * followed by selected embedded tiles layers (`mbtiles` or `pmtiles`). Selected GeoJSON vector
 * layers are drawn above all tile layers.
 *
 * @author S. Grimault
 */
@AndroidEntryPoint
class MapLibreFragment : Fragment(),
    LayerSettingsBottomSheetDialogFragment.OnLayerSettingsDialogFragmentListener {

    private var mapView: MapView? = null
    private var mapLibreMap: MapLibreMap? = null
    private var scaleBarView: ScaleBarView? = null
    private var zoomButton: ZoomButton? = null
    private var attributionButton: AttributionButton? = null
    private var myLocationButton: MyLocationButton? = null
    private var rotateCompassButton: RotateCompassButton? = null
    private var layersFab: FloatingActionButton? = null
    private var mapViewInitialized = false
    private var mapViewSavedState: Bundle? = null
    private var styleRevision = 0L

    private val layerViewModel: LayerViewModel by viewModels()

    private val loadLocalLayerResultLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri = result.data?.data
            if (result.resultCode != Activity.RESULT_OK || uri == null) return@registerForActivityResult

            layerViewModel.addLayer(uri)
                .observe(viewLifecycleOwner) { layerState ->
                    (layerState as? LayerState.Error)?.also { showAddLayerError(it.error) }
                }
        }

    private val requestLocationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            myLocationButton?.onPermissionResult(granted)
        }

    private val manageExternalStoragePermission = ManageExternalStoragePermission(
        caller = this,
        context = { requireContext() },
        onGranted = {
            val purpose = pendingStorageRequest
            pendingStorageRequest = null
            layerViewModel.init(mapSettings)
            initializeMapView()
            if (purpose == STORAGE_REQUEST_PICKER) {
                viewLifecycleOwner.lifecycleScope.launch {
                    layerViewModel.retryLocalLayers(mapSettings)
                    layersFab?.isEnabled = true
                    launchLocalLayerPicker()
                }
            } else {
                layersFab?.isEnabled = true
            }
        },
        onDenied = {
            pendingStorageRequest = null
            layerViewModel.init(mapSettings)
            initializeMapView()
            layersFab?.isEnabled = true
            Logger.warn { "storage permission not granted; local layers may be unavailable" }
            view?.also {
                Snackbar.make(
                    it,
                    R.string.snackbar_storage_permission_denied,
                    Snackbar.LENGTH_LONG
                )
                    .show()
            }
        })

    private lateinit var mapSettings: MapSettings
    private var pendingStorageRequest: String? = null
    private var lastGlobalOnlineLayers = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pendingStorageRequest = savedInstanceState?.getString(STATE_STORAGE_REQUEST)
        mapSettings = requireNotNull(
            arguments?.let {
                BundleCompat.getParcelable(
                    it,
                    ARG_MAP_SETTINGS,
                    MapSettings::class.java
                )
            }) { "missing argument $ARG_MAP_SETTINGS" }
        MapSettingsPreferencesUtils.setDefaultPreferences(requireContext(), mapSettings)
        val online = MapSettingsPreferencesUtils.useOnlineLayers(requireContext(), mapSettings.useOnlineLayers)
        lastGlobalOnlineLayers = savedInstanceState?.getBoolean(STATE_GLOBAL_ONLINE_LAYERS) ?: online
        mapSettings = MapSettings.Builder().from(mapSettings).useOnlineLayers(online).build()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        MapLibre.getInstance(requireContext())

        return inflater.inflate(
            R.layout.fragment_map_libre,
            container,
            false
        )
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(
            view,
            savedInstanceState
        )

        mapView = view.findViewById(R.id.map)
        mapViewSavedState = savedInstanceState
        zoomButton = view.findViewById(R.id.zoom_button)
        attributionButton = view.findViewById(R.id.attribution_button)
        scaleBarView = view.findViewById(R.id.scale_bar)
        myLocationButton = view.findViewById(R.id.fab_location)
        rotateCompassButton = view.findViewById(R.id.fab_ml_compass)
        layersFab = view.findViewById<FloatingActionButton>(R.id.fab_layers)
            .also {
                it.setOnClickListener {
                    LayerSettingsBottomSheetDialogFragment.newInstance()
                        .show(
                            childFragmentManager,
                            LAYER_SETTINGS_DIALOG_FRAGMENT
                        )
                }
            }

        applyPreferences()

        if (!layerViewModel.isInitialized && pendingStorageRequest == null) {
            requestStoragePermission(STORAGE_REQUEST_INITIALIZATION)
        } else {
            layersFab?.isEnabled = pendingStorageRequest == null
            if (layerViewModel.isInitialized) initializeMapView()
        }
    }

    private fun initializeMapView() {
        val mapView = mapView ?: return
        if (mapViewInitialized) return
        mapView.onCreate(mapViewSavedState)
        mapViewSavedState = null
        mapViewInitialized = true

        mapView.getMapAsync { map ->
            mapLibreMap = map
            configure(map)
            zoomButton?.setMap(map)
            rotateCompassButton?.setMap(map)
            myLocationButton?.setListener(object : MyLocationButton.OnMyLocationButtonListener {
                override fun getMap() = map

                override fun getMaxBounds(): LatLngBounds? =
                    mapSettings.maxBounds?.toMapLibreLatLngBounds()

                override fun checkPermissions(permission: String) {
                    requestLocationPermission.launch(permission)
                }
            })
            // Observation can synchronously load a style, so bind the location overlay first.
            layerViewModel.mapLayers.observe(viewLifecycleOwner) {
                showMapLayers(map, it)
            }
        }

        val state = lifecycle.currentState
        if (state.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (state.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
    }

    override fun onStart() {
        super.onStart()
        if (mapViewInitialized) mapView?.onStart()
    }

    override fun onResume() {
        super.onResume()
        if (mapViewInitialized) mapView?.onResume()
        applyPreferences()
        myLocationButton?.onResume()
    }

    override fun onPause() {
        myLocationButton?.onPause()
        if (mapViewInitialized) mapView?.onPause()
        super.onPause()
    }

    override fun onStop() {
        if (mapViewInitialized) mapView?.onStop()
        super.onStop()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (mapViewInitialized) mapView?.onLowMemory()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_STORAGE_REQUEST, pendingStorageRequest)
        outState.putBoolean(STATE_GLOBAL_ONLINE_LAYERS, lastGlobalOnlineLayers)
        if (mapViewInitialized) mapView?.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        styleRevision++
        myLocationButton?.onDestroy()
        myLocationButton = null
        rotateCompassButton?.onDestroy()
        rotateCompassButton = null
        if (mapViewInitialized) mapView?.onDestroy()
        mapView = null
        mapViewInitialized = false
        mapViewSavedState = null
        mapLibreMap = null
        scaleBarView = null
        zoomButton = null
        attributionButton = null
        layersFab = null

        super.onDestroyView()
    }

    private fun configure(map: MapLibreMap) {
        if (mapSettings.minZoomLevel > 0.0) map.setMinZoomPreference(mapSettings.minZoomLevel)
        if (mapSettings.maxZoomLevel > 0.0) map.setMaxZoomPreference(mapSettings.maxZoomLevel)

        mapSettings.maxBounds?.also {
            map.setLatLngBoundsForCameraTarget(it.toMapLibreLatLngBounds())
        }

        val target = mapSettings.center?.toMapLibreLatLng()
            ?: mapSettings.maxBounds?.toMapLibreLatLngBounds()?.center

        map.cameraPosition = CameraPosition.Builder()
            .apply { target?.also { target(it) } }
            .zoom(mapSettings.zoom.coerceAtLeast(mapSettings.minZoomLevel))
            .build()

        scaleBarView?.also { scaleBar ->
            val updateScale = {
                map.cameraPosition.target?.also {
                    scaleBar.update(map.projection.getMetersPerPixelAtLatitude(it.latitude))
                }
            }

            map.addOnCameraMoveListener { updateScale() }
            map.addOnCameraIdleListener { updateScale() }
        }

        applyPreferences()
    }

    /**
     * Refreshes the map controls from the shared preferences.
     */
    private fun applyPreferences() {
        val context = context ?: return

        val online = MapSettingsPreferencesUtils.useOnlineLayers(context, mapSettings.useOnlineLayers)
        if (online != lastGlobalOnlineLayers) {
            lastGlobalOnlineLayers = online
            mapSettings = MapSettings.Builder().from(mapSettings).useOnlineLayers(online).build()
            layerViewModel.applyGlobalOnlineLayers(online)
        }

        scaleBarView?.visibility = if (MapSettingsPreferencesUtils.showScale(context)) View.VISIBLE else View.GONE
        zoomButton?.visibility = if (MapSettingsPreferencesUtils.showZoom(context)) View.VISIBLE else View.GONE
        rotateCompassButton?.isCompassEnabled = MapSettingsPreferencesUtils.showCompass(context)

        mapLibreMap?.uiSettings?.apply {
            isLogoEnabled = false
            // replaced by AttributionButton
            isAttributionEnabled = false
            // replaced by RotateCompassButton
            isCompassEnabled = false
            isRotateGesturesEnabled = MapSettingsPreferencesUtils.rotationGesture(context)
        }
    }

    private fun showMapLayers(
        map: MapLibreMap,
        mapLayers: List<MapLayer>
    ) {
        Logger.info {
            mapLayers.joinToString("\n") { mapLayer ->
                when (mapLayer) {
                    is MapLayer.LocalTiles -> "local tiles layer '${mapLayer.settings.label}' (${mapLayer.file})"
                    is MapLayer.OnlineTiles -> "online tiles layer '${mapLayer.settings.label}'"
                    is MapLayer.GeoJson -> "GeoJSON layer '${mapLayer.settings.label}'"
                }
            }.ifEmpty { "no map layer found" }
        }

        val revision = ++styleRevision
        val currentView = mapView ?: return
        map.setStyle(MapLayerStyleFactory.build(mapLayers)) { style ->
            if (mapLibreMap !== map || mapView !== currentView || revision != styleRevision) return@setStyle

            myLocationButton?.onStyleLoaded(style)
            val focus = layerViewModel.focusFor(mapLayers) ?: return@setStyle

            currentView.doOnLayout {
                if (mapLibreMap !== map || mapView !== currentView || revision != styleRevision ||
                    layerViewModel.focusFor(mapLayers) != focus) return@doOnLayout

                if (currentView.width <= 0 || currentView.height <= 0) {
                    Logger.warn { "map has no usable viewport for local layer extent, keeping camera unchanged" }
                    layerViewModel.consumeFocus(focus)
                    return@doOnLayout
                }

                val bounds = focus.bounds
                val update = if (bounds.latitudeSpan == 0.0 && bounds.longitudeSpan == 0.0) {
                    CameraUpdateFactory.newLatLng(bounds.center)
                } else {
                    CameraUpdateFactory.newLatLngBounds(
                        bounds,
                        (LOCAL_LAYER_PADDING_DP * currentView.resources.displayMetrics.density)
                            .roundToInt().coerceAtMost(minOf(currentView.width, currentView.height) / 4)
                    )
                }

                map.moveCamera(update)
                layerViewModel.consumeFocus(focus)
            }
        }

        attributionButton?.attribution = MapLayerStyleFactory.attribution(mapLayers)
    }

    override fun onSelectedLayers(
        layers: List<LayerState.SelectedLayer>,
        useOnlineLayers: Boolean
    ) {
        Logger.debug {
            "selected layers:\n${layers.joinToString("\n") { "\t'${it.settings.label}': ${it.source}" }}"
        }

        viewLifecycleOwner.lifecycleScope.launch {
            layerViewModel.useOnlineLayers(useOnlineLayers)
            layerViewModel.load(layers.filter {
                it.active || (!lastGlobalOnlineLayers && !useOnlineLayers && it.settings.isOnline())
            })
        }
    }

    override fun onAddLayer() {
        requestStoragePermission(STORAGE_REQUEST_PICKER)
    }

    private fun requestStoragePermission(purpose: String) {
        pendingStorageRequest = purpose
        layersFab?.isEnabled = false
        manageExternalStoragePermission.request()
    }

    private fun launchLocalLayerPicker() {
        loadLocalLayerResultLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "application/geo+json",
                    "application/json",
                    "application/octet-stream",
                    "application/vnd.sqlite3",
                    "application/x-binary",
                    "application/x-sqlite3",
                    "text/plain"
                )
            )
        })
    }

    private fun showAddLayerError(error: LayerException) {
        val label = error.layerSettings.label
        val message = when (error) {
            is LayerException.InvalidFileLayerException -> getString(
                R.string.snackbar_add_layer_error_invalid_file,
                label
            )

            is LayerException.NotSupportedException -> getString(
                R.string.snackbar_add_layer_error_not_supported,
                label
            )

            is LayerException.NotFoundException -> getString(
                R.string.snackbar_add_layer_error_not_found,
                label
            )

            else -> getString(
                R.string.snackbar_add_layer_error,
                label
            )
        }

        view?.also {
            Snackbar.make(
                it,
                message,
                Snackbar.LENGTH_LONG
            )
                .show()
        }
    }

    companion object {
        private const val ARG_MAP_SETTINGS = "arg_map_settings"
        private const val STATE_STORAGE_REQUEST = "state_storage_request"
        private const val STATE_GLOBAL_ONLINE_LAYERS = "state_global_online_layers"
        private const val STORAGE_REQUEST_INITIALIZATION = "initialization"
        private const val STORAGE_REQUEST_PICKER = "picker"
        private const val LAYER_SETTINGS_DIALOG_FRAGMENT = "layer_settings_dialog_fragment"
        private const val LOCAL_LAYER_PADDING_DP = 32

        @JvmStatic
        fun newInstance(mapSettings: MapSettings) = MapLibreFragment().apply {
            arguments = Bundle().apply {
                putParcelable(
                    ARG_MAP_SETTINGS,
                    mapSettings
                )
            }
        }
    }
}
