package fr.geonature.maps.maplibre.layer.data

import android.database.sqlite.SQLiteDatabase
import fr.geonature.maps.maplibre.layer.domain.MapLayer
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.geometry.LatLngBounds
import org.tinylog.kotlin.Logger
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Reads local layer extents without reading tile payloads. Must run off the main thread.
 *
 * @author S. Grimault
 */
internal object LocalLayerBoundsReader {

    fun read(layer: MapLayer): LatLngBounds? {
        return runCatching {
            val bounds = when (layer) {
                is MapLayer.GeoJson -> geoJsonBounds(layer.geoJson)
                is MapLayer.LocalTiles -> when (layer.file.extension.lowercase()) {
                    "mbtiles" -> mbTilesBounds(layer.file)
                    "pmtiles" -> pmTilesBounds(layer.file)
                    else -> null
                }

                is MapLayer.OnlineTiles -> null
            }

            if (bounds == null) {
                Logger.warn { "no usable extent for local layer '${layer.settings.label}'; keeping camera unchanged" }
            }

            bounds
        }.getOrElse { error ->
            Logger.warn(error) { "cannot read extent of '${layer.settings.label}', keeping camera unchanged" }
            null
        }
    }

    private fun mbTilesBounds(file: File): LatLngBounds? {
        return SQLiteDatabase.openDatabase(
            file.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
            .use { database ->
                database.rawQuery(
                    "SELECT value FROM metadata WHERE name = ?",
                    arrayOf("bounds")
                )
                    .use { cursor ->
                        if (!cursor.moveToFirst() || cursor.isNull(0)) return null
                        val values = cursor.getString(0)
                            .split(",")
                            .map {
                                it.trim()
                                    .toDouble()
                            }
                        require(values.size == 4) { "MBTiles bounds must contain west,south,east,north" }
                        bounds(
                            values[0],
                            values[1],
                            values[2],
                            values[3]
                        )
                    }
            }
    }

    private fun pmTilesBounds(file: File): LatLngBounds {
        // PMTiles v3: 127-byte header, signed little-endian E7 positions at offset 102
        val header = ByteArray(127)
        file.inputStream()
            .use { input ->
                var offset = 0
                while (offset < header.size) {
                    val count = input.read(
                        header,
                        offset,
                        header.size - offset
                    )
                    require(count > 0) { "truncated PMTiles header" }
                    offset += count
                }
            }

        require(
            String(
                header,
                0,
                7,
                Charsets.US_ASCII
            ) == "PMTiles"
        ) { "invalid PMTiles signature" }
        require(header[7].toInt() == 3) { "unsupported PMTiles version" }

        val buffer = ByteBuffer.wrap(header)
            .order(ByteOrder.LITTLE_ENDIAN)

        return bounds(
            buffer.getInt(102) / 10_000_000.0,
            buffer.getInt(106) / 10_000_000.0,
            buffer.getInt(110) / 10_000_000.0,
            buffer.getInt(114) / 10_000_000.0
        )
    }

    private fun bounds(
        west: Double,
        south: Double,
        east: Double,
        north: Double
    ): LatLngBounds {
        require(west.isFinite() && east.isFinite() && west in -180.0..180.0 && east in -180.0..180.0) {
            "invalid extent longitude"
        }
        require(south.isFinite() && north.isFinite() && south in -90.0..90.0 && north in south..90.0) {
            "invalid extent latitude"
        }

        // MapLibre requires unwrapped, ordered longitudes for an extent crossing the antimeridian
        return LatLngBounds.from(
            north,
            if (east < west) east + 360.0 else east,
            south,
            west
        )
    }

    private fun geoJsonBounds(json: String): LatLngBounds? {
        var west = Double.POSITIVE_INFINITY
        var south = Double.POSITIVE_INFINITY
        var east = Double.NEGATIVE_INFINITY
        var north = Double.NEGATIVE_INFINITY

        fun coordinates(
            array: JSONArray,
            depth: Int
        ) {
            if (depth > 0) {
                for (index in 0 until array.length()) coordinates(
                    array.getJSONArray(index),
                    depth - 1
                )
                return
            }

            if (array.length() == 0) return

            require(array.length() >= 2) { "a GeoJSON position must contain longitude and latitude" }

            val longitude = (array.get(0) as? Number)?.toDouble()
                ?: throw IllegalArgumentException("invalid GeoJSON longitude")
            val latitude = (array.get(1) as? Number)?.toDouble()
                ?: throw IllegalArgumentException("invalid GeoJSON latitude")

            require(
                longitude.isFinite() && longitude in -180.0..180.0 && latitude.isFinite() && latitude in -90.0..90.0
            ) { "invalid GeoJSON position" }

            west = minOf(
                west,
                longitude
            )
            south = minOf(
                south,
                latitude
            )
            east = maxOf(
                east,
                longitude
            )
            north = maxOf(
                north,
                latitude
            )
        }

        fun geometry(value: JSONObject) {
            when (val type = value.getString("type")) {
                "FeatureCollection", "GeometryCollection" -> {
                    val children =
                        value.getJSONArray(if (type == "FeatureCollection") "features" else "geometries")
                    for (index in 0 until children.length()) geometry(children.getJSONObject(index))
                }

                "Feature" -> if (!value.isNull("geometry")) geometry(value.getJSONObject("geometry"))
                else -> {
                    val depth = when (type) {
                        "Point" -> 0
                        "MultiPoint", "LineString" -> 1
                        "MultiLineString", "Polygon" -> 2
                        "MultiPolygon" -> 3
                        else -> throw IllegalArgumentException("unsupported GeoJSON geometry '$type'")
                    }
                    coordinates(
                        value.getJSONArray("coordinates"),
                        depth
                    )
                }
            }
        }

        geometry(JSONObject(json))

        return if (west.isFinite()) bounds(
            west,
            south,
            east,
            north
        ) else null
    }
}
