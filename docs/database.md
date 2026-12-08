# SkinCheck: database diagrams

SkinCheck has **two databases**:

- **SQLite on the phone** (`app/.../data/SkinCheckDatabase.kt`, version 10): the product catalog, the user's own lists and the ingredient rules. Everything works offline.
- **PostgreSQL on the server** (`server/schema/*.sql`): what all users share (accounts, friends, chat, reviews) and the EU ingredient knowledge (CosIng + our ingredient groups).

The ontology (`server/ontology/schema.ttl`) uses the same concepts as the PostgreSQL tables (mapping at the end).

Legend: `PK` primary key, `FK` foreign key, `UK` unique. `||--o{` = "one to many", `|o--o{` = "zero or one to many".

## 1. SQLite on the phone

```mermaid
erDiagram
    users {
        INTEGER id PK
        TEXT username UK
        TEXT email UK
        TEXT password_hash "empty for server accounts"
        TEXT salt "empty for server accounts"
        TEXT skin_type "e.g. normal,sensitive"
        INTEGER created_at
    }
    products {
        INTEGER id PK
        TEXT category
        TEXT brand
        TEXT name
        REAL price
        REAL rating
        TEXT ingredients
        INTEGER for_combination "0 or 1, declared by the brand"
        INTEGER for_dry
        INTEGER for_normal
        INTEGER for_oily
        INTEGER for_sensitive
        TEXT search_text "lowercase, no accents"
        TEXT sephora_id
        INTEGER loves
        INTEGER reviews
        TEXT barcode "unique in the catalog"
        TEXT image_url
        INTEGER owner_id FK "set = private scan of one user"
    }
    history {
        INTEGER user_id PK, FK
        INTEGER product_id PK, FK
        INTEGER viewed_at
    }
    favorites {
        INTEGER user_id PK, FK
        INTEGER product_id PK, FK
        INTEGER added_at
    }
    scan_history {
        INTEGER user_id PK, FK
        INTEGER product_id PK, FK
        INTEGER scanned_at
    }
    community_ratings {
        INTEGER product_id PK, FK
        TEXT skin_type PK
        INTEGER reviews
        REAL avg_rating
        INTEGER recommended_pct
    }
    friendships {
        INTEGER first_user PK, FK "always the smaller id"
        INTEGER second_user PK, FK
        INTEGER requested_by
        INTEGER accepted "0 or 1"
    }
    friend_messages {
        INTEGER id PK
        INTEGER first_user FK
        INTEGER second_user FK
        INTEGER sender_id
        TEXT body "1 to 1000 characters"
        INTEGER sent_at
        INTEGER shared_product_id FK
    }
    ingredient_sources {
        TEXT source_key PK
        TEXT citation
    }
    ingredient_rules {
        TEXT name PK
        TEXT aliases "JSON list of label names"
        TEXT role
        TEXT explanation
        TEXT source_key FK
        TEXT dry "good, caution or avoid"
        TEXT oily
        TEXT combination
        TEXT normal
        TEXT sensitive
    }

    users ||--o{ history : "opened"
    products ||--o{ history : "opened by"
    users ||--o{ favorites : "saved"
    products ||--o{ favorites : "saved by"
    users ||--o{ scan_history : "scanned"
    products ||--o{ scan_history : "scanned by"
    users |o--o{ products : "owns private scans"
    products ||--o{ community_ratings : "rated per skin type"
    users ||--o{ friendships : "first_user"
    users ||--o{ friendships : "second_user"
    friendships ||--o{ friend_messages : "chat of the pair"
    products |o--o{ friend_messages : "shared in chat"
    ingredient_sources ||--o{ ingredient_rules : "source of"
```

## 2. PostgreSQL on the server

### 2a. Accounts and community (`01_core.sql`)

```mermaid
erDiagram
    users {
        SERIAL id PK
        TEXT username UK "3 to 30 characters"
        TEXT email UK
        TEXT password_hash "bcrypt"
        TEXT skin_type "e.g. normal,sensitive"
        TIMESTAMPTZ created_at
    }
    friendships {
        INTEGER user_a PK, FK "always the smaller id"
        INTEGER user_b PK, FK
        INTEGER requested_by FK
        BOOLEAN accepted
        TIMESTAMPTZ created_at
    }
    messages {
        SERIAL id PK
        INTEGER sender_id FK
        INTEGER receiver_id FK
        TEXT body "1 to 1000 characters"
        TEXT product_key "product sent in the chat"
        TIMESTAMPTZ sent_at
    }
    reviews {
        INTEGER user_id PK, FK
        TEXT product_key PK "barcode, else search_text"
        SMALLINT rating "1 to 5"
        TEXT usage "using or used"
        TEXT body "max 1000 characters"
        TIMESTAMPTZ updated_at
    }

    users ||--o{ friendships : "user_a"
    users ||--o{ friendships : "user_b"
    users ||--o{ messages : "sends"
    users ||--o{ messages : "receives"
    users ||--o{ reviews : "writes"
```

