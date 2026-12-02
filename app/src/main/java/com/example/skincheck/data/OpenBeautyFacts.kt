package com.example.skincheck.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class ScannedProduct(
    val barcode: String?,
    val name: String,
    val brand: String,
    val ingredients: String,
    val imageUrl: String? = null
)

object OpenBeautyFacts {
    private const val USER_AGENT = "SkinCheck/1.0 (https://github.com/iarinatoma/SkinCheck)"

    fun barcode(input: String): String? = input.trim().takeIf { code ->
        code.length in listOf(8, 12, 13, 14) && code.all { it in '0'..'9' }
    }

    fun find(code: String): ScannedProduct? {
        require(barcode(code) == code)
        val language = Locale.getDefault().language
        val localized = listOf(language, "en").distinct().filter { it.matches(Regex("[a-z]{2,3}")) }
        val fields = mutableListOf("product_name", "brands", "ingredients_text", "image_front_url", "image_front_small_url", "image_url")
        localized.forEach { fields.addAll(listOf("product_name_$it", "ingredients_text_$it")) }
        val endpoint = "https://world.openbeautyfacts.org/api/v2/product/$code.json?fields=${fields.joinToString(",")}"
        val connection = connect(endpoint)
        try {
            when (val status = connection.responseCode) {
                HttpURLConnection.HTTP_NOT_FOUND -> return null
                HttpURLConnection.HTTP_OK -> Unit
                else -> throw IOException("Open Beauty Facts HTTP $status")
            }
            val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
            if (response.optInt("status") == 0) return null
            val product = response.optJSONObject("product") ?: throw IOException("Missing product data")
            fun value(vararg keys: String): String =
                keys.firstNotNullOfOrNull { key ->
                    product.optString(key, "").trim().takeIf { it.isNotEmpty() && it != "null" }
                }.orEmpty()
            fun localizedKeys(key: String) = (localized.take(1).map { "${key}_$it" } +
                key + localized.drop(1).map { "${key}_$it" }).toTypedArray()
            return ScannedProduct(
                barcode(response.optString("code", code)) ?: code,
                value(*localizedKeys("product_name")),
                value("brands"),
                value(*localizedKeys("ingredients_text")),
                value("image_front_url", "image_front_small_url", "image_url").takeIf { it.startsWith("https://") }
            )
        } finally {
            connection.disconnect()
        }
    }

    fun photo(url: String): Bitmap? {
        if (!url.startsWith("https://")) return null
        val connection = connect(url)
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val data = connection.inputStream.use { stream ->
                val maxBytes = 2 * 1024 * 1024
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > maxBytes) return null
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val options = BitmapFactory.Options()
            while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1024) {
                options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
            }
            return BitmapFactory.decodeByteArray(data, 0, data.size, options)
        } finally {
            connection.disconnect()
        }
    }

    private fun connect(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8_000
        readTimeout = 8_000
        setRequestProperty("User-Agent", USER_AGENT)
    }
}
