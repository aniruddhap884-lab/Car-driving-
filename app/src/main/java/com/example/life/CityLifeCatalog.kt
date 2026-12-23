package com.example.life

import com.example.character.HumanMeshLibrary
import kotlin.math.PI

enum class PlaceType {
    GROCERY_STORE,
    CONVENIENCE_STORE,
    CLOTHING_STORE,
    ELECTRONICS_STORE,
    PLAYER_HOME
}

data class PlaceSpec(
    val id: String,
    val type: PlaceType,
    val displayName: String,
    val shortTag: String,
    val doorX: Float,
    val doorZ: Float,
    val facingYawRad: Float,
    val roomHalfW: Float,
    val roomHalfD: Float,
    val markerColorHex: Int,
    val shopkeeperStyle: Int = HumanMeshLibrary.OutfitStyle.STREET_APRON.ordinal,
    val shopkeeperShirtVariant: Int = 0
)

enum class ItemCategory(val label: String) {
    FOOD("FOOD"),
    DRINK("DRINK"),
    CLOTHING("OUTFIT"),
    ELECTRONICS("TECH")
}

data class ShopItemSpec(
    val id: String,
    val name: String,
    val description: String,
    val priceInr: Int,
    val category: ItemCategory,
    val placeId: String,
    val energyRestore: Float = 0f,
    val outfitStyleOrdinal: Int = HumanMeshLibrary.OutfitStyle.CASUAL_POLO.ordinal,
    val shirtColorVariant: Int = 1,
    val trouserColorVariant: Int = 0
)

data class InventoryEntry(
    val itemId: String,
    val quantity: Int
)

/**
 * Authoritative catalog of enterable Kolkata shops, the player's apartment home,
 * and purchasable items/outfits with Indian Rupee (₹) pricing.
 *
 * Every doorway sits cleanly on the 5m sandstone sidewalk outside its Central Kolkata
 * block wall (strictly clear of vehicle lanes and building AABB colliders).
 */
object CityLifeCatalog {

    const val PLACE_GROCERY = "grocery_banga"
    const val PLACE_CONVENIENCE = "convenience_corner"
    const val PLACE_CLOTHING = "clothing_vastra"
    const val PLACE_ELECTRONICS = "electronics_tech"
    const val PLACE_HOME = "home_apartment"

    val places: List<PlaceSpec> = listOf(
        PlaceSpec(
            id = PLACE_GROCERY,
            type = PlaceType.GROCERY_STORE,
            displayName = "BANGA FRESH",
            shortTag = "GROCER",
            doorX = 12.6f,
            doorZ = 52.0f,
            facingYawRad = (PI * 0.5).toFloat(), // Facing West onto Chowringhee
            roomHalfW = 6.2f,
            roomHalfD = 5.8f,
            markerColorHex = 0xFF34D399.toInt(),
            shopkeeperStyle = HumanMeshLibrary.OutfitStyle.STREET_APRON.ordinal,
            shopkeeperShirtVariant = 4
        ),
        PlaceSpec(
            id = PLACE_CONVENIENCE,
            type = PlaceType.CONVENIENCE_STORE,
            displayName = "CORNER MART",
            shortTag = "MART",
            doorX = 26.0f,
            doorZ = -11.6f,
            facingYawRad = PI.toFloat(), // Facing South onto Park Street
            roomHalfW = 5.6f,
            roomHalfD = 5.2f,
            markerColorHex = 0xFFFBBF24.toInt(),
            shopkeeperStyle = HumanMeshLibrary.OutfitStyle.STREET_APRON.ordinal,
            shopkeeperShirtVariant = 0
        ),
        PlaceSpec(
            id = PLACE_CLOTHING,
            type = PlaceType.CLOTHING_STORE,
            displayName = "PARK ST VASTRA",
            shortTag = "STYLE",
            doorX = 48.0f,
            doorZ = -11.6f,
            facingYawRad = PI.toFloat(), // Facing South onto Park Street
            roomHalfW = 6.6f,
            roomHalfD = 5.8f,
            markerColorHex = 0xFFC084FC.toInt(),
            shopkeeperStyle = HumanMeshLibrary.OutfitStyle.KOLKATA_KURTA.ordinal,
            shopkeeperShirtVariant = 5
        ),
        PlaceSpec(
            id = PLACE_ELECTRONICS,
            type = PlaceType.ELECTRONICS_STORE,
            displayName = "TECH PLAZA",
            shortTag = "TECH",
            doorX = 60.0f,
            doorZ = 11.6f,
            facingYawRad = 0f, // Facing North onto Park Street
            roomHalfW = 6.2f,
            roomHalfD = 5.6f,
            markerColorHex = 0xFF38BDF8.toInt(),
            shopkeeperStyle = HumanMeshLibrary.OutfitStyle.CITY_JACKET.ordinal,
            shopkeeperShirtVariant = 7
        ),
        PlaceSpec(
            id = PLACE_HOME,
            type = PlaceType.PLAYER_HOME,
            displayName = "MY HOME",
            shortTag = "HOME",
            doorX = -42.0f,
            doorZ = -11.6f,
            facingYawRad = PI.toFloat(), // Facing South onto Park Street
            roomHalfW = 6.4f,
            roomHalfD = 5.8f,
            markerColorHex = 0xFFFFB74D.toInt()
        )
    )

