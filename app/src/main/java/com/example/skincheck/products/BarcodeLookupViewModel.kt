package com.example.skincheck.products

import android.app.Application
import android.database.sqlite.SQLiteException
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.skincheck.R
import com.example.skincheck.data.IngredientParser
import com.example.skincheck.data.OpenBeautyFacts
import com.example.skincheck.data.ProductRepository
import com.example.skincheck.data.ScannedProduct
import com.example.skincheck.data.Session
import org.json.JSONException
import java.io.IOException
import java.util.concurrent.Executors

sealed interface LookupState {
    data object Idle : LookupState
    data object Loading : LookupState
    data class OpenProduct(val id: Long) : LookupState
    data class NeedsInput(@param:StringRes val message: Int, val draft: ScannedProduct? = null) : LookupState
}

class BarcodeLookupViewModel(application: Application) : AndroidViewModel(application) {
    private val products = ProductRepository(application)
    private val executor = Executors.newSingleThreadExecutor()
    private val currentState = MutableLiveData<LookupState>(LookupState.Idle)
    val state: LiveData<LookupState> = currentState

    fun lookup(code: String) {
        val userId = Session.userId(getApplication()) ?: return
        if (currentState.value == LookupState.Loading) return
        currentState.value = LookupState.Loading
        executor.execute {
            val empty = ScannedProduct(code, "", "", "")
            val result = try {
                val cachedId = products.recordCachedScan(userId, code)
                if (cachedId != null) {
                    LookupState.OpenProduct(cachedId)
                } else {
                    val remote = OpenBeautyFacts.find(code)
                    when {
                        remote == null -> LookupState.NeedsInput(R.string.scan_not_found, empty)
                        IngredientParser.parse(remote.ingredients).isEmpty() ->
                            LookupState.NeedsInput(R.string.scan_no_ingredients, remote)
                        else -> LookupState.OpenProduct(products.saveScan(userId, named(remote), manual = false))
                    }
                }
            } catch (_: IOException) {
                LookupState.NeedsInput(R.string.scan_network_error, empty)
            } catch (_: JSONException) {
                LookupState.NeedsInput(R.string.scan_network_error, empty)
            } catch (_: SQLiteException) {
                LookupState.NeedsInput(R.string.scan_save_error, empty)
            }
            currentState.postValue(result)
        }
    }

    fun saveManual(draft: ScannedProduct) {
        val userId = Session.userId(getApplication()) ?: return
        if (currentState.value == LookupState.Loading) return
        currentState.value = LookupState.Loading
        executor.execute {
            val result = try {
                LookupState.OpenProduct(products.saveScan(userId, named(draft), manual = true))
            } catch (_: SQLiteException) {
                LookupState.NeedsInput(R.string.scan_save_error, draft)
            }
            currentState.postValue(result)
        }
    }

    fun consumeOpened() {
        currentState.value = LookupState.Idle
    }

    private fun named(draft: ScannedProduct): ScannedProduct {
        if (draft.name.isNotBlank()) return draft
        val app = getApplication<Application>()
        val name = draft.barcode?.let { app.getString(R.string.scan_unnamed_barcode, it) }
            ?: app.getString(R.string.scan_unnamed_product)
        return draft.copy(name = name)
    }

    override fun onCleared() {
        executor.shutdown()
    }
}
