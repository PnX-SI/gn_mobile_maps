package fr.geonature.maps.maplibre.layer.presentation

import android.net.Uri
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.test.core.app.ApplicationProvider
import fr.geonature.maps.maplibre.layer.domain.BaseLayer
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
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
                    .toSet()
            )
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
            coEvery { repository.prepareLayerFromSettings(local, any()) } returns
                LayerState.Error(LayerException.NotFoundException(local))
            viewModel.init(settings)
            runCurrent()
            assertTrue(viewModel.getSelectedLayers().single().active)

            viewModel.applyGlobalOnlineLayers(false)
            runCurrent()
            assertFalse(viewModel.getSelectedLayers().single().active)
            assertEquals(emptyList<BaseLayer>(), viewModel.baseLayers.value)

            viewModel.applyGlobalOnlineLayers(true)
            runCurrent()
            assertTrue(viewModel.getSelectedLayers().single().active)
            assertTrue(viewModel.baseLayers.value?.single() is BaseLayer.Online)
        }

    @Test
    fun `global preference changes during initialization use the latest value`() = runTest(dispatcher) {
        val pending = CompletableDeferred<LayerState>()
        coEvery { repository.prepareLayerFromSettings(local, any()) } coAnswers { pending.await() }
        viewModel.init(settings)
        runCurrent()
        viewModel.applyGlobalOnlineLayers(false)
        runCurrent()
        pending.complete(LayerState.Error(LayerException.NotFoundException(local)))
        runCurrent()
        assertFalse(viewModel.getSelectedLayers().single().active)
        assertEquals(emptyList<BaseLayer>(), viewModel.baseLayers.value)
    }

    @Test
    fun `initially disabled online layers remain selected for later activation`() = runTest(dispatcher) {
        coEvery { repository.prepareLayerFromSettings(local, any()) } returns
            LayerState.Error(LayerException.NotFoundException(local))
        viewModel.init(settings.builder().useOnlineLayers(false).build())
        runCurrent()
        assertFalse(viewModel.getSelectedLayers().single().active)
        viewModel.applyGlobalOnlineLayers(true)
        runCurrent()
        assertTrue(viewModel.getSelectedLayers().single().active)
    }

    @Test
    fun `online base layer stays below all selected local files in settings order`() {
        val mbtiles = temporaryFolder.newFile("first.mbtiles")
        val extra = temporaryFolder.newFile("extra.mbtiles")
        val pmtiles = temporaryFolder.newFile("second.pmtiles")
        val first = LayerSettings.Builder.newInstance().from(local).order(1).build()
        val second = LayerSettings.Builder.newInstance()
            .label("second")
            .addSource("second.pmtiles")
            .order(2)
            .build()

        val result = LayerViewModel.toBaseLayers(
            listOf(
                LayerState.SelectedLayer(second, listOf(Uri.fromFile(pmtiles))),
                LayerState.SelectedLayer(online, online.getSourcesAsUri()),
                LayerState.SelectedLayer(first, listOf(Uri.fromFile(mbtiles), Uri.fromFile(extra)))
            )
        )

        assertEquals(
            listOf(
                BaseLayer.Online(online, listOf("https://a.tile.openstreetmap.org/{z}/{x}/{y}.png")),
                BaseLayer.Local(first, mbtiles),
                BaseLayer.Local(first, extra),
                BaseLayer.Local(second, pmtiles)
            ),
            result
        )
    }

    @Test
    fun `inactive missing and non tiles layers are excluded without hiding valid tiles`() {
        val file = temporaryFolder.newFile("valid.mbtiles")
        val vector = LayerSettings.Builder.newInstance()
            .label("vector")
            .addSource("features.geojson")
            .build()

        assertEquals(
            listOf(BaseLayer.Local(local, file)),
            LayerViewModel.toBaseLayers(
                listOf(
                    LayerState.SelectedLayer(online, online.getSourcesAsUri(), active = false),
                    LayerState.SelectedLayer(local, listOf(Uri.parse("file:///missing.mbtiles"), Uri.fromFile(file))),
                    LayerState.SelectedLayer(vector, listOf(Uri.fromFile(file)))
                )
            )
        )
        assertEquals(emptyList<BaseLayer>(), LayerViewModel.toBaseLayers(emptyList()))
    }

    @Test
    fun `changing selection and online availability preserves remaining local base layers`() =
        runTest(dispatcher) {
            val file = temporaryFolder.newFile("local.mbtiles")
            coEvery { repository.prepareLayerFromSettings(local, any()) } returns
                LayerState.Layer(local, listOf(Uri.fromFile(file)))
            viewModel.init(settings)
            runCurrent()
            assertEquals(listOf(online, local), viewModel.baseLayers.value?.map { it.settings })

            viewModel.applyGlobalOnlineLayers(false)
            runCurrent()
            assertEquals(listOf(BaseLayer.Local(local, file)), viewModel.baseLayers.value)

            viewModel.applyGlobalOnlineLayers(true)
            runCurrent()
            assertEquals(listOf(online, local), viewModel.baseLayers.value?.map { it.settings })

            viewModel.load(viewModel.getSelectedLayers().filter { it.settings.isOnline() })
            assertEquals(listOf(online), viewModel.baseLayers.value?.map { it.settings })
        }
}
