package com.example.skincheck.history

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import com.example.skincheck.MainActivity
import com.example.skincheck.R
import com.example.skincheck.data.Verdict
import com.example.skincheck.products.ProductAdapter
import com.example.skincheck.products.ProductFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class HistoryFragment : Fragment(R.layout.fragment_history) {
    private lateinit var viewModel: HistoryViewModel

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewModel = ViewModelProvider(this)[HistoryViewModel::class.java]
        val toggle = view.findViewById<MaterialButtonToggleGroup>(R.id.toggle_tabs)
        val filters = view.findViewById<ChipGroup>(R.id.history_filters)
        val clear = view.findViewById<MaterialButton>(R.id.btn_clear)
        val empty = view.findViewById<TextView>(R.id.txt_empty)
        val list = view.findViewById<RecyclerView>(R.id.list_items)

        val tabs = mapOf(
            R.id.btn_tab_scans to HistoryTab.SCANS,
            R.id.btn_tab_recent to HistoryTab.VIEWED,
            R.id.btn_tab_list to HistoryTab.FAVORITES
        )
        val verdicts = mapOf(
            R.id.history_all to null,
            R.id.history_green to Verdict.RECOMMENDED,
            R.id.history_yellow to Verdict.CAREFUL,
            R.id.history_red to Verdict.NOT_RECOMMENDED
        )
        if (viewModel.items.value == null && arguments?.getBoolean(ARG_FAVORITES) == true) {
            viewModel.showTab(HistoryTab.FAVORITES)
        }
        toggle.check(tabs.entries.first { it.value == viewModel.tab }.key)
        filters.check(verdicts.entries.first { it.value == viewModel.verdict }.key)

        val adapter = ProductAdapter(viewModel.skinCode(), showVerdict = true) { product ->
            (requireActivity() as MainActivity).open(ProductFragment.newInstance(product.id))
        }
        list.adapter = adapter
        toggle.addOnButtonCheckedListener { _, checkedId, checked ->
            if (checked) tabs[checkedId]?.let(viewModel::showTab)
        }
        filters.setOnCheckedStateChangeListener { _, checkedIds ->
            viewModel.filter(verdicts[checkedIds.firstOrNull()])
        }
        viewModel.items.observe(viewLifecycleOwner) { products ->
            adapter.submitList(products)
            empty.isVisible = products.isEmpty()
            empty.setText(when {
                viewModel.verdict != null -> R.string.history_no_filter_matches
                viewModel.tab == HistoryTab.SCANS -> R.string.history_no_scans
                viewModel.tab == HistoryTab.FAVORITES -> R.string.my_list_empty
                else -> R.string.history_empty
            })
            clear.isVisible = viewModel.tab != HistoryTab.FAVORITES && products.isNotEmpty()
        }
        clear.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.btn_clear_history)
                .setMessage(R.string.history_clear_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.history_clear_action) { _, _ -> viewModel.clearHistory() }
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    companion object {
        private const val ARG_FAVORITES = "favorites"

        fun newInstance(favorites: Boolean) = HistoryFragment().apply {
            arguments = Bundle().apply { putBoolean(ARG_FAVORITES, favorites) }
        }
    }
}
