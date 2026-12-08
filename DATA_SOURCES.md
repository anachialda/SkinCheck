# Data sources

## 1. Cosmetics datasets (assets/cosmetics.csv)
- Author: Abid Ali Awan (kingabzpro), Kaggle
- https://www.kaggle.com/datasets/kingabzpro/cosmetics-datasets
- License: GPL 2
- Used for: 1,438 products with ingredients and skin types declared by the brand

## 2. Sephora Products and Skincare Reviews (assets/sephora_products.csv, assets/community.csv)
- Author: Nady Inky (nadyinky), Kaggle
- https://www.kaggle.com/datasets/nadyinky/sephora-products-and-skincare-reviews
- License: CC BY 4.0
- Changes: only skincare products; ingredient lists joined into plain text; 1,094,411 reviews
  summarized per product and skin type (number of reviews, average rating, % recommended,
  at least 3 reviews). Done in our Kaggle notebook.

## 3. Ingredient knowledge base (assets/ingredients.json)
- Written by the SkinCheck team, based on: Regulation (EC) 1223/2009 and amendments
  (2016/1198, 2021/1902, 2023/1545), SCCS opinion on parabens, Paula's Choice Ingredient
  Dictionary, INCIDecoder, American Academy of Dermatology. Sources are listed per ingredient. The JSON file seeds the local SQLite ingredient rules and sources.

## 4. Open Beauty Facts
- Product name, brand, ingredient list, and available product photo for barcode lookups.
- https://world.openbeautyfacts.org/
- Imported products are saved locally. Ingredient lists entered manually remain associated with the local account.

SkinCheck gives general information, not medical advice.

## 5. EU cosmetic ingredient inventory, CosIng (server/data/cosing-inventory.csv)
- Source: European Commission, CosIng database, Ingredients/Fragrance Inventory (version of 15/02/2016),
  copy from the Open Beauty Facts repository: https://github.com/openfoodfacts/openbeautyfacts (folder cosing)
- © European Union. Reuse is authorised provided the source is acknowledged (Commission Decision 2011/833/EU).
- 24,124 ingredients with their functions (e.g. humectant, preservative) and EU annex restrictions,
  in the server tables ingredients / ingredient_functions / ingredient_has_function and the /ingredients route.
  Chosen instead of scraping ingredient websites: it is the official source and free to reuse.