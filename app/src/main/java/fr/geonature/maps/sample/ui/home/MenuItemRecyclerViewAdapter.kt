package fr.geonature.maps.sample.ui.home

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import fr.geonature.maps.sample.R

/**
 * [RecyclerView.Adapter] that can display a menu entry.
 *
 * @author S. Grimault
 */
class MenuItemRecyclerViewAdapter(
    private val context: Context,
    private val listener: OnMenuItemRecyclerViewAdapterListener
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private sealed class Row {
        data class Header(val engine: MenuItem.MapEngine) : Row()
        data class Item(val menuItem: MenuItem, val occurrence: Int) : Row()
    }

    private val rows = mutableListOf<Row>()

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.Header -> R.layout.list_item_header
        is Row.Item -> R.layout.list_item_1
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            R.layout.list_item_header -> HeaderViewHolder(parent)
            R.layout.list_item_1 -> MenuItemViewHolder(parent)
            else -> throw IllegalArgumentException("Unknown view type: $viewType")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Header -> (holder as HeaderViewHolder).bind(row.engine)
            is Row.Item -> (holder as MenuItemViewHolder).bind(row.menuItem)
        }
    }

    override fun getItemCount(): Int = rows.size

    /**
     * Sets new menu items.
     */
    fun setItems(newItems: List<MenuItem>) {
        val groupedItems = newItems.groupBy { it.engine }
        val newRows = mutableListOf<Row>()
        groupedItems.keys.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { engineLabel(it) })
            .forEach { engine ->
                newRows.add(Row.Header(engine))
                val occurrences = mutableMapOf<String, Int>()
                groupedItems.getValue(engine).forEach { item ->
                    val occurrence = occurrences[item.label] ?: 0
                    occurrences[item.label] = occurrence + 1
                    newRows.add(Row.Item(item, occurrence))
                }
            }

        val diffResult = DiffUtil.calculateDiff(
            object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = rows.size

                override fun getNewListSize(): Int = newRows.size

                override fun areItemsTheSame(
                    oldItemPosition: Int,
                    newItemPosition: Int
                ): Boolean {
                    val old = rows[oldItemPosition]
                    val new = newRows[newItemPosition]
                    return when {
                        old is Row.Header && new is Row.Header -> old.engine == new.engine
                        old is Row.Item && new is Row.Item ->
                            old.menuItem.engine == new.menuItem.engine &&
                                old.menuItem.label == new.menuItem.label &&
                                old.occurrence == new.occurrence
                        else -> false
                    }
                }

                override fun areContentsTheSame(
                    oldItemPosition: Int,
                    newItemPosition: Int
                ): Boolean {
                    return rows[oldItemPosition] == newRows[newItemPosition]
                }
            }
        )

        rows.clear()
        rows.addAll(newRows)

        diffResult.dispatchUpdatesTo(this)
    }

    private fun engineLabel(engine: MenuItem.MapEngine): String = context.getString(
        when (engine) {
            MenuItem.MapEngine.OSMDROID -> R.string.home_menu_engine_osmdroid
            MenuItem.MapEngine.MAPLIBRE -> R.string.home_menu_engine_maplibre
        }
    )

    inner class HeaderViewHolder(parent: ViewGroup) : RecyclerView.ViewHolder(
        LayoutInflater.from(parent.context)
            .inflate(R.layout.list_item_header, parent, false)
    ) {
        private val text1: TextView = itemView.findViewById(android.R.id.text1)

        fun bind(engine: MenuItem.MapEngine) {
            text1.text = engineLabel(engine)
        }
    }

    inner class MenuItemViewHolder(parent: ViewGroup) : RecyclerView.ViewHolder(
        LayoutInflater.from(parent.context)
            .inflate(
                R.layout.list_item_1,
                parent,
                false
            )
    ) {
        private val text1: TextView = itemView.findViewById(android.R.id.text1)

        fun bind(menuItem: MenuItem) {
            text1.text = menuItem.label
            itemView.setOnClickListener { listener.onClick(menuItem) }
        }
    }

    /**
     * Callback used by [MenuItemRecyclerViewAdapter].
     */
    interface OnMenuItemRecyclerViewAdapterListener {

        /**
         * Called when an item has been clicked.
         *
         * @param menuItem the selected item
         */
        fun onClick(menuItem: MenuItem)
    }
}