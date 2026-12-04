package fr.geonature.maps.maplibre.layer.repository

import android.net.Uri
import fr.geonature.maps.maplibre.layer.data.ILayerLocalDataSource
import fr.geonature.maps.maplibre.layer.data.ISelectedLayersLocalDataSource
import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.maplibre.layer.error.LayerException
import fr.geonature.maps.settings.LayerSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Unit tests about [LayerRepositoryImpl].
 *
 * @author S. Grimault
 */
@RunWith(RobolectricTestRunner::class)
class LayerRepositoryImplTest {

    private val localDataSource = mockk<ILayerLocalDataSource>()
    private val selectedDataSource = mockk<ISelectedLayersLocalDataSource>(relaxUnitFun = true)
    private val repository = LayerRepositoryImpl(
        localDataSource,
        selectedDataSource
    )

    @Test
    fun `should prepare a valid online layer`() = runTest {
        val settings = LayerSettings.Builder.newInstance()
            .label("OSM")
            .addSource("https://a.tile.openstreetmap.org")
            .build()

        val state = repository.prepareLayerFromSettings(settings)

        assertTrue(state is LayerState.Layer)
        assertEquals(
            listOf(state),
            repository.getAllLayers()
        )
    }

    @Test
    fun `should return an error for an invalid local layer`() = runTest {
        val settings = LayerSettings.Builder.newInstance()
            .label("missing")
            .addSource("missing.mbtiles")
            .build()
        coEvery { localDataSource.resolvesLocalLayerFromLayerSettings(settings, null) } throws
                LayerException.NotFoundException(settings)

        val state = repository.prepareLayerFromSettings(settings)

        assertTrue(state is LayerState.Error)
    }

    @Test
    fun `should return selected layers from stored sources`() = runTest {
        val uri = Uri.parse("file:///tmp/a.mbtiles")
        val settings = LayerSettings.Builder.newInstance()
            .label("a")
            .addSource("a.mbtiles")
            .build()
        coEvery { localDataSource.resolvesLocalLayerFromLayerSettings(settings, null) } returns listOf(uri)
        coEvery { selectedDataSource.getSelectedLayers() } returns setOf(uri)

        repository.prepareLayerFromSettings(settings)

        assertEquals(
            listOf(uri),
            repository.getSelectedLayers().map { it.source.first() }
        )
    }

    @Test
    fun `should persist selected layers`() = runTest {
        val uri = Uri.parse("file:///tmp/a.mbtiles")
        val settings = LayerSettings.Builder.newInstance().label("a").addSource("a.mbtiles").build()

        repository.setSelectedLayers(listOf(LayerState.SelectedLayer(settings, listOf(uri))))

        coVerify { selectedDataSource.setSelectedLayers(setOf(uri)) }
    }
}
