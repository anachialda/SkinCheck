package com.example.skincheck.products

import android.os.Bundle
import android.view.View
import android.widget.RadioGroup
import android.widget.RatingBar
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.skincheck.R
import com.example.skincheck.data.ReviewRepository
import com.example.skincheck.data.remote.ReviewRequest
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException

class ReviewFragment : Fragment(R.layout.fragment_review) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val key = requireNotNull(requireArguments().getString(PRODUCT_KEY))
        val repository = ReviewRepository(requireContext())
        val toolbar = view.findViewById<MaterialToolbar>(R.id.review_toolbar)
        val rating = view.findViewById<RatingBar>(R.id.review_rating)
        val usage = view.findViewById<RadioGroup>(R.id.review_usage)
        val message = view.findViewById<TextInputEditText>(R.id.review_text)
        val save = view.findViewById<MaterialButton>(R.id.review_save)
        val retry = view.findViewById<MaterialButton>(R.id.review_retry)

        toolbar.setNavigationOnClickListener { parentFragmentManager.popBackStack() }

        fun load() {
            retry.visibility = View.GONE
            viewLifecycleOwner.lifecycleScope.launch {
                val result = try {
                    repository.get(key)
                } catch (_: IOException) {
                    null
                } catch (_: HttpException) {
                    null
                }
                if (result == null) {
                    retry.visibility = View.VISIBLE
                    Snackbar.make(view, R.string.review_load_failed, Snackbar.LENGTH_LONG).show()
                    return@launch
                }
                if (rating.rating == 0f && usage.checkedRadioButtonId == View.NO_ID && message.text.isNullOrEmpty()) result.own?.let { review ->
                    rating.rating = review.rating.toFloat()
                    usage.check(if (review.usage == "using") R.id.review_using else R.id.review_used)
                    message.setText(review.text)
                }
                rating.isEnabled = true
                usage.findViewById<View>(R.id.review_using).isEnabled = true
                usage.findViewById<View>(R.id.review_used).isEnabled = true
                message.isEnabled = true
                save.isEnabled = true
            }
        }

        retry.setOnClickListener { load() }
        load()
        save.setOnClickListener {
            val score = rating.rating.toInt()
            val status = when (usage.checkedRadioButtonId) {
                R.id.review_using -> "using"
                R.id.review_used -> "used"
                else -> null
            }
            if (score !in 1..5 || status == null) {
                Snackbar.make(view, R.string.review_complete, Snackbar.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val request = ReviewRequest(key, score, status, message.text.toString())
            save.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                val saved = try {
                    repository.save(request)
                } catch (_: IOException) {
                    false
                }
                if (saved) {
                    parentFragmentManager.popBackStack()
                } else {
                    save.isEnabled = true
                    Snackbar.make(view, R.string.review_save_failed, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }

    companion object {
        private const val PRODUCT_KEY = "productKey"

        fun newInstance(key: String) = ReviewFragment().apply {
            arguments = Bundle().apply { putString(PRODUCT_KEY, key) }
        }
    }
}
