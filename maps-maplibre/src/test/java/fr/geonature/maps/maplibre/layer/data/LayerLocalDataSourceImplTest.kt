package fr.geonature.maps.maplibre.layer.data

import android.content.Context
import android.os.Environment
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.maplibre.layer.error.LayerException
import fr.geonature.maps.maplibre.layer.repository.LayerRepositoryImpl
import fr.geonature.maps.settings.LayerSettings
import fr.geonature.mountpoint.util.MountPointUtils
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowEnvironment
import java.io.File

/**
 * Unit tests about [LayerLocalDataSourceImpl].
 *
 * @author S. Grimault
 */
@RunWith(RobolectricTestRunner::class)
class LayerLocalDataSourceImplTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dataSource = LayerLocalDataSourceImpl(context)

    @Before
    fun setUp() {
        ShadowEnvironment.setExternalStorageState(
            MountPointUtils.getInternalStorage(context).mountPath,
            Environment.MEDIA_MOUNTED
        )
    }

    @Test
    fun `configured PMTiles v3 and other local files remain available`() = runTest {
        val pmTiles = pmTiles("valid.pmtiles", header())
        val mbTiles = temporaryFolder.newFile("valid.mbtiles")
        val settings = settings(pmTiles, mbTiles)

        assertEquals(
            listOf(pmTiles.toUri(), mbTiles.toUri()),
            dataSource.resolvesLocalLayerFromLayerSettings(settings)
        )
        assertTrue(dataSource.buildLocalLayerFromUri(pmTiles.toUri()) is LayerState.Layer)
    }

    @Test
    fun `each configured PMTiles is checked and errors cannot be selected`() = runTest {
        val valid = pmTiles("valid.pmtiles", header())
        val invalid = pmTiles("old.pmtiles", header().apply { this[7] = 2 })
        val settings = settings(valid, invalid)
        val selected = mockk<ISelectedLayersLocalDataSource>()
        coEvery { selected.getSelectedLayers() } returns setOf(valid.toUri(), invalid.toUri())
        val repository = LayerRepositoryImpl(dataSource, selected)

        val result = repository.prepareLayerFromSettings(settings)

        assertEquals(LayerState.Error(LayerException.NotSupportedException(settings)), result)
        assertEquals(listOf(result), repository.getAllLayers())
        assertTrue(repository.getSelectedLayers().isEmpty())
    }

    @Test
    fun `unsupported malformed and truncated PMTiles are rejected when added`() = runTest {
        val headers = listOf(
            header().apply { this[7] = 1 },
            header().apply { this[7] = 4 },
            header().apply { this[0] = 0 },
            header().copyOf(8),
            byteArrayOf()
        )
        headers.forEachIndexed { index, bytes ->
            val file = pmTiles("invalid$index.pmtiles", bytes)
            val result = dataSource.buildLocalLayerFromUri(file.toUri())
            assertTrue(result is LayerState.Error && result.error is LayerException.NotSupportedException)
        }
    }

    private fun settings(vararg files: File) = LayerSettings(
        label = "local",
        source = files.map { it.absolutePath }
    )

    private fun pmTiles(name: String, bytes: ByteArray): File =
        temporaryFolder.newFile(name).apply { writeBytes(bytes) }

    private fun header(): ByteArray = ByteArray(127).apply {
        "PMTiles".toByteArray(Charsets.US_ASCII).copyInto(this)
        this[7] = 3
    }
}
