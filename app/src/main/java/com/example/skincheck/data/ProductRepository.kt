package com.example.skincheck.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase

// The only place in the app that talks to the "products", "history", "favorites"
// and "community_ratings" tables
class ProductRepository(context: Context) {

    private val db = SkinCheckDatabase(context.applicationContext)

    // "products.id" (not just "id") because some queries JOIN other tables too
    private val columns =
        "products.id, category, brand, name, price, rating, ingredients, " +
                "for_combination, for_dry, for_normal, for_oily, for_sensitive, " +
                "products.loves, products.reviews, products.barcode, products.image_url, products.owner_id"

    // ---------- Products ----------

    // Search by name or brand (accents and capitals don't matter),
    // with sorting and an optional "only for my skin" filter
    fun search(
        query: String,
        sort: SortOrder = SortOrder.TOP_RATED,
        skinCode: String? = null,
        limit: Int = 50
    ): List<Product> = queryProducts(
        "SELECT $columns FROM products ${where(skinCode)} ORDER BY ${sort.sql} LIMIT $limit",
        pattern(query)
    )

    // How many products match in total (the list itself shows at most 50)
    fun countMatching(query: String, skinCode: String? = null): Int {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM products ${where(skinCode)}", arrayOf(pattern(query))
        )
        return cursor.use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    fun getById(id: Long, userId: Long?): Product? = queryProducts(
        "SELECT $columns FROM products WHERE products.id = ? AND ${visibleTo("?2")}",
        id.toString(), userId?.toString().orEmpty()
    ).firstOrNull()

    fun findSharedProduct(key: String): Long? {
        val database = db.readableDatabase
        if (OpenBeautyFacts.barcode(key) != null) return database.barcodeProductId(null, key)
        return database.rawQuery(
            "SELECT id FROM products WHERE owner_id IS NULL AND search_text = ? ORDER BY id LIMIT 1",
            arrayOf(key)
        ).use { if (it.moveToFirst()) it.getLong(0) else null }
    }

    fun recordCachedScan(userId: Long, barcode: String): Long? = db.writableDatabase.run {
        beginTransaction()
        try {
            val productId = barcodeProductId(userId, barcode)
            if (productId != null) recordScan(userId, productId)
            setTransactionSuccessful()
            productId
        } finally {
            endTransaction()
        }
    }

    fun saveScan(userId: Long, draft: ScannedProduct, manual: Boolean, recordHistory: Boolean = true): Long = db.writableDatabase.run {
        beginTransaction()
        try {
            val owner = userId.takeIf { manual }
            val existing = draft.barcode?.let { barcodeProductId(owner, it, exactOwner = true) }
            val productId = if (existing != null && !manual) {
                existing
            } else {
                val values = ContentValues().apply {
                    put("name", draft.name)
                    put("brand", draft.brand)
                    put("category", "")
                    put("ingredients", draft.ingredients)
                    put("barcode", draft.barcode)
                    put("image_url", draft.imageUrl)
                    put("owner_id", owner)
                    put("search_text", SearchText.normalize("${draft.brand} ${draft.name}"))
                }
                if (existing == null) insertOrThrow("products", null, values)
                else {
                    update("products", values, "id = ?", arrayOf(existing.toString()))
                    existing
                }
            }
            if (recordHistory) recordScan(userId, productId)
            setTransactionSuccessful()
            productId
        } finally {
            endTransaction()
        }
    }

    private fun SQLiteDatabase.barcodeProductId(
        userId: Long?, barcode: String, exactOwner: Boolean = false
    ): Long? {
        val scope = when {
            userId == null -> "owner_id IS NULL"
            exactOwner -> "owner_id = ?"
            else -> "(owner_id IS NULL OR owner_id = ?)"
        }
        // Open Beauty Facts may return a padded GTIN for the UPC printed on the same product.
        val digits = barcode.trimStart('0')
        val args = if (userId == null) arrayOf(digits) else arrayOf(digits, userId.toString())
        return rawQuery(
            "SELECT id FROM products WHERE barcode IS NOT NULL AND ltrim(barcode, '0') = ? AND $scope ORDER BY owner_id DESC LIMIT 1", args
        ).use { if (it.moveToFirst()) it.getLong(0) else null }
    }

