package fr.geonature.maps.maplibre.layer.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toFile
import androidx.core.net.toUri
import fr.geonature.maps.maplibre.R
import fr.geonature.maps.maplibre.layer.LocalLayerResolver
import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.maplibre.layer.error.LayerException
import fr.geonature.maps.settings.LayerSettings
import fr.geonature.maps.settings.LayerType
import fr.geonature.mountpoint.util.FileUtils.getExternalStorageDirectory
import fr.geonature.mountpoint.util.MountPointUtils.getInternalStorage
import fr.geonature.mountpoint.util.find
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tinylog.kotlin.Logger
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Resolves local layers from [LayerSettings] or from a document URI.
 *
 * @author S. Grimault
 */
class LayerLocalDataSourceImpl(
    private val context: Context,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) : ILayerLocalDataSource {

    override suspend fun resolvesLocalLayerFromLayerSettings(
        layerSettings: LayerSettings,
        basePath: String?
    ): List<Uri> {
        if (layerSettings.isOnline()) throw LayerException.InvalidFileLayerException(layerSettings)

        return when (layerSettings.getType()) {
            LayerType.TILES, LayerType.VECTOR -> withContext(dispatcher) {
                val files = LocalLayerResolver(
                    context,
                    basePath
                ).resolve(layerSettings)
                if (files.isEmpty()) throw LayerException.NotFoundException(layerSettings)
                validatePmTiles(files, layerSettings)
                files.map { it.toUri() }
            }

            else -> throw LayerException.NotSupportedException(layerSettings)
        }
    }

    override suspend fun buildLocalLayerFromUri(uri: Uri): LayerState {
        val defaultLayerSettings = LayerSettings(
            label = labelFrom(uri.lastPathSegment?.substringAfterLast("/")),
            source = listOf(uri.toString()),
        )

        val files = when (uri.scheme) {
            "file" -> listOfNotNull(runCatching { uri.toFile() }.getOrNull()?.takeIf { it.isFile && it.canRead() })
            "content" -> withContext(dispatcher) { resolveContentFiles(uri) }
            else -> return LayerState.Error(LayerException.InvalidFileLayerException(defaultLayerSettings))
        }

        val file = files.firstOrNull()
            ?: return LayerState.Error(LayerException.NotFoundException(defaultLayerSettings))

        val layerSettings = LayerSettings.Builder.newInstance()
            .label(labelFrom(file.name))
            .sources(listOf(file.toUri().toString()))
            .build()

        if (layerSettings.getType() == LayerType.NOT_IMPLEMENTED) {
            return LayerState.Error(LayerException.NotSupportedException(defaultLayerSettings))
        }

        withContext(dispatcher) {
            runCatching { validatePmTiles(files, layerSettings) }
        }.onFailure { error ->
            if (error is LayerException) return LayerState.Error(error)
            return LayerState.Error(LayerException.NotSupportedException(layerSettings))
        }

        Logger.info { "resolve local layer '${layerSettings.label}' from URI '$uri' as file '$file'" }

        return LayerState.Layer(
            settings = layerSettings,
            source = listOf(file.toUri())
        )
    }

    private fun validatePmTiles(files: List<File>, layerSettings: LayerSettings) {
        files.filter { it.extension.equals("pmtiles", ignoreCase = true) }.forEach { file ->
            runCatching { PmTilesHeader.read(file) }.onFailure { error ->
                when (error) {
                    is IllegalArgumentException -> {
                        Logger.warn(error) { "unsupported PMTiles file '$file'" }
                        throw LayerException.NotSupportedException(layerSettings)
                    }
                    is IOException -> throw LayerException.IOException(layerSettings, error)
                    else -> throw LayerException.NotSupportedException(layerSettings)
                }
            }
        }
    }

    private fun resolveContentFiles(uri: Uri): List<File> {
        val externalRootPath = getExternalStorageDirectory(context)
        val internalRootPath = getInternalStorage(context).mountPath
        val lastPathSegment = uri.lastPathSegment ?: return emptyList()

        val relativePath = if (lastPathSegment.startsWith("msf:")) {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
                }
        } else lastPathSegment.substringAfterLast(":")

        if (relativePath.isNullOrBlank()) return emptyList()

        val roots = listOf(
            if (lastPathSegment.startsWith(externalRootPath.name)) externalRootPath else internalRootPath,
            externalRootPath,
            internalRootPath
        ).distinctBy { it.absolutePath }

        return roots.firstNotNullOfOrNull { root ->
            (listOfNotNull(File(root, relativePath)) + listOfNotNull(root.find(relativePath)))
                .firstOrNull { it.isFile && it.canRead() }
        }
            ?.let { listOf(it) }
            ?: emptyList()
    }

    private fun labelFrom(name: String?): String {
        return name?.substringBeforeLast(".")
            ?.replace(
                "_",
                " "
            )
            ?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
            ?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.layer_label_undefined)
    }
}
