package fr.geonature.maps.maplibre.ui.dialog

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import dagger.hilt.android.AndroidEntryPoint
import fr.geonature.maps.maplibre.R
import fr.geonature.maps.maplibre.layer.domain.LayerState
import fr.geonature.maps.maplibre.layer.presentation.LayerViewModel

/**
 * Bottom sheet to let the user select raster and vector [LayerState.Layer] instances to show on
 * the map and to add a local layer.
 *
 * The listener is either the one set with [setOnLayerSettingsDialogFragmentListener] or the parent
 * fragment if it implements [OnLayerSettingsDialogFragmentListener]. The [LayerViewModel] is shared
 * with the parent fragment.
 *
 * @author S. Grimault
 */
@AndroidEntryPoint
class LayerSettingsBottomSheetDialogFragment : BottomSheetDialogFragment() {

    private var listener: OnLayerSettingsDialogFragmentListener? = null
    private var adapter: LayerSettingsRecyclerViewAdapter? = null

    private val layerViewModel: LayerViewModel by viewModels(ownerProducer = { requireParentFragment() })

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(
            R.layout.bottom_sheet_layers,
            container,
            false
        )
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(
            view,
            savedInstanceState
        )

        view.findViewById<Toolbar>(R.id.toolbar)
            .apply {
                setTitle(R.string.alert_dialog_layers_title)
                inflateMenu(R.menu.layer_add)
                setNavigationOnClickListener {
                    dismiss()
                }
                setOnMenuItemClickListener {
                    when (it.itemId) {
                        R.id.menu_add_layer -> {
                            getListener()?.onAddLayer()
                            dismiss()
                            true
                        }

                        else -> false
                    }
                }
            }

        val recyclerView = view.findViewById<RecyclerView>(android.R.id.list)
        val emptyTextView = view.findViewById<TextView>(android.R.id.empty)
            .apply {
                setText(R.string.alert_dialog_layers_no_data)
            }

        adapter = LayerSettingsRecyclerViewAdapter(object :
            LayerSettingsRecyclerViewAdapter.OnLayerRecyclerViewAdapterListener {

            override fun onSelectedLayers(
                layers: List<LayerState.SelectedLayer>,
                useOnlineLayers: Boolean
            ) {
                getListener()?.onSelectedLayers(
                    layers,
                    useOnlineLayers
                )
            }

            override fun showEmptyTextView(show: Boolean) {
                emptyTextView.isVisible = show
            }
        })

        recyclerView.apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@LayerSettingsBottomSheetDialogFragment.adapter
            addItemDecoration(
                DividerItemDecoration(
                    context,
                    DividerItemDecoration.VERTICAL
                )
            )
        }

        layerViewModel.allLayers.observe(viewLifecycleOwner) { layers ->
            adapter?.setItems(layers)
        }
    }

    override fun onDestroyView() {
        adapter = null

        super.onDestroyView()
    }

    fun setOnLayerSettingsDialogFragmentListener(listener: OnLayerSettingsDialogFragmentListener) {
        this.listener = listener
    }

    private fun getListener(): OnLayerSettingsDialogFragmentListener? {
        return listener ?: parentFragment as? OnLayerSettingsDialogFragmentListener
    }

    /**
     * Callback used by [LayerSettingsBottomSheetDialogFragment].
     */
    interface OnLayerSettingsDialogFragmentListener {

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
         * Called when we want to add a layer.
         */
        fun onAddLayer()
    }

    companion object {

        /**
         * Use this factory method to create a new instance of [LayerSettingsBottomSheetDialogFragment].
         */
        @JvmStatic
        fun newInstance() = LayerSettingsBottomSheetDialogFragment()
    }
}
