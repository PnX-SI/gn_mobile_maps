package fr.geonature.maps.maplibre.layer

import android.database.sqlite.SQLiteDatabase
import fr.geonature.maps.maplibre.layer.data.LocalLayerBoundsReader
import fr.geonature.maps.maplibre.layer.domain.MapLayer
import fr.geonature.maps.settings.LayerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.maplibre.android.geometry.LatLngBounds
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Unit tests about [LocalLayerBoundsReader].
 *
 * @author S. Grimault
 */
@RunWith(RobolectricTestRunner::class)
class LocalLayerBoundsReaderTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `GeoJSON envelope includes only geometry positions and ignores altitude and bounding box`() {
        assertEquals(
            LatLngBounds.from(
                49.0,
                5.0,
                43.0,
                -2.0
            ),
            LocalLayerBoundsReader.read(
                MapLayer.GeoJson(
                    LayerSettings(
                        label = "local",
                        source = listOf("local.geojson")
                    ),
                    """{
                      "type":"FeatureCollection","bbox":[-180,-90,180,90],"features":[
                        {"type":"Feature","properties":{"coordinates":[999,999]},"geometry":null},
                        {"type":"Feature","properties":{},"geometry":{"type":"GeometryCollection","geometries":[
                          {"type":"Point","coordinates":[-2,49,900]},
                          {"type":"MultiPolygon","coordinates":[[[[3,43],[5,44],[3,43]]]]}
                        ]}}
                      ]
                    }"""
                )
            )
        )
    }

    @Test
    fun `all coordinate nesting levels produce the same envelope`() {
        listOf(
            "MultiPoint" to "[[-2,43],[5,49]]",
            "LineString" to "[[-2,43],[5,49]]",
            "MultiLineString" to "[[[-2,43],[5,49]]]",
            "Polygon" to "[[[-2,43],[5,49],[-2,43]]]",
            "MultiPolygon" to "[[[[-2,43],[5,49],[-2,43]]]]"
        ).forEach { (type, value) ->
            assertEquals(
                type,
                LatLngBounds.from(
                    49.0,
                    5.0,
                    43.0,
                    -2.0
                ),
                LocalLayerBoundsReader.read(
                    MapLayer.GeoJson(
                        LayerSettings(
                            label = "local",
                            source = listOf("local.geojson")
                        ),
                        """{"type":"$type","coordinates":$value}"""
                    )
                )
            )
        }
    }

    @Test
    fun `empty null invalid and malformed geometries have no extent`() {
        listOf(
            """{"type":"FeatureCollection","features":[]}""",
            """{"type":"GeometryCollection","geometries":[]}""",
            """{"type":"Feature","geometry":null}""",
            """{"type":"Point","coordinates":[]}""",
            """{"type":"Point","coordinates":[181,45]}""",
            """{"type":"Point","coordinates":[5,91]}""",
            """{"type":"Point","coordinates":["5",45]}""",
            """{"type":"Point","coordinates":[5]}""",
            "not JSON"
        ).forEach {
            assertNull(
                it,
                LocalLayerBoundsReader.read(
                    MapLayer.GeoJson(
                        LayerSettings(
                            label = "local",
                            source = listOf("local.geojson")
                        ),
                        it
                    )
                )
            )
        }
    }

    @Test
    fun `point and antimeridian GeoJSON preserve their coordinate envelope`() {
        assertEquals(
            LatLngBounds.from(
                45.0,
                5.0,
                45.0,
                5.0
            ),
            LocalLayerBoundsReader.read(
                MapLayer.GeoJson(
                    LayerSettings(
                        label = "local",
                        source = listOf("local.geojson")
                    ),
                    """{"type":"Point","coordinates":[5,45]}"""
                )
            )
        )
        assertEquals(
            LatLngBounds.from(
                10.0,
                179.0,
                -10.0,
                -179.0
            ),
            LocalLayerBoundsReader.read(
                MapLayer.GeoJson(
                    LayerSettings(
                        label = "local",
                        source = listOf("local.geojson")
                    ),
                    """{"type":"MultiPoint","coordinates":[[179,10],[-179,-10]]}"""
                )
            )
        )
    }



    @Test
    fun `MBTiles bounds are read in west south east north order without modifying the file`() {
        val layer = mbTiles("-2,43,5,49")
        val before = layer.file.readBytes()
        assertEquals(
            LatLngBounds.from(
                49.0,
                5.0,
                43.0,
                -2.0
            ),
            LocalLayerBoundsReader.read(layer)
        )
        org.junit.Assert.assertArrayEquals(
            before,
            layer.file.readBytes()
        )
    }

    @Test
    fun `MBTiles antimeridian bounds are unwrapped for MapLibre`() {
        assertEquals(
            LatLngBounds.from(
                10.0,
                190.0,
                -10.0,
                170.0
            ),
            LocalLayerBoundsReader.read(mbTiles("170,-10,-170,10"))
        )
    }

    @Test
    fun `missing invalid and non finite MBTiles metadata has no extent`() {
        listOf(
            null,
            "",
            "1,2,3",
            "1,50,2,40",
            "181,0,182,1",
            "NaN,0,1,1",
            "0,0,Infinity,1"
        ).forEach { assertNull(LocalLayerBoundsReader.read(mbTiles(it))) }
        assertNull(
            LocalLayerBoundsReader.read(
                MapLayer.LocalTiles(
                    LayerSettings(
                        label = "local",
                        source = listOf("invalid.mbtiles")
                    ),
                    temporaryFolder.newFile("invalid.mbtiles")
                )
            )
        )
    }

    @Test
    fun `PMTiles v3 signed little endian E7 positions are decoded exactly`() {
        assertEquals(
            LatLngBounds.from(
                49.0,
                5.0,
                43.0,
                -2.0
            ),
            LocalLayerBoundsReader.read(pmTiles(header()))
        )
        val crossing = ByteBuffer.wrap(header())
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                putInt(
                    102,
                    1_700_000_000
                ); putInt(
                110,
                -1_700_000_000
            )
            }
        assertEquals(
            LatLngBounds.from(
                49.0,
                190.0,
                43.0,
                170.0
            ),
            LocalLayerBoundsReader.read(pmTiles(crossing.array()))
        )
    }

    @Test
    fun `PMTiles truncated unsupported and invalid headers have no extent`() {
        val invalidLatitude = ByteBuffer.wrap(header())
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                putInt(
                    114,
                    910_000_000
                )
            }
            .array()
        listOf(
            header().copyOf(126),
            header().apply { this[0] = 0 },
            header().apply { this[7] = 2 },
            invalidLatitude
        ).forEach {
            assertNull(LocalLayerBoundsReader.read(pmTiles(it)))
        }
    }

    private fun mbTiles(bounds: String?): MapLayer.LocalTiles {
        val file = temporaryFolder.newFile("layer-${System.nanoTime()}.mbtiles")
        SQLiteDatabase.openOrCreateDatabase(
            file,
            null
        )
            .use { database ->
                database.execSQL("CREATE TABLE metadata (name TEXT, value TEXT)")
                if (bounds != null) {
                    database.execSQL(
                        "INSERT INTO metadata VALUES ('bounds', ?)",
                        arrayOf(bounds)
                    )
                }
            }

        return MapLayer.LocalTiles(
            LayerSettings(
                label = "local",
                source = listOf(file.name)
            ),
            file
        )
    }

    private fun pmTiles(header: ByteArray): MapLayer.LocalTiles {
        val file = temporaryFolder.newFile("layer-${System.nanoTime()}.pmtiles")
        file.writeBytes(header)
        return MapLayer.LocalTiles(
            LayerSettings(
                label = "local",
                source = listOf(file.name)
            ),
            file
        )
    }

    private fun header(): ByteArray = ByteBuffer.allocate(127)
        .order(ByteOrder.LITTLE_ENDIAN)
        .apply {
            put("PMTiles".toByteArray(Charsets.US_ASCII))
            put(3.toByte())
            putInt(
                102,
                -20_000_000
            )
            putInt(
                106,
                430_000_000
            )
            putInt(
                110,
                50_000_000
            )
            putInt(
                114,
                490_000_000
            )
        }
        .array()
}
