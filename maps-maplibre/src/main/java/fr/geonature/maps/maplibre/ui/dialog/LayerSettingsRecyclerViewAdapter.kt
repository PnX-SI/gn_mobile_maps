package fr.geonature.maps.maplibre.ui.dialog

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import fr.geonature.maps.maplibre.R
import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.settings.LayerSettings
import fr.geonature.maps.settings.LayerType

/**
 * Default [RecyclerView.Adapter] for [LayerState].
 *
 * @author S. Grimault
 */
class LayerSettingsRecyclerViewAdapter(private val listener: OnLayerRecyclerViewAdapterListener) :
    RecyclerView.Adapter<LayerSettingsRecyclerViewAdapter.AbstractViewHolder>() {

    private val items = mutableListOf<Pair<LayerState, ViewType>>()

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): AbstractViewHolder {
        return when (ViewType.entries[viewType]) {
            ViewType.HEADER_LAYER -> LayerHeaderViewHolder(parent)
            ViewType.HEADER_LAYER_ONLINE -> LayerOnlineHeaderViewHolder(parent)
            ViewType.LAYER_LOADING -> LayerLoadingViewHolder(parent)
            ViewType.LAYER_ERROR -> LayerErrorViewHolder(parent)
            ViewType.LAYER_SELECTABLE -> LayerViewHolder(parent)
        }
    }

    override fun getItemCount(): Int {
        return items.size
    }

    override fun onBindViewHolder(
        holder: AbstractViewHolder,
        position: Int
    ) {
        holder.bind(items[position].first)
    }

    override fun getItemViewType(position: Int): Int {
        return items[position].second.ordinal
    }

    /**
     * Sets layers.
     *
     * @param newItems the layers to show
     * @param notify whether to notify the listener about the resulting selection
     */
    fun setItems(
        newItems: Set<LayerState>,
        notify: Boolean = false
    ) {
        val sortedItems = newItems.sorted()
        val newItemsWithViewType = sortedItems.flatMapIndexed { index, layerState ->
            val settings = layerState.getLayerSettings()
            val previous = sortedItems.getOrNull(index - 1)?.getLayerSettings()
            val layerViewType = when (layerState) {
                is LayerState.Loading -> ViewType.LAYER_LOADING
                is LayerState.Error -> ViewType.LAYER_ERROR
                else -> ViewType.LAYER_SELECTABLE
            }

            if (previous == null || previous.getType() != settings.getType() || previous.isOnline() != settings.isOnline()) {
                listOf(
                    Pair(
                        layerState,
                        if (settings.isOnline()) ViewType.HEADER_LAYER_ONLINE else ViewType.HEADER_LAYER
                    ),
                    Pair(
                        layerState,
                        layerViewType
                    )
                )
            } else listOf(
                Pair(
                    layerState,
                    layerViewType
                )
            )
        }

        val oldItems = items.toList()
        val diffResult = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldItems.size

            override fun getNewListSize() = newItemsWithViewType.size

            override fun areItemsTheSame(
                oldItemPosition: Int,
                newItemPosition: Int
            ): Boolean {
                return oldItems[oldItemPosition].second == newItemsWithViewType[newItemPosition].second &&
                    oldItems[oldItemPosition].first.getLayerSettings().source == newItemsWithViewType[newItemPosition].first.getLayerSettings().source
            }

            override fun areContentsTheSame(
                oldItemPosition: Int,
                newItemPosition: Int
            ): Boolean {
                return oldItems[oldItemPosition] == newItemsWithViewType[newItemPosition]
            }
        })

        items.clear()
        items.addAll(newItemsWithViewType)

        diffResult.dispatchUpdatesTo(this)
        listener.showEmptyTextView(items.isEmpty())

        if (notify) {
            val selectableLayers = items.filter { it.second == ViewType.LAYER_SELECTABLE }
                .map { it.first }

            listener.onSelectedLayers(
                selectableLayers.filterIsInstance<LayerState.SelectedLayer>()
                    .filter { it.active },
                selectableLayers.any { it.isOnlineAndActive() }
            )
        }
    }

    private fun LayerState.isOnlineAndActive(): Boolean {
        return when (this) {
            is LayerState.Layer -> settings.isOnline() && active
            is LayerState.SelectedLayer -> settings.isOnline() && active
            else -> false
        }
    }

    private fun useOnlineLayers(useOnlineLayers: Boolean) {
        setItems(
            items.map { it.first }
                .map {
                    when (it) {
                        is LayerState.Layer -> if (it.settings.isOnline()) it.copy(active = useOnlineLayers) else it
                        is LayerState.SelectedLayer -> if (it.settings.isOnline()) it.copy(active = useOnlineLayers) else it
                        else -> it
                    }
                }
                .toSet(),
            notify = true
        )
    }

    abstract class AbstractViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        abstract fun bind(item: LayerState)
    }

    inner class LayerOnlineHeaderViewHolder(parent: ViewGroup) : AbstractViewHolder(
        LayoutInflater.from(parent.context)
            .inflate(
                R.layout.list_item_layer_header,
                parent,
                false
            )
    ) {
        private val title: TextView = itemView.findViewById(android.R.id.title)
        private val icon: ImageView = itemView.findViewById(android.R.id.icon)
        private val switch: SwitchCompat = itemView.findViewById(android.R.id.toggle)

        init {
            // activates or not the selection of online layers
            switch.setOnClickListener { view ->
                useOnlineLayers((view as SwitchCompat).isChecked)
            }
        }

        override fun bind(item: LayerState) {
            title.setText(R.string.alert_dialog_layers_type_tiles_online)
            icon.setImageResource(R.drawable.ic_layer_online)

            with(switch) {
                visibility = View.VISIBLE
                isChecked = items.any { it.first.isOnlineAndActive() }
            }
        }
    }

    class LayerHeaderViewHolder(parent: ViewGroup) : AbstractViewHolder(
        LayoutInflater.from(parent.context)
            .inflate(
                R.layout.list_item_layer_header,
                parent,
                false
            )
    ) {
        private val title: TextView = itemView.findViewById(android.R.id.title)
        private val icon: ImageView = itemView.findViewById(android.R.id.icon)

        override fun bind(item: LayerState) {
            icon.visibility = View.VISIBLE

            when (item.getLayerSettings().getType()) {
                LayerType.TILES -> {
                    title.setText(R.string.alert_dialog_layers_type_tiles)
                    icon.setImageResource(R.drawable.ic_layer_tiles)
                }

                LayerType.VECTOR -> {
                    title.setText(R.string.alert_dialog_layers_type_vector)
                    icon.setImageResource(R.drawable.ic_layer_vector)
                }

                else -> icon.visibility = View.GONE
            }
        }
    }

    inner class LayerViewHolder(parent: ViewGroup) : AbstractViewHolder(
        LayoutInflater.from(parent.context)
            .inflate(
                R.layout.list_item_layer_selectable,
                parent,
                false
            )
    ) {
        private val title: TextView = itemView.findViewById(android.R.id.title)
        private val checkBox: CheckBox = itemView.findViewById(android.R.id.checkbox)

        init {
            itemView.setOnClickListener { view ->
                val layerSettings = view.tag as LayerSettings
                val select = !checkBox.isChecked

                setItems(
                    items.map { it.first }
                        .map { layerState ->
                            when {
                                layerState.getLayerSettings() == layerSettings -> when (layerState) {
                                    is LayerState.Layer -> if (select) layerState.select() else layerState
                                    is LayerState.SelectedLayer -> if (select) layerState else layerState.toLayer()
                                    else -> layerState
                                }

                                // only one online layer can be selected at a time
                                layerState is LayerState.SelectedLayer && select && layerState.settings.isOnline() && layerSettings.isOnline() -> layerState.toLayer()
                                else -> layerState
                            }
                        }
                        .toSet(),
                    notify = true,
                )
            }
        }

        override fun bind(item: LayerState) {
            title.text = item.getLayerSettings().label
            checkBox.isChecked = item is LayerState.SelectedLayer
            itemView.tag = item.getLayerSettings()
        }
    }

    class LayerLoadingViewHolder(parent: ViewGroup) : AbstractViewHolder(
        LayoutInflater.from(parent.context)
            .inflate(
                R.layout.list_item_layer_loading,
                parent,
                false
            )
    ) {
        private val title: TextView = itemView.findViewById(android.R.id.title)

        override fun bind(item: LayerState) {
            title.text = item.getLayerSettings().label
        }
    }

    class LayerErrorViewHolder(parent: ViewGroup) : AbstractViewHolder(
        LayoutInflater.from(parent.context)
            .inflate(
                R.layout.list_item_layer_error,
                parent,
                false
            )
    ) {
        private val title: TextView = itemView.findViewById(android.R.id.title)

        override fun bind(item: LayerState) {
            title.text = item.getLayerSettings().label
            itemView.isEnabled = false
            title.isEnabled = false
        }
    }

    enum class ViewType {
        HEADER_LAYER_ONLINE,
        HEADER_LAYER,
        LAYER_SELECTABLE,
        LAYER_LOADING,
        LAYER_ERROR
    }

    /**
     * Callback used by [LayerSettingsRecyclerViewAdapter].
     */
    interface OnLayerRecyclerViewAdapterListener {

        /**
         * Called when a list of [LayerState.SelectedLayer] were been selected.
         *
         * @param layers the selected list of [LayerState.SelectedLayer]
         * @param useOnlineLayers whether at least one online layer is active
         */
        fun onSelectedLayers(
            layers: List<LayerState.SelectedLayer>,
            useOnlineLayers: Boolean
        )

        /**
         * Whether to show an empty text view when data changed.
         */
        fun showEmptyTextView(show: Boolean)
    }
}
