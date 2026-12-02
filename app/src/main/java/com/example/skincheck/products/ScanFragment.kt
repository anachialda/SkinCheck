package com.example.skincheck.products

import android.os.Bundle
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.text.InputFilter
import android.view.LayoutInflater
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputLayout
import androidx.activity.result.contract.ActivityResultContracts
import com.example.skincheck.data.IngredientParser
import com.example.skincheck.data.OpenBeautyFacts
import com.example.skincheck.data.ScannedProduct
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import com.example.skincheck.MainActivity
import com.example.skincheck.R
import com.example.skincheck.data.SortOrder
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.textfield.TextInputEditText

class ScanFragment : Fragment(R.layout.fragment_scan) {

    private lateinit var viewModel: SearchViewModel

    private lateinit var lookup: BarcodeLookupViewModel
    private val camera = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringExtra(BarcodeCaptureActivity.EXTRA_BARCODE)?.let(lookup::lookup)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewModel = ViewModelProvider(this)[SearchViewModel::class.java]
        lookup = ViewModelProvider(this)[BarcodeLookupViewModel::class.java]

        val scan = view.findViewById<MaterialButton>(R.id.scan_with_camera)
        val barcode = view.findViewById<MaterialButton>(R.id.scan_enter_barcode)
        val ingredients = view.findViewById<MaterialButton>(R.id.scan_enter_inci)
        val status = view.findViewById<TextView>(R.id.scan_lookup_status)
        val progress = view.findViewById<View>(R.id.scan_lookup_progress)
        val hasCamera = requireContext().packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        scan.isVisible = hasCamera
        scan.setOnClickListener {
            camera.launch(Intent(requireContext(), BarcodeCaptureActivity::class.java))
        }
        barcode.setOnClickListener { openBarcodeEntry() }
        ingredients.setOnClickListener {
            openIngredientEntry((lookup.state.value as? LookupState.NeedsInput)?.draft)
        }
        lookup.state.observe(viewLifecycleOwner) { result ->
            val loading = result == LookupState.Loading
            progress.isVisible = loading
            listOf(scan, barcode, ingredients).forEach { it.isEnabled = !loading }
            status.isVisible = loading || result is LookupState.NeedsInput
            when (result) {
                LookupState.Loading -> status.setText(R.string.scan_looking_up)
                is LookupState.NeedsInput -> status.setText(result.message)
                is LookupState.OpenProduct -> {
                    lookup.consumeOpened()
                    viewModel.search(viewModel.query)
                    (requireActivity() as MainActivity).open(ProductFragment.newInstance(result.id))
                }
                LookupState.Idle -> Unit
            }
        }

        val input = view.findViewById<TextInputEditText>(R.id.input_search)
        val sortChips = view.findViewById<ChipGroup>(R.id.chips_sort)
        val onlyMe = view.findViewById<Chip>(R.id.chip_only_me)
        val info = view.findViewById<TextView>(R.id.txt_info)
        val empty = view.findViewById<TextView>(R.id.txt_empty)
        val list = view.findViewById<RecyclerView>(R.id.list_products)

        // Tapping a product opens its page on top of the search screen
        val adapter = ProductAdapter(viewModel.skinCode) { product ->
            (requireActivity() as MainActivity).open(ProductFragment.newInstance(product.id))
        }
        list.adapter = adapter

        // Redraw the list every time the results change
        viewModel.results.observe(viewLifecycleOwner) { products ->
            adapter.submitList(products)
            empty.isVisible = products.isEmpty()

            val total = viewModel.totalMatches
            info.text = when {
                viewModel.query.isEmpty() && !viewModel.onlyForMe ->
                    getString(R.string.search_top_rated, viewModel.totalCount)
                total > products.size ->
                    getString(R.string.search_showing, products.size, total)
                else ->
                    resources.getQuantityString(R.plurals.search_results, total, total)
            }
        }

        // Sorting: exactly one chip is selected. First show the one chosen before.
        sortChips.check(
            when (viewModel.sort) {
                SortOrder.TOP_RATED -> R.id.chip_top
                SortOrder.MOST_POPULAR -> R.id.chip_popular
                SortOrder.PRICE_LOW -> R.id.chip_price_low
                SortOrder.PRICE_HIGH -> R.id.chip_price_high
            }
        )
        sortChips.setOnCheckedStateChangeListener { _, checkedIds ->
            val sort = when (checkedIds.firstOrNull()) {
                R.id.chip_popular -> SortOrder.MOST_POPULAR
                R.id.chip_price_low -> SortOrder.PRICE_LOW
                R.id.chip_price_high -> SortOrder.PRICE_HIGH
                else -> SortOrder.TOP_RATED
            }
            viewModel.sortBy(sort)
        }

        // "Only for my skin" makes sense only after the quiz
        onlyMe.isVisible = viewModel.skinCode != null
        onlyMe.isChecked = viewModel.onlyForMe
        onlyMe.setOnCheckedChangeListener { _, isChecked -> viewModel.showOnlyForMe(isChecked) }

        // Search again on every letter typed
        input.doAfterTextChanged { text -> viewModel.search(text?.toString().orEmpty()) }

        // First time: show the best rated products
        if (viewModel.results.value == null) viewModel.search("")
    }

    private fun openBarcodeEntry() {
        val form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_scan_barcode, null)
        val input = form.findViewById<EditText>(R.id.scan_barcode_value)
        val field = form.findViewById<TextInputLayout>(R.id.scan_barcode_field)
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.scan_enter_barcode)
            .setView(form)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.scan_find, null)
            .create()

        fun submit() {
            val code = OpenBeautyFacts.barcode(input.text.toString())
            if (code == null) {
                field.error = getString(R.string.scan_invalid_code)
                return
            }
            lookup.lookup(code)
            dialog.dismiss()
        }

        dialog.show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener { submit() }
        input.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) {
                submit()
                true
            } else false
        }
    }

    private fun openIngredientEntry(draft: ScannedProduct?) {
        val form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_scan_inci, null)
        val name = form.findViewById<EditText>(R.id.scan_product_name)
        val brand = form.findViewById<EditText>(R.id.scan_product_brand)
        val input = form.findViewById<EditText>(R.id.scan_inci_value)
        val field = form.findViewById<TextInputLayout>(R.id.scan_inci_field)
        input.filters = arrayOf(InputFilter.LengthFilter(12000))
        name.setText(draft?.name)
        brand.setText(draft?.brand)
        input.setText(draft?.ingredients)

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.scan_enter_inci)
            .setView(form)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.scan_analyze, null)
            .create()
        dialog.show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val inci = input.text.toString().trim()
            if (IngredientParser.parse(inci).isEmpty()) {
                field.error = getString(R.string.scan_invalid_inci)
                return@setOnClickListener
            }
            lookup.saveManual(
                ScannedProduct(draft?.barcode, name.text.toString().trim(), brand.text.toString().trim(), inci, draft?.imageUrl)
            )
            dialog.dismiss()
        }
    }
}