    private fun SQLiteDatabase.recordScan(userId: Long, productId: Long) {
        insertWithOnConflict("scan_history", null, ContentValues().apply {
            put("user_id", userId)
            put("product_id", productId)
            put("scanned_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE).also { check(it != -1L) }
    }

    fun recentlyScanned(userId: Long, limit: Int? = null): List<Product> = queryProducts(
        "SELECT $columns FROM products JOIN scan_history ON scan_history.product_id = products.id " +
            "WHERE scan_history.user_id = ? ORDER BY scanned_at DESC, products.id DESC" +
            (limit?.let { " LIMIT $it" } ?: ""),
        userId.toString()
    )

    fun clearScans(userId: Long) {
        db.writableDatabase.delete("scan_history", "user_id = ?", arrayOf(userId.toString()))
    }

    fun count(): Int {
        val cursor = db.readableDatabase.rawQuery("SELECT COUNT(*) FROM products WHERE owner_id IS NULL", null)
        return cursor.use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    // ---------- Recently viewed (table "history") ----------

    // Opening a product again only updates the time (thanks to the PRIMARY KEY + REPLACE)
    fun markViewed(userId: Long, productId: Long) {
        val values = ContentValues().apply {
            put("user_id", userId)
            put("product_id", productId)
            put("viewed_at", System.currentTimeMillis())
        }
        db.writableDatabase.insertWithOnConflict(
            "history", null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun recentlyViewed(userId: Long): List<Product> = queryProducts(
        "SELECT $columns FROM products " +
                "JOIN history ON history.product_id = products.id " +
                "WHERE history.user_id = ? AND ${visibleTo("history.user_id")} " +
                "ORDER BY history.viewed_at DESC",
        userId.toString()
    )

    fun clearHistory(userId: Long) {
        db.writableDatabase.delete("history", "user_id = ?", arrayOf(userId.toString()))
    }

    // ---------- My list (table "favorites") ----------

    fun isFavorite(userId: Long, productId: Long): Boolean {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT 1 FROM favorites WHERE user_id = ? AND product_id = ?",
            arrayOf(userId.toString(), productId.toString())
        )
        return cursor.use { it.moveToFirst() }
    }

    fun setFavorite(userId: Long, productId: Long, favorite: Boolean) {
        if (favorite) {
            val values = ContentValues().apply {
                put("user_id", userId)
                put("product_id", productId)
                put("added_at", System.currentTimeMillis())
            }
            db.writableDatabase.insertWithOnConflict(
                "favorites", null, values, SQLiteDatabase.CONFLICT_IGNORE
            )
        } else {
            db.writableDatabase.delete(
                "favorites", "user_id = ? AND product_id = ?",
                arrayOf(userId.toString(), productId.toString())
            )
        }
    }

    fun favorites(userId: Long): List<Product> = queryProducts(
        "SELECT $columns FROM products " +
                "JOIN favorites ON favorites.product_id = products.id " +
                "WHERE favorites.user_id = ? AND ${visibleTo("favorites.user_id")} " +
                "ORDER BY favorites.added_at DESC",
        userId.toString()
    )

    // ---------- Community (table "community_ratings") ----------

    fun community(productId: Long): List<CommunityRating> {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT skin_type, reviews, avg_rating, recommended_pct FROM community_ratings " +
                    "WHERE product_id = ? ORDER BY reviews DESC",
            arrayOf(productId.toString())
        )
        return cursor.use { c ->
            buildList {
                while (c.moveToNext()) add(
                    CommunityRating(
                        skinType = c.getString(0),
                        reviews = c.getInt(1),
                        avgRating = if (c.isNull(2)) null else c.getDouble(2),
                        recommendedPct = if (c.isNull(3)) null else c.getInt(3)
                    )
                )
            }
        }
    }

    // A manually entered product is private until its owner shares it in a conversation.
    // The grant follows the conversation; deleting the friendship deletes its messages.
    private fun visibleTo(viewer: String): String = """
        (products.owner_id IS NULL OR products.owner_id = $viewer OR EXISTS (
            SELECT 1 FROM friend_messages AS shared
            WHERE shared.shared_product_id = products.id AND shared.sender_id = products.owner_id
                AND $viewer IN (shared.first_user, shared.second_user)
        ))
    """.trimIndent()

    // ---------- Helpers ----------

    // What the user typed, cleaned the same way as search_text: "Lancôme" -> "%lancome%"
    private fun pattern(query: String) = "%${SearchText.normalize(query)}%"

    // The WHERE part shared by search() and countMatching().
    // Column names come from OUR fixed list, never from what the user typed -> no SQL injection.
    private fun where(skinCode: String?): String {
        var sql = "WHERE owner_id IS NULL AND search_text LIKE ?"
        if (!skinCode.isNullOrBlank()) {
            val parts = skinCode.split(",")
            val column = when (parts[0]) {
                "dry" -> "for_dry"
                "oily" -> "for_oily"
                "combination" -> "for_combination"
                else -> "for_normal"
            }
            sql += " AND $column = 1"
            if ("sensitive" in parts) sql += " AND for_sensitive = 1"
        }
        return sql
    }

    // Runs a SELECT and turns every row into a Product
    private fun queryProducts(sql: String, vararg args: String): List<Product> {
        val cursor = db.readableDatabase.rawQuery(sql, args)
        return cursor.use { c -> buildList { while (c.moveToNext()) add(c.toProduct()) } }
    }

    // Turns the current database row into a Product object
    private fun Cursor.toProduct(): Product {
        val suitable = mutableSetOf<String>()
        if (getInt(7) == 1) suitable.add("combination")
        if (getInt(8) == 1) suitable.add("dry")
        if (getInt(9) == 1) suitable.add("normal")
        if (getInt(10) == 1) suitable.add("oily")
        if (getInt(11) == 1) suitable.add("sensitive")
        return Product(
            id = getLong(0),
            category = getString(1),
            brand = getString(2),
            name = getString(3),
            price = if (isNull(4)) null else getDouble(4),
            rating = if (isNull(5)) null else getDouble(5),
            ingredients = getString(6),
            suitableFor = suitable,
            loves = getInt(12),
            reviews = getInt(13),
            barcode = getString(14),
            imageUrl = getString(15),
            ownerId = if (isNull(16)) null else getLong(16)
        )
    }
}