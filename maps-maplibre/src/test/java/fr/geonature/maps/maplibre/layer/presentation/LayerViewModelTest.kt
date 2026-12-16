package fr.geonature.maps.maplibre.layer.presentation

import android.net.Uri
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.Observer
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import fr.geonature.maps.maplibre.layer.domain.MapLayer
import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.maplibre.layer.error.LayerException
import fr.geonature.maps.maplibre.layer.repository.ILayerRepository
import fr.geonature.maps.settings.LayerSettings
import fr.geonature.maps.settings.MapSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Unit tests about [LayerViewModel].
 *
 * @author S. Grimault
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LayerViewModelTest {
    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<ILayerRepository>()
    private val settings = MapSettings.Builder.newInstance()
        .addLayer(
            "online",
            "https://a.tile.openstreetmap.org"
        )
        .addLayer(
            "local",
            "local.mbtiles"
        )
        .build()
    private val online = settings.layersSettings.first { it.isOnline() }
    private val local = settings.layersSettings.first { !it.isOnline() }
    private lateinit var viewModel: LayerViewModel

    private suspend fun awaitMapLayers(predicate: (List<MapLayer>) -> Boolean): List<MapLayer> {
        viewModel.mapLayers.value?.takeIf(predicate)
            ?.also { return it }

        val latch = CountDownLatch(1)
        var result: List<MapLayer>? = null
        val observer = Observer<List<MapLayer>> { layers ->
            if (predicate(layers)) {
                result = layers
                latch.countDown()
            }
        }
        viewModel.mapLayers.observeForever(observer)

        try {
            assertTrue(
                "map layers were not published in time",
                withContext(Dispatchers.IO) { latch.await(5, TimeUnit.SECONDS) }
            )
            return requireNotNull(result)
        } finally {
            viewModel.mapLayers.removeObserver(observer)
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.getSelectedLayers() } returns emptyList()
        coEvery { repository.setSelectedLayers(any()) } returns Unit
        coEvery {
            repository.prepareLayerFromSettings(
                online,
                any()
            )
        } returns LayerState.Layer(
            online,
            online.getSourcesAsUri()
        )
        viewModel = LayerViewModel(
            ApplicationProvider.getApplicationContext(),
            repository
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `successful picker addition focuses the published layer once and not again after reload`() =
        runTest(dispatcher) {
            val file = temporaryFolder.newFile("added.geojson").apply {
                writeText("""{"type":"LineString","coordinates":[[2,43],[5,49]]}""")
            }
            val added = LayerSettings(label = "local", source = listOf(file.absolutePath))
            val uri = Uri.fromFile(file)
            coEvery { repository.addLayerFromURI(uri) } returns LayerState.Layer(added, listOf(uri))
            val observer = Observer<LayerState> {}
            val result = viewModel.addLayer(uri)
            result.observeForever(observer)
            try {
                runCurrent()
                val published = awaitMapLayers { it.singleOrNull()?.settings == added }
                val focus = requireNotNull(viewModel.focusFor(published))
                assertEquals(org.maplibre.android.geometry.LatLngBounds.from(49.0, 5.0, 43.0, 2.0), focus.bounds)
                assertNull(viewModel.focusFor(published.toList()))

                viewModel.consumeFocus(focus)
                assertNull(viewModel.focusFor(published))
                viewModel.load(viewModel.getSelectedLayers())
                val next = awaitMapLayers { it !== published && it.singleOrNull()?.settings == added }
                assertNull(viewModel.focusFor(next))
            } finally {
                result.removeObserver(observer)
            }
        }

    @Test
    fun `missing bounds and ordinary loads never request focus`() = runTest(dispatcher) {
        val file = temporaryFolder.newFile("empty.geojson").apply {
            writeText("""{"type":"FeatureCollection","features":[]}""")
        }
        val added = LayerSettings(label = "empty", source = listOf(file.absolutePath))
        val uri = Uri.fromFile(file)
        coEvery { repository.addLayerFromURI(uri) } returns LayerState.Layer(added, listOf(uri))
        val observer = Observer<LayerState> {}
        val result = viewModel.addLayer(uri)
        result.observeForever(observer)
        try {
            runCurrent()
            val published = awaitMapLayers { it.singleOrNull()?.settings == added }
            assertNull(viewModel.focusFor(published))
            viewModel.load(viewModel.getSelectedLayers())
            assertNull(viewModel.focusFor(awaitMapLayers { it !== published }))
        } finally {
            result.removeObserver(observer)
        }
    }

    @Test
    fun `failed picker addition does not request focus or change selection`() = runTest(dispatcher) {
        val uri = Uri.parse("file:///missing.geojson")
        coEvery { repository.addLayerFromURI(uri) } returns LayerState.Error(LayerException.NotFoundException(local))
        val observer = Observer<LayerState> {}
        val result = viewModel.addLayer(uri)
        result.observeForever(observer)
        try {
            runCurrent()
            assertTrue(result.value is LayerState.Error)
            assertTrue(viewModel.getSelectedLayers().isEmpty())
            assertNull(viewModel.mapLayers.value)
            assertNull(viewModel.focusFor(emptyList()))
        } finally {
            result.removeObserver(observer)
        }
    }

    @Test
    fun `new addition supersedes an unconsumed focus even with the same label`() = runTest(dispatcher) {
        val observations = mutableListOf<Pair<androidx.lifecycle.LiveData<LayerState>, Observer<LayerState>>>()
        suspend fun add(name: String, longitude: Int): List<MapLayer> {
            val file = temporaryFolder.newFile(name).apply {
                writeText("""{"type":"Point","coordinates":[$longitude,45]}""")
            }
            val added = LayerSettings(label = "same label", source = listOf(file.absolutePath))
            val uri = Uri.fromFile(file)
            coEvery { repository.addLayerFromURI(uri) } returns LayerState.Layer(added, listOf(uri))
            val result = viewModel.addLayer(uri)
            val observer = Observer<LayerState> {}
            observations.add(result to observer)
            result.observeForever(observer)
            runCurrent()
            return awaitMapLayers { layers -> layers.any { it.settings == added } }
        }
        try {
            val first = add("first.geojson", 2)
            val firstFocus = requireNotNull(viewModel.focusFor(first))
            val second = add("second.geojson", 5)
            val secondFocus = requireNotNull(viewModel.focusFor(second))
            assertEquals(5.0, secondFocus.bounds.longitudeEast, 0.0)
            assertNull(viewModel.focusFor(first))
            viewModel.consumeFocus(firstFocus)
            assertEquals(secondFocus, viewModel.focusFor(second))
        } finally {
            observations.forEach { (result, observer) -> result.removeObserver(observer) }
        }
    }

    @Test
    fun `delayed earlier publication cannot replace the latest addition or its focus`() =
        runTest(dispatcher) {
            val files = listOf("early.geojson", "latest.geojson").mapIndexed { index, name ->
                temporaryFolder.newFile(name).apply {
                    writeText("""{"type":"Point","coordinates":[${index + 2},45]}""")
                }
            }
            val added = files.map { file ->
                LayerState.Layer(
                    LayerSettings(label = file.name, source = listOf(file.absolutePath)),
                    listOf(Uri.fromFile(file))
                )
            }
            added.forEach { layer ->
                coEvery { repository.addLayerFromURI(layer.source.single()) } returns layer
            }
            val persistenceGate = CompletableDeferred<Unit>()
            coEvery { repository.setSelectedLayers(any()) } coAnswers {
                if (firstArg<List<LayerState.SelectedLayer>>().size == 1) persistenceGate.await()
            }
            val observer = Observer<LayerState> {}
            val firstResult = viewModel.addLayer(added.first().source.single())
            val secondResult = viewModel.addLayer(added.last().source.single())
            firstResult.observeForever(observer)
            runCurrent()
            secondResult.observeForever(observer)
            try {
                runCurrent()
                val latest = awaitMapLayers { it.size == 2 }
                val latestFocus = requireNotNull(viewModel.focusFor(latest))
                assertEquals(3.0, latestFocus.bounds.longitudeEast, 0.0)
                persistenceGate.complete(Unit)
                runCurrent()
                viewModel.viewModelScope.coroutineContext[Job]?.children?.toList()?.joinAll()
                assertTrue(viewModel.mapLayers.value === latest)
                assertEquals(latestFocus, viewModel.focusFor(latest))
            } finally {
                persistenceGate.complete(Unit)
                firstResult.removeObserver(observer)
                secondResult.removeObserver(observer)
            }
        }

    @Test
    fun `retry waits for initialization and restores a local layer without dropping online selection`() =
        runTest(dispatcher) {
            val firstResult = CompletableDeferred<LayerState>()
            var calls = 0
            coEvery {
                repository.prepareLayerFromSettings(
                    local,
                    any()
                )
            } coAnswers {
                if (calls++ == 0) firstResult.await()
                else LayerState.Layer(
                    local,
                    listOf(Uri.parse("file:///local.mbtiles"))
                )
            }

            assertFalse(viewModel.isInitialized)
            viewModel.init(settings)
            assertTrue(viewModel.isInitialized)
            runCurrent()
            val retry = async { viewModel.retryLocalLayers(settings) }
            runCurrent()
            coVerify(exactly = 1) {
                repository.prepareLayerFromSettings(
                    local,
                    any()
                )
            }

            firstResult.complete(LayerState.Error(LayerException.NotFoundException(local)))
            retry.await()

            assertEquals(
                setOf(
                online,
                local
            ),
                viewModel.getSelectedLayers()
                    .map { it.settings }
                    .toSet())
            coVerify(exactly = 2) {
                repository.prepareLayerFromSettings(
                    local,
                    any()
                )
            }
            coVerify(exactly = 1) {
                repository.prepareLayerFromSettings(
                    online,
                    any()
                )
            }
        }

    @Test
    fun `failed retry keeps the error and online selection`() = runTest(dispatcher) {
        val error = LayerState.Error(LayerException.NotFoundException(local))
        coEvery {
            repository.prepareLayerFromSettings(
                local,
                any()
            )
        } returns error

        viewModel.init(settings)
        viewModel.retryLocalLayers(settings)

        assertTrue(
            viewModel.getAllLayers()
                .contains(error)
        )
        assertEquals(
            listOf(online),
            viewModel.getSelectedLayers()
                .map { it.settings })
    }

    @Test
    fun `global online preference changes preserve selected layers and publish the base layer`() =
        runTest(dispatcher) {
            coEvery {
                repository.prepareLayerFromSettings(
                    local,
                    any()
                )
            } returns LayerState.Error(LayerException.NotFoundException(local))
            viewModel.init(settings)
            runCurrent()
            assertTrue(
                viewModel.getSelectedLayers()
                    .single().active
            )

            viewModel.applyGlobalOnlineLayers(false)
            runCurrent()
            assertFalse(
                viewModel.getSelectedLayers()
                    .single().active
            )
            assertEquals(
                emptyList<MapLayer>(),
                awaitMapLayers { it.isEmpty() })

            viewModel.applyGlobalOnlineLayers(true)
            runCurrent()
            assertTrue(
                viewModel.getSelectedLayers()
                    .single().active
            )
            assertTrue(awaitMapLayers { it.singleOrNull() is MapLayer.OnlineTiles }.single() is MapLayer.OnlineTiles)
        }

    @Test
    fun `global preference changes during initialization use the latest value`() =
        runTest(dispatcher) {
            val pending = CompletableDeferred<LayerState>()
            coEvery {
                repository.prepareLayerFromSettings(
                    local,
                    any()
                )
            } coAnswers { pending.await() }
            viewModel.init(settings)
            runCurrent()
            viewModel.applyGlobalOnlineLayers(false)
            runCurrent()
            pending.complete(LayerState.Error(LayerException.NotFoundException(local)))
            runCurrent()
            assertFalse(
                viewModel.getSelectedLayers()
                    .single().active
            )
            assertEquals(
                emptyList<MapLayer>(),
                awaitMapLayers { it.isEmpty() })
        }

    @Test
    fun `initially disabled online layers remain selected for later activation`() =
        runTest(dispatcher) {
            coEvery {
                repository.prepareLayerFromSettings(
                    local,
                    any()
                )
            } returns LayerState.Error(LayerException.NotFoundException(local))
            viewModel.init(
                settings.builder()
                    .useOnlineLayers(false)
                    .build()
            )
            runCurrent()
            assertFalse(
                viewModel.getSelectedLayers()
                    .single().active
            )
            viewModel.applyGlobalOnlineLayers(true)
            runCurrent()
            assertTrue(
                viewModel.getSelectedLayers()
                    .single().active
            )
        }

    @Test
    fun `online base layer stays below all selected local files in settings order`() {
        val mbtiles = temporaryFolder.newFile("first.mbtiles")
        val extra = temporaryFolder.newFile("extra.mbtiles")
        val pmtiles = temporaryFolder.newFile("second.pmtiles")
        val first = LayerSettings.Builder.newInstance()
            .from(local)
            .order(1)
            .build()
        val second = LayerSettings.Builder.newInstance()
            .label("second")
            .addSource("second.pmtiles")
            .order(2)
            .build()

        val result = LayerViewModel.toMapLayers(
            listOf(
                LayerState.SelectedLayer(
                    second,
                    listOf(Uri.fromFile(pmtiles))
                ),
                LayerState.SelectedLayer(
                    online,
                    online.getSourcesAsUri()
                ),
                LayerState.SelectedLayer(
                    first,
                    listOf(
                        Uri.fromFile(mbtiles),
                        Uri.fromFile(extra)
                    )
                )
            )
        )

        assertEquals(
            listOf(
                MapLayer.OnlineTiles(
                    online,
                    listOf("https://a.tile.openstreetmap.org/{z}/{x}/{y}.png")
                ),
                MapLayer.LocalTiles(
                    first,
                    mbtiles
                ),
                MapLayer.LocalTiles(
                    first,
                    extra
                ),
                MapLayer.LocalTiles(
                    second,
                    pmtiles
                )
            ),
            result
        )
    }

    @Test
    fun `map layers order online tiles before local tiles and GeoJSON`() {
        val firstLocalFile = temporaryFolder.newFile("first.mbtiles")
        val secondLocalFile = temporaryFolder.newFile("second.mbtiles")
        val geoJsonFile = temporaryFolder.newFile("features.geojson")
            .apply {
                writeText("""{"type":"FeatureCollection","features":[]}""")
            }
        val firstLocal = LayerSettings.Builder.newInstance()
            .from(local)
            .order(1)
            .build()
        val secondLocal = LayerSettings.Builder.newInstance()
            .label("second local")
            .addSource("second.mbtiles")
            .order(2)
            .build()
        val geoJson = LayerSettings.Builder.newInstance()
            .label("features")
            .addSource("features.geojson")
            .build()

        val result = LayerViewModel.toMapLayers(
            listOf(
                LayerState.SelectedLayer(
                    geoJson,
                    listOf(Uri.fromFile(geoJsonFile))
                ),
                LayerState.SelectedLayer(
                    secondLocal,
                    listOf(Uri.fromFile(secondLocalFile))
                ),
                LayerState.SelectedLayer(
                    online,
                    online.getSourcesAsUri()
                ),
                LayerState.SelectedLayer(
                    firstLocal,
                    listOf(Uri.fromFile(firstLocalFile))
                )
            )
        )

        assertEquals(
            listOf(
                MapLayer.OnlineTiles::class,
                MapLayer.LocalTiles::class,
                MapLayer.LocalTiles::class,
                MapLayer.GeoJson::class
            ),
            result.map { it::class })
        assertEquals(
            listOf(
                online,
                firstLocal,
                secondLocal,
                geoJson
            ),
            result.map { it.settings })
        assertTrue(
            result.zipWithNext()
                .all { (first, second) -> first <= second })
    }

    @Test
    fun `inactive missing and non tiles layers are excluded without hiding valid tiles`() {
        val file = temporaryFolder.newFile("valid.mbtiles")
        val geoJsonFile = temporaryFolder.newFile("features.geojson")
            .apply {
                writeText("""{"type":"FeatureCollection","features":[]}""")
            }
        val vector = LayerSettings.Builder.newInstance()
            .label("vector")
            .addSource("features.geojson")
            .build()

        assertEquals(
            listOf(
                MapLayer.LocalTiles(
                    local,
                    file
                ),
                MapLayer.GeoJson(
                    vector,
                    """{"type":"FeatureCollection","features":[]}"""
                )
            ),
            LayerViewModel.toMapLayers(
                listOf(
                    LayerState.SelectedLayer(
                        online,
                        online.getSourcesAsUri(),
                        active = false
                    ),
                    LayerState.SelectedLayer(
                        local,
                        listOf(
                            Uri.parse("file:///missing.mbtiles"),
                            Uri.fromFile(file)
                        )
                    ),
                    LayerState.SelectedLayer(
                        vector,
                        listOf(Uri.fromFile(geoJsonFile))
                    )
                )
            )
        )
        assertEquals(
            emptyList<MapLayer>(),
            LayerViewModel.toMapLayers(emptyList())
        )
    }

    @Test
    fun `selected GeoJSON layers are read in settings order and inactive vectors are excluded`() {
        val firstFile = temporaryFolder.newFile("first.geojson")
            .apply {
                writeText("""{"type":"FeatureCollection","features":[]}""")
            }
        val secondFile = temporaryFolder.newFile("second.json")
            .apply {
                writeText("""{"type":"FeatureCollection","features":[]}""")
            }
        val firstSettings = LayerSettings.Builder.newInstance()
            .label("first")
            .addSource(firstFile.absolutePath)
            .order(1)
            .build()
        val secondSettings = LayerSettings.Builder.newInstance()
            .label("second")
            .addSource(secondFile.absolutePath)
            .order(2)
            .build()
        val inactiveSettings = LayerSettings.Builder.newInstance()
            .label("inactive")
            .addSource("inactive.geojson")
            .order(3)
            .build()

        assertEquals(
            listOf(
                firstSettings,
                secondSettings
            ),
            LayerViewModel.toMapLayers(
                listOf(
                    LayerState.SelectedLayer(
                        secondSettings,
                        listOf(Uri.fromFile(secondFile))
                    ),
                    LayerState.SelectedLayer(
                        inactiveSettings,
                        emptyList(),
                        active = false
                    ),
                    LayerState.SelectedLayer(
                        firstSettings,
                        listOf(Uri.fromFile(firstFile))
                    )
                )
            )
                .map { it.settings })
        assertEquals(
            listOf(
                """{"type":"FeatureCollection","features":[]}""",
                """{"type":"FeatureCollection","features":[]}"""
            ),
            LayerViewModel.toMapLayers(
                listOf(
                    LayerState.SelectedLayer(
                        firstSettings,
                        listOf(Uri.fromFile(firstFile))
                    ),
                    LayerState.SelectedLayer(
                        secondSettings,
                        listOf(Uri.fromFile(secondFile))
                    )
                )
            )
                .map { (it as MapLayer.GeoJson).geoJson })
    }

    @Test
    fun `changing selection and online availability preserves remaining local base layers`() =
        runTest(dispatcher) {
            val file = temporaryFolder.newFile("local.mbtiles")
            coEvery {
                repository.prepareLayerFromSettings(
                    local,
                    any()
                )
            } returns LayerState.Layer(
                local,
                listOf(Uri.fromFile(file))
            )
            viewModel.init(settings)
            runCurrent()
            assertEquals(
                listOf(
                    online,
                    local
                ),
                awaitMapLayers { it.size == 2 }.map { it.settings })

            viewModel.applyGlobalOnlineLayers(false)
            runCurrent()
            assertEquals(
                listOf(
                    MapLayer.LocalTiles(
                        local,
                        file
                    )
                ),
                awaitMapLayers { it.singleOrNull() is MapLayer.LocalTiles })

            viewModel.applyGlobalOnlineLayers(true)
            runCurrent()
            assertEquals(
                listOf(
                online,
                local
            ),
                awaitMapLayers {
                    it.map { mapLayer -> mapLayer.settings } == listOf(
                        online,
                        local
                    )
                }.map { it.settings })

            viewModel.load(
                viewModel.getSelectedLayers()
                    .filter { it.settings.isOnline() })
            assertEquals(
                listOf(online),
                awaitMapLayers { it.map { mapLayer -> mapLayer.settings } == listOf(online) }.map { it.settings })
        }
}
