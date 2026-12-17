package fr.geonature.maps.sample.ui.home

import android.app.Application
import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import fr.geonature.maps.sample.R
import fr.geonature.maps.settings.MapSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Unit tests about [MenuItemRecyclerViewAdapter].
 *
 * @author S. Grimault
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MenuItemRecyclerViewAdapterTest {

    private val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.AppTheme)
    private val parent = FrameLayout(context)
    private val clickedItems = mutableListOf<MenuItem>()
    private val adapter = MenuItemRecyclerViewAdapter(
        context,
        object : MenuItemRecyclerViewAdapter.OnMenuItemRecyclerViewAdapterListener {
            override fun onClick(menuItem: MenuItem) {
                clickedItems.add(menuItem)
            }
        }
    )

    private fun bind(position: Int): RecyclerView.ViewHolder {
        val holder = adapter.onCreateViewHolder(parent, adapter.getItemViewType(position))
        adapter.onBindViewHolder(holder, position)
        return holder
    }

    private fun labels(): List<String> = (0 until adapter.itemCount).map { position ->
        bind(position).itemView.findViewById<TextView>(android.R.id.text1).text.toString()
    }

    @Test
    fun `sections are alphabetical and retain item order and click behavior`() {
        val osmFirst = MenuItem("OSM first")
        val libreFirst = MenuItem("Libre first", engine = MenuItem.MapEngine.MAPLIBRE)
        val osmSecond = MenuItem("OSM second")
        val libreSecond = MenuItem("Libre second", engine = MenuItem.MapEngine.MAPLIBRE)

        adapter.setItems(listOf(osmFirst, libreFirst, osmSecond, libreSecond))

        assertEquals(
            listOf("MapLibre", "Libre first", "Libre second", "osmdroid", "OSM first", "OSM second"),
            labels()
        )
        assertFalse(bind(0).itemView.performClick())
        assertFalse(bind(3).itemView.performClick())
        assertTrue(clickedItems.isEmpty())
        assertTrue(bind(2).itemView.performClick())
        assertTrue(bind(4).itemView.performClick())
        assertSame(libreSecond, clickedItems[0])
        assertSame(osmFirst, clickedItems[1])
    }

    @Test
    fun `updates add remove and reorder sections and preserve correct clicks`() {
        var notifiedCount = 0
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                notifiedCount += itemCount
            }

            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
                notifiedCount -= itemCount
            }

            override fun onChanged() {
                throw AssertionError("Expected granular updates")
            }
        })
        fun update(items: List<MenuItem>, expected: List<String>) {
            adapter.setItems(items)
            assertEquals(expected, labels())
            assertEquals(adapter.itemCount, notifiedCount)
        }

        val first = MenuItem("first")
        val second = MenuItem("second")
        val libre = MenuItem("first", engine = MenuItem.MapEngine.MAPLIBRE)
        update(emptyList(), emptyList())
        update(listOf(first, second), listOf("osmdroid", "first", "second"))
        update(listOf(second, libre, first), listOf("MapLibre", "first", "osmdroid", "second", "first"))
        update(listOf(libre), listOf("MapLibre", "first"))
        val moved = libre.copy(engine = MenuItem.MapEngine.OSMDROID)
        update(listOf(moved), listOf("osmdroid", "first"))
        bind(1).itemView.performClick()
        assertSame(moved, clickedItems.single())
        update(emptyList(), emptyList())
    }

    @Test
    fun `duplicate labels and content changes bind the current item`() {
        val first = MenuItem("same")
        val second = MenuItem("same", MapSettings.Builder().zoom(8.0).build())
        val changed = second.copy(mapSettings = MapSettings.Builder().zoom(9.0).build())
        adapter.setItems(listOf(first, second))
        val changedPositions = mutableListOf<Int>()
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onItemRangeChanged(positionStart: Int, itemCount: Int) {
                changedPositions.addAll(positionStart until positionStart + itemCount)
            }
        })
        adapter.setItems(listOf(first, changed))

        assertEquals(listOf("osmdroid", "same", "same"), labels())
        assertEquals(listOf(2), changedPositions)
        bind(2).itemView.performClick()
        assertSame(changed, clickedItems.single())
    }
}
