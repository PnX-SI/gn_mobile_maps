package fr.geonature.maps.maplibre.util

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import org.tinylog.kotlin.Logger
import androidx.core.net.toUri

/**
 * Handles storage permission requests for local map layers.
 *
 * Requests the legacy external storage read permission on Android versions below
 * [Build.VERSION_CODES.R], and the "all files access" permission on Android 11
 * and later.
 *
 * @param caller Provides activity result launchers for permission requests.
 * @param context Supplies the [Context] used for package and permission checks.
 * @param onGranted Invoked when the required storage access is granted.
 * @param onDenied Invoked when the required storage access is denied or unavailable.
 *
 * @author S. Grimault
 */
internal class ManageExternalStoragePermission(
    caller: ActivityResultCaller,
    private val context: () -> Context,
    private val onGranted: () -> Unit,
    private val onDenied: () -> Unit
) {
    private val readPermission = caller.registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onGranted() else onDenied()
    }

    private val managePermission = caller.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            onGranted()
        } else {
            onDenied()
        }
    }

    fun request() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                onGranted()
            } else {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    "package:${context().packageName}".toUri()
                )
                try {
                    managePermission.launch(intent)
                } catch (error: ActivityNotFoundException) {
                    Logger.warn(error) { "app-specific all files access settings unavailable" }
                    try {
                        managePermission.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    } catch (fallbackError: ActivityNotFoundException) {
                        Logger.error(fallbackError) { "all files access settings unavailable" }
                        onDenied()
                    }
                }
            }
        } else if (ContextCompat.checkSelfPermission(
                context(),
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            onGranted()
        } else {
            readPermission.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
}
