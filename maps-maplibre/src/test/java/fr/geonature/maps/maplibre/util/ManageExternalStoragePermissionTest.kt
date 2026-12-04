package fr.geonature.maps.maplibre.util

import android.Manifest
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Environment
import android.provider.Settings
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultCallback
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Unit tests about [ManageExternalStoragePermission].
 *
 * @author S. Grimault
 */
@RunWith(RobolectricTestRunner::class)
class ManageExternalStoragePermissionTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val registry = RecordingRegistry()
    private var granted = 0
    private var denied = 0
    private lateinit var permission: ManageExternalStoragePermission

    @Before
    fun setUp() {
        permission = ManageExternalStoragePermission(
            caller = RecordingCaller(registry),
            context = { context },
            onGranted = { granted++ },
            onDenied = { denied++ })
    }

    @After
    fun tearDown() {
        unmockkStatic(Environment::class)
    }

    @Test
    @Config(sdk = [29])
    fun `already granted read permission opens picker`() {
        shadowOf(context).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)

        permission.request()

        assertEquals(1, granted)
        assertNull(registry.input)
    }

    @Test
    @Config(sdk = [29])
    fun `should read permission result controls picker`() {
        shadowOf(context).denyPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)

        permission.request()
        assertEquals(Manifest.permission.READ_EXTERNAL_STORAGE, registry.input)
        registry.respond(false)
        assertEquals(0, granted)
        assertEquals(1, denied)

        permission.request()
        registry.respond(true)
        assertEquals(1, granted)
    }

    @Test
    @Config(sdk = [30, 33])
    fun `all files access result is checked before opening picker`() {
        mockkStatic(Environment::class)
        every { Environment.isExternalStorageManager() } returns false

        permission.request()
        val intent = registry.input as Intent
        assertEquals(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, intent.action)
        assertEquals("package:${context.packageName}", intent.data.toString())
        registry.respond(ActivityResult(0, null))
        assertEquals(0, granted)
        assertEquals(1, denied)

        permission.request()
        every { Environment.isExternalStorageManager() } returns true
        registry.respond(ActivityResult(0, null))
        assertEquals(1, granted)

        registry.input = null
        permission.request()
        assertEquals(2, granted)
        assertNull(registry.input)
    }

    @Test
    @Config(sdk = [30])
    fun `falls back to general settings when app settings are unavailable`() {
        mockkStatic(Environment::class)
        every { Environment.isExternalStorageManager() } returns false
        registry.unavailableActions = setOf(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)

        permission.request()

        assertEquals(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION, (registry.input as Intent).action)
        assertEquals(0, granted)
    }

    @Test
    @Config(sdk = [30])
    fun `unavailable settings report denial`() {
        mockkStatic(Environment::class)
        every { Environment.isExternalStorageManager() } returns false
        registry.unavailableActions = setOf(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION
        )

        permission.request()

        assertEquals(0, granted)
        assertEquals(1, denied)
    }

    private class RecordingCaller(private val registry: ActivityResultRegistry) : ActivityResultCaller {
        private var nextKey = 0

        override fun <I, O> registerForActivityResult(
            contract: ActivityResultContract<I, O>,
            callback: ActivityResultCallback<O>
        ): ActivityResultLauncher<I> = registry.register("${nextKey++}", contract, callback)

        override fun <I, O> registerForActivityResult(
            contract: ActivityResultContract<I, O>,
            registry: ActivityResultRegistry,
            callback: ActivityResultCallback<O>
        ): ActivityResultLauncher<I> = registry.register("${nextKey++}", contract, callback)
    }

    private class RecordingRegistry : ActivityResultRegistry() {
        var input: Any? = null
        var unavailableActions = emptySet<String>()
        private var requestCode: Int? = null

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?
        ) {
            if (input is Intent && input.action in unavailableActions) throw ActivityNotFoundException()
            this.requestCode = requestCode
            this.input = input
        }

        fun <O> respond(result: O) {
            dispatchResult(checkNotNull(requestCode), result)
        }
    }
}
