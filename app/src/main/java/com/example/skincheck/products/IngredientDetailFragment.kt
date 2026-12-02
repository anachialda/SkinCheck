package com.example.skincheck.products

import android.os.Bundle
import android.text.util.Linkify
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.example.skincheck.R
import com.example.skincheck.data.IngredientKnowledge
import com.example.skincheck.data.Rating
import com.google.android.material.appbar.MaterialToolbar

class IngredientDetailFragment : Fragment(R.layout.fragment_ingredient_detail) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val args = requireArguments()
        val name = args.getString(ARG_NAME).orEmpty()
        val rating = args.getString(ARG_RATING)?.let(Rating::valueOf) ?: Rating.NEUTRAL
        val knowledge = IngredientKnowledge.get(requireContext())
        val ingredient = knowledge.find(name)
        val (label, color) = when (rating) {
            Rating.GOOD -> R.string.ingredient_good to R.color.rating_green
            Rating.CAUTION -> R.string.ingredient_caution to R.color.rating_yellow_text
            Rating.AVOID -> R.string.ingredient_avoid to R.color.rating_red
            Rating.NEUTRAL -> R.string.ingredient_neutral to R.color.ink_soft
        }

        view.findViewById<MaterialToolbar>(R.id.ingredient_toolbar)
            .setNavigationOnClickListener { parentFragmentManager.popBackStack() }
        view.findViewById<TextView>(R.id.ingredient_name).text = name
        view.findViewById<TextView>(R.id.ingredient_rating).apply {
            setText(label)
            setTextColor(ContextCompat.getColor(requireContext(), color))
        }
        view.findViewById<TextView>(R.id.ingredient_role).text =
            ingredient?.role?.takeIf { it.isNotBlank() } ?: getString(R.string.ingredient_role_unknown)
        view.findViewById<TextView>(R.id.ingredient_reason).text = when {
            ingredient == null -> getString(R.string.ingredient_not_in_database)
            rating == Rating.NEUTRAL -> getString(R.string.ingredient_reason_neutral, ingredient.why)
            else -> ingredient.why
        }
        view.findViewById<TextView>(R.id.ingredient_source).apply {
            val citation = ingredient?.let { knowledge.sources[it.source] }
                ?: getString(R.string.ingredient_source_unknown)
            text = listOf(citation, getString(R.string.ingredient_cosing_reference, COSING_URL)).joinToString("\n\n")
            Linkify.addLinks(this, Linkify.WEB_URLS)
        }
    }

    companion object {
        private const val COSING_URL =
            "https://single-market-economy.ec.europa.eu/sectors/cosmetics/cosmetic-ingredient-database_en"
        private const val ARG_NAME = "name"
        private const val ARG_RATING = "rating"

        fun newInstance(name: String, rating: Rating) = IngredientDetailFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_NAME, name)
                putString(ARG_RATING, rating.name)
            }
        }
    }
}
