package fr.geonature.maps.maplibre.layer.data

import java.io.File

/**
 * Helper object to read the header of a PMTiles v3 file.
 *
 * @author S. Grimault
 */
internal object PmTilesHeader {

    /**
     * Fetch header of a given PMTiles v3 file.
     */
    fun read(file: File): ByteArray {
        val header = ByteArray(127)
        file.inputStream().use { input ->
            var offset = 0
            while (offset < header.size) {
                val count = input.read(header, offset, header.size - offset)
                require(count > 0) { "truncated PMTiles header" }
                offset += count
            }
        }

        require(String(header, 0, 7, Charsets.US_ASCII) == "PMTiles") { "invalid PMTiles signature" }
        require(header[7].toInt() == 3) { "unsupported PMTiles version" }

        return header
    }
}
