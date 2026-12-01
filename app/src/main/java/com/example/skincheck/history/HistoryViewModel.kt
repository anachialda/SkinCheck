package com.example.skincheck.history

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import com.example.skincheck.data.IngredientKnowledge
import com.example.skincheck.data.Product
import com.example.skincheck.data.ProductAnalysis
import com.example.skincheck.data.ProductRepository
import com.example.skincheck.data.Session
import com.example.skincheck.data.UserRepository
import com.example.skincheck.data.Verdict

enum class HistoryTab { SCANS, VIEWED, FAVORITES }

class HistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val products = ProductRepository(application)
    private val users = UserRepository(application)
    private val knowledge = IngredientKnowledge.get(application)
    private val userId = Session.userId(application)

    var tab = HistoryTab.SCANS
        private set
    var verdict: Verdict? = null
        private set

    val items = MutableLiveData<List<Product>>()

    fun skinCode(): String? = userId?.let { users.getUser(it)?.skinType }

    fun showTab(tab: HistoryTab) {
        this.tab = tab
        refresh()
    }

    fun filter(verdict: Verdict?) {
        this.verdict = verdict
        refresh()
    }

    fun refresh() {
        val id = userId ?: return
        val source = when (tab) {
            HistoryTab.SCANS -> products.recentlyScanned(id)
            HistoryTab.VIEWED -> products.recentlyViewed(id)
            HistoryTab.FAVORITES -> products.favorites(id)
        }
        val selected = verdict
        val skin = skinCode()
        items.value = if (selected == null) source else source.filter { product ->
            ProductAnalysis(knowledge.analyze(product, skin)).verdict == selected
        }
    }

    fun clearHistory() {
        val id = userId ?: return
        when (tab) {
            HistoryTab.SCANS -> products.clearScans(id)
            HistoryTab.VIEWED -> products.clearHistory(id)
            HistoryTab.FAVORITES -> return
        }
        refresh()
    }
}
