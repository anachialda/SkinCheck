package com.example.skincheck

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import com.example.skincheck.data.ProductRepository
import com.example.skincheck.data.Session
import com.example.skincheck.data.UserRepository
import com.example.skincheck.products.ProductAdapter
import com.example.skincheck.products.ProductFragment
import com.google.android.material.bottomnavigation.BottomNavigationView

class HomeFragment : Fragment(R.layout.fragment_home) {
    private lateinit var recent: ProductAdapter

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val activity = requireActivity() as MainActivity
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottom_nav)
        view.findViewById<View>(R.id.btn_scan).setOnClickListener { nav.selectedItemId = R.id.nav_scan }
        view.findViewById<View>(R.id.home_history).setOnClickListener { nav.selectedItemId = R.id.nav_history }
        view.findViewById<View>(R.id.home_favorites).setOnClickListener { activity.navigateToFavorites() }
        view.findViewById<View>(R.id.home_profile).setOnClickListener { nav.selectedItemId = R.id.nav_profile }

        val user = Session.userId(requireContext())?.let { UserRepository(requireContext()).getUser(it) }
        recent = ProductAdapter(user?.skinType, showVerdict = true) {
            activity.open(ProductFragment.newInstance(it.id))
        }
        view.findViewById<RecyclerView>(R.id.home_recent_list).adapter = recent
    }

    override fun onResume() {
        super.onResume()
        val userId = Session.userId(requireContext()) ?: return
        val items = ProductRepository(requireContext()).recentlyScanned(userId, limit = 4)
        recent.submitList(items)
        requireView().findViewById<TextView>(R.id.home_recent_empty).isVisible = items.isEmpty()
    }
}