    val placeById: Map<String, PlaceSpec> = places.associateBy { it.id }

    const val DEFAULT_OUTFIT_ID = "outfit_sky_polo"

    val items: List<ShopItemSpec> = listOf(
        // --- Grocery Store ---
        ShopItemSpec(
            id = "groc_darjeeling_tea",
            name = "Darjeeling Tea",
            description = "Fragrant first-flush loose leaf pack.",
            priceInr = 120,
            category = ItemCategory.DRINK,
            placeId = PLACE_GROCERY,
            energyRestore = 25f
        ),
        ShopItemSpec(
            id = "groc_mangoes",
            name = "Mango Basket",
            description = "Sweet seasonal mangoes (+40 Energy).",
            priceInr = 240,
            category = ItemCategory.FOOD,
            placeId = PLACE_GROCERY,
            energyRestore = 40f
        ),
        ShopItemSpec(
            id = "groc_rasgulla",
            name = "Rasgulla Tin",
            description = "Soft syrupy Kolkata classic sweet.",
            priceInr = 180,
            category = ItemCategory.FOOD,
            placeId = PLACE_GROCERY,
            energyRestore = 35f
        ),
        ShopItemSpec(
            id = "groc_masala_oats",
            name = "Masala Oats",
            description = "Wholesome savory pantry jar.",
            priceInr = 150,
            category = ItemCategory.FOOD,
            placeId = PLACE_GROCERY,
            energyRestore = 30f
        ),

        // --- Convenience Store ---
        ShopItemSpec(
            id = "conv_kulhad_chai",
            name = "Kulhad Chai",
            description = "Hot spiced ginger tea in clay cup.",
            priceInr = 30,
            category = ItemCategory.DRINK,
            placeId = PLACE_CONVENIENCE,
            energyRestore = 18f
        ),
        ShopItemSpec(
            id = "conv_lime_soda",
            name = "Fresh Lime Soda",
            description = "Sparkling chilled street cooler.",
            priceInr = 45,
            category = ItemCategory.DRINK,
            placeId = PLACE_CONVENIENCE,
            energyRestore = 22f
        ),
        ShopItemSpec(
            id = "conv_kathi_roll",
            name = "Kathi Roll",
            description = "Warm flaky paratha wrap (+42 Energy).",
            priceInr = 95,
            category = ItemCategory.FOOD,
            placeId = PLACE_CONVENIENCE,
            energyRestore = 42f
        ),
        ShopItemSpec(
            id = "conv_biscuits",
            name = "Butter Biscuits",
            description = "Crisp tea-time snack pack.",
            priceInr = 40,
            category = ItemCategory.FOOD,
            placeId = PLACE_CONVENIENCE,
            energyRestore = 15f
        ),

        // --- Clothing Store (Wearable live on the 3D character!) ---
        ShopItemSpec(
            id = DEFAULT_OUTFIT_ID,
            name = "Sky Blue Polo",
            description = "Breathable daily Kolkata casual polo.",
            priceInr = 0,
            category = ItemCategory.CLOTHING,
            placeId = PLACE_CLOTHING,
            outfitStyleOrdinal = HumanMeshLibrary.OutfitStyle.CASUAL_POLO.ordinal,
            shirtColorVariant = 1,
            trouserColorVariant = 0
        ),
        ShopItemSpec(
            id = "outfit_saffron_kurta",
            name = "Festive Kurta",
            description = "Warm saffron kurta with cream chinos.",
            priceInr = 650,
            category = ItemCategory.CLOTHING,
            placeId = PLACE_CLOTHING,
            outfitStyleOrdinal = HumanMeshLibrary.OutfitStyle.KOLKATA_KURTA.ordinal,
            shirtColorVariant = 0,
            trouserColorVariant = 2
        ),
        ShopItemSpec(
            id = "outfit_navy_jacket",
            name = "Park St Jacket",
            description = "Tailored navy city jacket & charcoal pants.",
            priceInr = 1200,
            category = ItemCategory.CLOTHING,
            placeId = PLACE_CLOTHING,
            outfitStyleOrdinal = HumanMeshLibrary.OutfitStyle.CITY_JACKET.ordinal,
            shirtColorVariant = 7,
            trouserColorVariant = 1
        ),
        ShopItemSpec(
            id = "outfit_mint_polo",
            name = "Mint Linen Polo",
            description = "Light pastel mint polo with denim jeans.",
            priceInr = 450,
            category = ItemCategory.CLOTHING,
            placeId = PLACE_CLOTHING,
            outfitStyleOrdinal = HumanMeshLibrary.OutfitStyle.CASUAL_POLO.ordinal,
            shirtColorVariant = 4,
            trouserColorVariant = 0
        ),
        ShopItemSpec(
            id = "outfit_cream_panjabi",
            name = "Heritage Panjabi",
            description = "Crisp cream festive kurta & graphite trousers.",
            priceInr = 950,
            category = ItemCategory.CLOTHING,
            placeId = PLACE_CLOTHING,
            outfitStyleOrdinal = HumanMeshLibrary.OutfitStyle.KOLKATA_KURTA.ordinal,
            shirtColorVariant = 3,
            trouserColorVariant = 3
        ),
        ShopItemSpec(
            id = "outfit_terracotta_jacket",
            name = "Sunset Jacket",
            description = "Warm terracotta street jacket & khaki chinos.",
            priceInr = 1100,
            category = ItemCategory.CLOTHING,
            placeId = PLACE_CLOTHING,
            outfitStyleOrdinal = HumanMeshLibrary.OutfitStyle.CITY_JACKET.ordinal,
            shirtColorVariant = 2,
            trouserColorVariant = 2
        ),

        // --- Electronics Store ---
        ShopItemSpec(
            id = "tech_earbuds",
            name = "Studio Earbuds",
            description = "Wireless earbuds for city walks.",
            priceInr = 1299,
            category = ItemCategory.ELECTRONICS,
            placeId = PLACE_ELECTRONICS
        ),
        ShopItemSpec(
            id = "tech_powerbank",
            name = "Power Bank 20K",
            description = "Slim fast-charging travel battery.",
            priceInr = 899,
            category = ItemCategory.ELECTRONICS,
            placeId = PLACE_ELECTRONICS
        ),
        ShopItemSpec(
            id = "tech_smartband",
            name = "Active Band",
            description = "Water-resistant step & pulse tracker.",
            priceInr = 1499,
            category = ItemCategory.ELECTRONICS,
            placeId = PLACE_ELECTRONICS
        ),
        ShopItemSpec(
            id = "tech_speaker",
            name = "Mini Boombox",
            description = "Compact warm bass Bluetooth speaker.",
            priceInr = 1599,
            category = ItemCategory.ELECTRONICS,
            placeId = PLACE_ELECTRONICS
        )
    )

    val itemById: Map<String, ShopItemSpec> = items.associateBy { it.id }

    fun itemsForPlace(placeId: String): List<ShopItemSpec> = items.filter { it.placeId == placeId }

    fun allOutfits(): List<ShopItemSpec> = items.filter { it.category == ItemCategory.CLOTHING }
}
