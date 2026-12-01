package com.example.skincheck.products

import android.app.Application
import android.graphics.Bitmap
import android.database.sqlite.SQLiteException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import com.example.skincheck.data.ChatRepository
import com.example.skincheck.data.CommunityPerson
import com.example.skincheck.data.CommunityRating
import com.example.skincheck.data.FriendRepository
import com.example.skincheck.data.FriendStatus
import com.example.skincheck.data.IngredientKnowledge
import com.example.skincheck.data.OpenBeautyFacts
import com.example.skincheck.data.Product
import com.example.skincheck.data.ProductAnalysis
import com.example.skincheck.data.ProductRepository
import com.example.skincheck.data.Session
import com.example.skincheck.data.UserRepository
import java.io.IOException
import java.util.concurrent.Executors

// The "brain" behind the product page (MVVM)
class ProductViewModel(application: Application) : AndroidViewModel(application) {

    private val products = ProductRepository(application)
    private val friends = FriendRepository(application)
    private val chat = ChatRepository(application)
    private val users = UserRepository(application)
    private val knowledge = IngredientKnowledge.get(application)
    private val userId = Session.userId(application)

    private val photos = Executors.newSingleThreadExecutor()
    val photo = MutableLiveData<Bitmap?>()

    val product = MutableLiveData<Product?>()
    val analysis = MutableLiveData<ProductAnalysis?>()                     // SkinCheck recommends
    val community = MutableLiveData<List<CommunityRating>>(emptyList())   // Community recommends
    val isFavorite = MutableLiveData(false)

    // The user's skin type, e.g. "normal" (null = quiz not taken)
    var skinCode: String? = null
        private set

    fun load(productId: Long) {
        skinCode = userId?.let { users.getUser(it)?.skinType }
        val loaded = products.getById(productId, userId)
        product.value = loaded
        loaded?.imageUrl?.let { url ->
            photos.execute {
                val bitmap = try {
                    OpenBeautyFacts.photo(url)
                } catch (_: IOException) {
                    null
                }
                photo.postValue(bitmap)
            }
        }
        analysis.value = loaded?.let { ProductAnalysis(knowledge.analyze(it, skinCode)) }
        community.value = loaded?.let { products.community(it.id) } ?: emptyList()

        if (userId != null && loaded != null) {
            products.markViewed(userId, loaded.id)          // goes to "Recently viewed"
            isFavorite.value = products.isFavorite(userId, loaded.id)
        }
    }

    fun canShare(product: Product): Boolean =
        userId != null && (product.ownerId == null || product.ownerId == userId)

    fun shareRecipients(): List<CommunityPerson> =
        userId?.let { id -> friends.people(id).filter { it.status == FriendStatus.FRIEND } }.orEmpty()

    fun shareWith(friendId: Long): Boolean {
        val sender = userId ?: return false
        val current = product.value ?: return false
        return try {
            chat.sendProduct(sender, friendId, current.id)
        } catch (_: SQLiteException) {
            false
        }
    }

    fun analysisFor(product: Product, skin: String): ProductAnalysis =
        ProductAnalysis(knowledge.analyze(product, skin))

    // ♡ pressed: save if not saved, remove if saved
    fun toggleFavorite() {
        val id = userId ?: return
        val current = product.value ?: return
        val newValue = isFavorite.value != true
        products.setFavorite(id, current.id, newValue)
        isFavorite.value = newValue
    }

    override fun onCleared() {
        photos.shutdownNow()
        friends.close()
        chat.close()
    }
}
