package fr.geonature.maps.maplibre.ui.widget

import android.content.Context
import android.graphics.drawable.RotateDrawable
import android.util.AttributeSet
import androidx.core.content.ContextCompat
import com.google.android.material.floatingactionbutton.FloatingActionButton
import fr.geonature.maps.maplibre.R
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.maps.MapLibreMap
import kotlin.math.absoluteValue
import androidx.core.view.isVisible

/**
 * Shows the map compass as floating action button, replacing the native MapLibre compass.
 *
 * The compass needle follows the map rotation (the red part pointing to the north). The button is
 * hidden while the map is oriented to the north and fades in as soon as the map is rotated.
 * A click rotates the map back to the north then fades the button out.
 *
 * @author S. Grimault
 */
class RotateCompassButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FloatingActionButton(
    context,
    attrs
) {

    private var map: MapLibreMap? = null
    private var resettingBearing = false

    private val needleDrawable = RotateDrawable().apply {
        drawable = ContextCompat.getDrawable(
            context,
            R.drawable.ic_ml_compass
        )
        fromDegrees = 0f
        toDegrees = 360f
        pivotX = 0.5f
        pivotY = 0.5f
        isPivotXRelative = true
        isPivotYRelative = true
    }

    private val cameraMoveListener =
        MapLibreMap.OnCameraMoveListener { map?.also { onBearingChanged(it.cameraPosition.bearing) } }
    private val cameraIdleListener = MapLibreMap.OnCameraIdleListener {
        map?.also { onCameraIdle(it.cameraPosition.bearing) }
    }

    /**
     * Whether this compass is enabled (e.g. from user preferences). If not, it stays hidden.
     */
    var isCompassEnabled: Boolean = true
        set(value) {
            field = value
            updateVisibility(
                map?.cameraPosition?.bearing ?: 0.0,
                animate = false
            )
        }

    /**
     * The current rotation (in degrees) applied to the compass needle.
     */
    internal var needleRotation: Float = 0f
        private set

    init {
        contentDescription = context.getString(R.string.button_compass_hint)
        setImageDrawable(needleDrawable)
        imageTintList = null
        alpha = 0f
        visibility = GONE

        setOnClickListener { resetBearing() }
    }

    /**
     * Binds this button to the given map.
     */
    fun setMap(map: MapLibreMap) {
        unbind()

        this.map = map
        map.addOnCameraMoveListener(cameraMoveListener)
        map.addOnCameraIdleListener(cameraIdleListener)

        onBearingChanged(map.cameraPosition.bearing)
        updateVisibility(
            map.cameraPosition.bearing,
            animate = false
        )
    }

    fun onDestroy() {
        unbind()
    }

    override fun onDetachedFromWindow() {
        unbind()

        super.onDetachedFromWindow()
    }

    internal fun onBearingChanged(bearing: Double) {
        needleRotation = -normalizeBearing(bearing).toFloat()
        needleDrawable.level = (((needleRotation % 360f + 360f) % 360f) / 360f * MAX_LEVEL).toInt()
        invalidate()

        // the user rotates the map: show the compass
        if (!resettingBearing && !isNorth(bearing)) updateVisibility(bearing)
    }

    internal fun onCameraIdle(bearing: Double) {
        if (resettingBearing) return

        updateVisibility(bearing)
    }

    private fun resetBearing() {
        val map = map ?: return

        if (isNorth(map.cameraPosition.bearing)) {
            updateVisibility(0.0)

            return
        }

        resettingBearing = true
        map.animateCamera(
            CameraUpdateFactory.bearingTo(0.0),
            ROTATION_DURATION,
            object : MapLibreMap.CancelableCallback {
                override fun onCancel() {
                    onResetBearingDone()
                }

                override fun onFinish() {
                    onResetBearingDone()
                }
            })
    }

    private fun onResetBearingDone() {
        resettingBearing = false
        updateVisibility(map?.cameraPosition?.bearing ?: 0.0)
    }

    private fun updateVisibility(
        bearing: Double,
        animate: Boolean = true
    ) {
        val show = isCompassEnabled && !isNorth(bearing)

        animate().cancel()

        if (show) {
            if (isVisible && alpha == 1f) return

            visibility = VISIBLE

            if (animate) {
                animate().alpha(1f)
                    .setDuration(FADE_DURATION)
                    .start()
            } else alpha = 1f

            return
        }

        if (!isVisible) return

        if (animate) {
            animate().alpha(0f)
                .setDuration(FADE_DURATION)
                .withEndAction { visibility = GONE }
                .start()
        } else {
            alpha = 0f
            visibility = GONE
        }
    }

    private fun unbind() {
        map?.also {
            it.removeOnCameraMoveListener(cameraMoveListener)
            it.removeOnCameraIdleListener(cameraIdleListener)
        }
        map = null
        resettingBearing = false
    }

    companion object {
        private const val MAX_LEVEL = 10000
        private const val ROTATION_DURATION = 500
        private const val FADE_DURATION = 250L
        private const val NORTH_THRESHOLD = 0.5

        /**
         * Normalizes the given bearing (in degrees) in the range `]-180, 180]`.
         */
        internal fun normalizeBearing(bearing: Double): Double {
            val normalized = ((bearing % 360.0) + 360.0) % 360.0

            return if (normalized > 180.0) normalized - 360.0 else normalized
        }

        /**
         * Whether the given bearing (in degrees) is considered as oriented to the north.
         */
        internal fun isNorth(bearing: Double): Boolean =
            normalizeBearing(bearing).absoluteValue < NORTH_THRESHOLD
    }
}
