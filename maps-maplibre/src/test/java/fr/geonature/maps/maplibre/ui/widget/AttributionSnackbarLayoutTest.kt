package fr.geonature.maps.maplibre.ui.widget

import android.app.Activity
import android.content.Context
import android.os.Looper
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import androidx.coordinatorlayout.widget.CoordinatorLayout
import com.google.android.material.snackbar.Snackbar
import fr.geonature.maps.maplibre.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit

/**
 * Tests that the attribution snackbar moves the location button out of its way and restores it
 * after the snackbar is dismissed.
 */
@RunWith(RobolectricTestRunner::class)
class AttributionSnackbarLayoutTest {

    @Test
    fun `location button avoids attribution snackbar and returns after dismissal`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_Light)
        val inflater = LayoutInflater.from(activity).cloneInContext(activity)
        inflater.factory2 = object : LayoutInflater.Factory2 {
            override fun onCreateView(
                parent: View?,
                name: String,
                context: Context,
                attrs: AttributeSet
            ): View? = if (name == "org.maplibre.android.maps.MapView") View(context, attrs) else null

            override fun onCreateView(name: String, context: Context, attrs: AttributeSet): View? =
                onCreateView(null, name, context, attrs)
        }
        val root = inflater.inflate(R.layout.fragment_map_libre, null) as CoordinatorLayout
        activity.setContentView(root)
        val attribution = root.findViewById<AttributionButton>(R.id.attribution_button)
        val location = root.findViewById<MyLocationButton>(R.id.fab_location)

        fun layout() {
            val width = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
            val height = View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY)
            root.measure(width, height)
            root.layout(0, 0, 400, 800)
            root.viewTreeObserver.dispatchOnPreDraw()
        }

        layout()
        val originalBottom = location.bottom
        attribution.attribution = "Attribution ".repeat(20)
        attribution.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        layout()
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
        layout()

        val snackbar = (0 until root.childCount)
            .map(root::getChildAt)
            .firstOrNull { it is Snackbar.SnackbarLayout }
        assertNotNull(snackbar)
        assertTrue(location.bottom <= snackbar!!.top)
        assertTrue(location.bottom < originalBottom)

        val action = snackbar.findViewById<View>(com.google.android.material.R.id.snackbar_action)
        action.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
        layout()
        assertEquals(originalBottom, location.bottom)
        assertEquals(-1, root.indexOfChild(snackbar))
    }
}
