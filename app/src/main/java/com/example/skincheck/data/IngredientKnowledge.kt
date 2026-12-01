package com.example.skincheck.data

import android.content.Context
import org.json.JSONArray

// The colors of SkinCheck recommends
enum class Rating { GOOD, CAUTION, AVOID, NEUTRAL }

// One ingredient rule and its source.
data class IngredientInfo(
    val name: String,
    val ratings: Map<String, Rating>,   // "dry" -> GOOD, ... (a missing skin type = neutral)
    val why: String,
    val source: String,
    val role: String = ""
) {
    // Rating for a skin code like "combination,sensitive": the WORST one counts.
    // No quiz yet -> we judge for normal skin.
    fun ratingFor(skinCode: String?): Rating {
        val parts = (skinCode ?: "normal").split(",")
        val found = parts.mapNotNull { ratings[it] }
        return when {
            Rating.AVOID in found -> Rating.AVOID
            Rating.CAUTION in found -> Rating.CAUTION
            Rating.GOOD in found -> Rating.GOOD
            else -> Rating.NEUTRAL
        }
    }
}

// One ingredient of a product + what we know about it (info = null if it is not in our list)
data class RatedIngredient(val name: String, val info: IngredientInfo?, val rating: Rating)

// The SQLite rules and citations are cached for repeated ingredient analysis.
class IngredientKnowledge private constructor(
    private val byAlias: Map<String, IngredientInfo>,
    val sources: Map<String, String>
) {

    fun find(ingredient: String): IngredientInfo? {
        val key = ingredient.lowercase().trim()
        byAlias[key]?.let { return it }
        // "Parfum/Fragrance" or "Mineral Oil/Paraffinum Liquidum" -> try each part
        return key.split("/").firstNotNullOfOrNull { byAlias[it.trim()] }
    }

    // Every ingredient of the product, with its color for this skin type
    fun analyze(product: Product, skinCode: String?): List<RatedIngredient> =
        product.ingredientList().map { name ->
            val info = find(name)
            RatedIngredient(name, info, info?.ratingFor(skinCode) ?: Rating.NEUTRAL)
        }

    companion object {
        @Volatile
        private var instance: IngredientKnowledge? = null

        internal val SKIN_TYPES = listOf("dry", "oily", "combination", "normal", "sensitive")
        fun get(context: Context): IngredientKnowledge =
            instance ?: synchronized(this) {
                instance ?: load(context.applicationContext).also { instance = it }
            }

        private fun load(context: Context): IngredientKnowledge = SkinCheckDatabase(context).use { database ->
            val db = database.readableDatabase
            val sources = db.rawQuery("SELECT source_key, citation FROM ingredient_sources", null).use { cursor ->
                buildMap {
                    while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1))
                }
            }
            val byAlias = mutableMapOf<String, IngredientInfo>()
            val columns = listOf("name", "aliases", "role", "explanation", "source_key") + SKIN_TYPES
            db.query("ingredient_rules", columns.toTypedArray(), null, null, null, null, null).use { cursor ->
                while (cursor.moveToNext()) {
                    val ratings = buildMap {
                        SKIN_TYPES.forEachIndexed { index, skin ->
                            when (cursor.getString(index + 5)) {
                                "good" -> put(skin, Rating.GOOD)
                                "caution" -> put(skin, Rating.CAUTION)
                                "avoid" -> put(skin, Rating.AVOID)
                            }
                        }
                    }
                    val info = IngredientInfo(
                        name = cursor.getString(0),
                        ratings = ratings,
                        role = cursor.getString(2),
                        why = cursor.getString(3),
                        source = cursor.getString(4)
                    )
                    val aliases = JSONArray(cursor.getString(1))
                    for (index in 0 until aliases.length()) byAlias[aliases.getString(index)] = info
                }
            }
            IngredientKnowledge(byAlias, sources)
        }
    }
}
