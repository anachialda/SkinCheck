package com.example.skincheck.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

// The app's local SQLite database (a file called skincheck.db on the phone)
class SkinCheckDatabase(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    private val appContext = context.applicationContext

    // SQLite ignores foreign keys unless we turn them on
    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    // Runs only once, when the database does not exist yet (fresh install)
    override fun onCreate(db: SQLiteDatabase) {
        createUsersTable(db)
        createProductsTable(db)
        createListTables(db)
        createCommunityTable(db)
        createFriendshipsTable(db)
        createMessagesTable(db)
        addScanStorage(db)
        createIngredientRules(db)
        addProductShares(db)
        SephoraImporter.importInto(db, appContext)
    }

    // Runs when DB_VERSION goes up on a phone that already has the database.
    // We only ADD what is new, so existing accounts are kept.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createProductsTable(db)          // already with all new columns
        if (oldVersion < 3) createListTables(db)
        if (oldVersion in 2..3) addSearchText(db)
        if (oldVersion in 2..4) addSephoraColumns(db)
        if (oldVersion < 5) {
            createCommunityTable(db)
            SephoraImporter.importInto(db, appContext)
        }
        if (oldVersion < 6) createFriendshipsTable(db)
        if (oldVersion < 7) createMessagesTable(db)
        if (oldVersion < 8) addScanStorage(db)
        if (oldVersion < 9) createIngredientRules(db)
        if (oldVersion < 10) addProductShares(db)
    }

    private fun createUsersTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE users (
                id            INTEGER PRIMARY KEY AUTOINCREMENT,
                username      TEXT NOT NULL UNIQUE,
                email         TEXT NOT NULL UNIQUE,
                password_hash TEXT NOT NULL,
                salt          TEXT NOT NULL,
                skin_type     TEXT,
                created_at    INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun createProductsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE products (
                id              INTEGER PRIMARY KEY AUTOINCREMENT,
                category        TEXT NOT NULL,
                brand           TEXT NOT NULL,
                name            TEXT NOT NULL,
                price           REAL,
                rating          REAL,
                ingredients     TEXT NOT NULL,
                for_combination INTEGER NOT NULL DEFAULT 0,
                for_dry         INTEGER NOT NULL DEFAULT 0,
                for_normal      INTEGER NOT NULL DEFAULT 0,
                for_oily        INTEGER NOT NULL DEFAULT 0,
                for_sensitive   INTEGER NOT NULL DEFAULT 0,
                search_text     TEXT NOT NULL DEFAULT '',
                sephora_id      TEXT,
                loves           INTEGER NOT NULL DEFAULT 0,
                reviews         INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_products_search_text ON products(search_text)")
        // Fill the new table with the products from assets/cosmetics.csv
        ProductImporter.importInto(db, appContext)
    }

    // Version 3: which products each user opened, and which ones they saved
    private fun createListTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE history (
                user_id    INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE,
                viewed_at  INTEGER NOT NULL,
                PRIMARY KEY (user_id, product_id)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE favorites (
                user_id    INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE,
                added_at   INTEGER NOT NULL,
                PRIMARY KEY (user_id, product_id)
            )
            """.trimIndent()
        )
    }

    // Version 4: a search column without accents, filled for the products we already have
    private fun addSearchText(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE products ADD COLUMN search_text TEXT NOT NULL DEFAULT ''")
        db.rawQuery("SELECT id, brand, name FROM products", null).use { c ->
            while (c.moveToNext()) {
                val values = ContentValues().apply {
                    put("search_text", SearchText.normalize(c.getString(1) + " " + c.getString(2)))
                }
                db.update("products", values, "id = ?", arrayOf(c.getLong(0).toString()))
            }
        }
    }

    // Version 5: popularity from Sephora 2023 + an index that makes search_text lookups fast
    private fun addSephoraColumns(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE products ADD COLUMN sephora_id TEXT")
        db.execSQL("ALTER TABLE products ADD COLUMN loves INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE products ADD COLUMN reviews INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_products_search_text ON products(search_text)")
    }

    // Version 5: what people with each skin type think of a product (from 870,000+ reviews)
    private fun createCommunityTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE community_ratings (
                product_id      INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE,
                skin_type       TEXT NOT NULL,
                reviews         INTEGER NOT NULL,
                avg_rating      REAL,
                recommended_pct INTEGER,
                PRIMARY KEY (product_id, skin_type)
            )
            """.trimIndent()
        )
    }

    private fun createFriendshipsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE friendships (
                first_user   INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                second_user  INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                requested_by INTEGER NOT NULL,
                accepted     INTEGER NOT NULL DEFAULT 0 CHECK (accepted IN (0, 1)),
                PRIMARY KEY (first_user, second_user),
                CHECK (first_user < second_user),
                CHECK (requested_by IN (first_user, second_user))
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_friendships_second_user ON friendships(second_user)")
    }

    private fun createMessagesTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE friend_messages (
                id           INTEGER PRIMARY KEY AUTOINCREMENT,
                first_user   INTEGER NOT NULL,
                second_user  INTEGER NOT NULL,
                sender_id    INTEGER NOT NULL CHECK (sender_id IN (first_user, second_user)),
                body         TEXT NOT NULL CHECK (length(trim(body)) BETWEEN 1 AND 1000),
                sent_at      INTEGER NOT NULL,
                FOREIGN KEY (first_user, second_user)
                    REFERENCES friendships(first_user, second_user) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_friend_messages_pair ON friend_messages(first_user, second_user, id)")
    }

    private fun addScanStorage(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE products ADD COLUMN barcode TEXT")
        db.execSQL("ALTER TABLE products ADD COLUMN image_url TEXT")
        db.execSQL("ALTER TABLE products ADD COLUMN owner_id INTEGER REFERENCES users(id) ON DELETE CASCADE")
        db.execSQL(
            "CREATE UNIQUE INDEX idx_catalog_barcode ON products(ltrim(barcode, '0')) " +
                "WHERE owner_id IS NULL AND barcode IS NOT NULL"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX idx_private_barcode ON products(owner_id, ltrim(barcode, '0')) " +
                "WHERE owner_id IS NOT NULL AND barcode IS NOT NULL"
        )
        db.execSQL(
            """
            CREATE TABLE scan_history (
                user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE,
                scanned_at INTEGER NOT NULL,
                PRIMARY KEY (user_id, product_id)
            )
            """.trimIndent()
        )
    }

    private fun createIngredientRules(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE ingredient_sources (
                source_key TEXT PRIMARY KEY NOT NULL,
                citation TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE ingredient_rules (
                name TEXT PRIMARY KEY NOT NULL,
                aliases TEXT NOT NULL,
                role TEXT NOT NULL,
                explanation TEXT NOT NULL,
                source_key TEXT NOT NULL REFERENCES ingredient_sources(source_key),
                dry TEXT,
                oily TEXT,
                combination TEXT,
                normal TEXT,
                sensitive TEXT
            )
            """.trimIndent()
        )
        val seed = appContext.assets.open("ingredients.json").bufferedReader().use { JSONObject(it.readText()) }
        val sources = seed.getJSONObject("sources")
        for (key in sources.keys()) {
            db.insertOrThrow("ingredient_sources", null, ContentValues().apply {
                put("source_key", key)
                put("citation", sources.getString(key))
            })
        }
        val ingredients = seed.getJSONArray("ingredients")
        for (index in 0 until ingredients.length()) {
            val item = ingredients.getJSONObject(index)
            db.insertOrThrow("ingredient_rules", null, ContentValues().apply {
                put("name", item.getString("name"))
                put("aliases", item.getJSONArray("aliases").toString())
                put("role", item.optString("role"))
                put("explanation", item.optString("why"))
                put("source_key", item.getString("source"))
                for (skin in IngredientKnowledge.SKIN_TYPES) {
                    if (item.has(skin)) put(skin, item.getString(skin))
                }
            })
        }
    }

    private fun addProductShares(db: SQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE friend_messages ADD COLUMN shared_product_id INTEGER " +
                "REFERENCES products(id) ON DELETE SET NULL"
        )
        db.execSQL(
            "CREATE INDEX idx_friend_messages_product ON friend_messages(shared_product_id) " +
                "WHERE shared_product_id IS NOT NULL"
        )
    }

    companion object {
        const val DB_NAME = "skincheck.db"
        // 1: users, 2: + products, 3: + history, favorites, 4: + search_text,
        // 5: + Sephora 2023 products, popularity and community ratings, 6: + friendships
        // 7: + chat messages, 8: + barcode catalog and scan history
        // 9: + local ingredient rules and citations
        const val DB_VERSION = 10
    }
}