### 2b. Ingredient knowledge (`02_ingredients.sql`, `03_knowledge.sql`)

```mermaid
erDiagram
    ingredients {
        INTEGER cosing_ref PK "number in CosIng"
        TEXT inci_name "name on the label"
        TEXT inn_name
        TEXT ph_eur_name
        TEXT cas_no
        TEXT ec_no
        TEXT description
        TEXT restriction "e.g. III/98, V/3"
        DATE updated_on
    }
    ingredient_functions {
        TEXT name PK "e.g. HUMECTANT"
    }
    ingredient_has_function {
        INTEGER cosing_ref PK, FK
        TEXT function_name PK, FK
    }
    eu_annexes {
        TEXT code PK "II, III, IV, V, VI"
        TEXT meaning
    }
    ingredient_annexes {
        INTEGER cosing_ref PK, FK
        TEXT annex_code PK, FK
        TEXT entry PK
    }
    skin_types {
        TEXT code PK "dry, oily, ..."
        TEXT label
    }
    knowledge_sources {
        TEXT code PK
        TEXT citation
    }
    ingredient_groups {
        SERIAL id PK
        TEXT name UK "e.g. Parabens"
        TEXT role
        TEXT why
        TEXT source_code FK
    }
    ingredient_group_members {
        INTEGER group_id PK, FK
        TEXT alias PK "label name"
        INTEGER cosing_ref FK "empty if not in CosIng"
    }
    group_skin_effects {
        INTEGER group_id PK, FK
        TEXT skin_type PK, FK
        TEXT effect "good, caution or avoid"
    }

    ingredients ||--o{ ingredient_has_function : "has"
    ingredient_functions ||--o{ ingredient_has_function : "of"
    ingredients ||--o{ ingredient_annexes : "listed in"
    eu_annexes ||--o{ ingredient_annexes : "lists"
    knowledge_sources |o--o{ ingredient_groups : "based on"
    ingredient_groups ||--o{ ingredient_group_members : "contains"
    ingredients |o--o{ ingredient_group_members : "matched to"
    ingredient_groups ||--o{ group_skin_effects : "affects"
    skin_types ||--o{ group_skin_effects : "affected"
```

## 3. Phone and server: what lives where

| Data | Phone (SQLite) | Server (PostgreSQL) |
|---|---|---|
| Accounts | copy of the logged-in user (`users`), matched by email | the real account, bcrypt password (`users`) |
| Products | full catalog + private scans (`products`) | (shared barcode catalog: planned) |
| Lists | `history`, `favorites`, `scan_history` | — |
| Friends and chat | `friendships`, `friend_messages` (local demo) | `friendships`, `messages` |
| Reviews | Sephora summary per skin type (`community_ratings`) | reviews written by users (`reviews`) |
| Ingredient advice | 52 rules (`ingredient_rules`, from `ingredients.json`) | the same 52 groups linked to 24,124 EU ingredients |

## 4. Ontology concept → table

| Ontology (`schema.ttl`) | PostgreSQL |
|---|---|
| class `Ingredient` | `ingredients` |
| class `Function`, property `hasFunction` | `ingredient_functions`, `ingredient_has_function` |
| class `Annex`, property `listedInAnnex` | `eu_annexes`, `ingredient_annexes` |
| class `IngredientGroup`, property `memberOf` | `ingredient_groups`, `ingredient_group_members` |
| properties `goodFor` / `cautionFor` / `avoidFor` | `group_skin_effects.effect` |
| class `SkinType` | `skin_types` |
| class `Source`, property `basedOn` | `knowledge_sources`, `ingredient_groups.source_code` |
| class `User`, property `hasSkinType` | `users`, `users.skin_type` |
| property `friendOf` (symmetric) | `friendships` |
| class `Review`, properties `wrote`, `aboutProduct` | `reviews` |
| inferred `notRecommendedFor`, `hasBenefitFor`, `shouldAvoid` | not stored: the reasoner computes them |
