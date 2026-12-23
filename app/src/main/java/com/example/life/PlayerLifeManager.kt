package com.example.life

import com.example.character.PlayerCharacterState
import org.json.JSONArray
import org.json.JSONObject

sealed class PurchaseResult {
    data class Success(val item: ShopItemSpec) : PurchaseResult()
    data class InsufficientFunds(val needed: Int) : PurchaseResult()
    data class AlreadyOwned(val item: ShopItemSpec) : PurchaseResult()
    data object UnknownItem : PurchaseResult()
}

/**
 * Offline city-life state manager tracking player wallet (₹), stamina energy (0..100),
 * stacked item inventory, owned outfits, and currently equipped outfit.
 * Serializes cleanly with built-in org.json (zero extra dependencies).
 */
class PlayerLifeManager {
    var moneyInr: Int = STARTING_MONEY_INR
        private set

    var energy: Float = MAX_ENERGY
        private set

    var equippedOutfitId: String = CityLifeCatalog.DEFAULT_OUTFIT_ID
        private set

    private val inventoryMap = linkedMapOf<String, Int>()
    private val ownedOutfits = linkedSetOf(CityLifeCatalog.DEFAULT_OUTFIT_ID)

    fun inventorySnapshot(): Map<String, Int> = inventoryMap.toMap()

    fun ownedOutfitIdsSnapshot(): Set<String> = ownedOutfits.toSet()

    fun quantityOf(itemId: String): Int = inventoryMap[itemId] ?: 0

    fun isOutfitOwned(outfitId: String): Boolean = ownedOutfits.contains(outfitId)

    /** Soft gentle sprint drain; never locks or freezes the player at 0 energy. */
    fun drainEnergyForSprint(dt: Float) {
        if (dt <= 0f) return
        energy = (energy - SPRINT_DRAIN_PER_SEC * dt).coerceIn(0f, MAX_ENERGY)
    }

    fun restoreEnergy(amount: Float) {
        if (amount <= 0f) return
        energy = (energy + amount).coerceIn(0f, MAX_ENERGY)
    }

    fun restAtHome() {
        energy = MAX_ENERGY
    }

    fun snackFromFridge() {
        restoreEnergy(FRIDGE_SNACK_ENERGY)
    }

    fun buyItem(itemId: String): PurchaseResult {
        val item = CityLifeCatalog.itemById[itemId] ?: return PurchaseResult.UnknownItem
        if (item.category == ItemCategory.CLOTHING && ownedOutfits.contains(item.id)) {
            return PurchaseResult.AlreadyOwned(item)
        }
        if (moneyInr < item.priceInr) {
            return PurchaseResult.InsufficientFunds(item.priceInr - moneyInr)
        }
        moneyInr -= item.priceInr
        if (item.category == ItemCategory.CLOTHING) {
            ownedOutfits.add(item.id)
            equippedOutfitId = item.id
        } else {
            val prev = inventoryMap[item.id] ?: 0
            inventoryMap[item.id] = prev + 1
        }
        return PurchaseResult.Success(item)
    }

    /** Consumes 1 food/drink item and restores its energy value. Returns null if unavailable or non-consumable. */
    fun useItem(itemId: String): ShopItemSpec? {
        val item = CityLifeCatalog.itemById[itemId] ?: return null
        if (item.energyRestore <= 0f) return null
        val count = inventoryMap[itemId] ?: 0
        if (count <= 0) return null
        if (count == 1) {
            inventoryMap.remove(itemId)
        } else {
            inventoryMap[itemId] = count - 1
        }
        restoreEnergy(item.energyRestore)
        return item
    }

    /** Switches equipped outfit if owned. Returns the outfit spec on success. */
    fun equipOutfit(outfitId: String): ShopItemSpec? {
        if (!ownedOutfits.contains(outfitId)) return null
        val item = CityLifeCatalog.itemById[outfitId] ?: return null
        if (item.category != ItemCategory.CLOTHING) return null
        equippedOutfitId = outfitId
        return item
    }

    fun applyEquippedOutfit(character: PlayerCharacterState) {
        val spec = CityLifeCatalog.itemById[equippedOutfitId]
            ?: CityLifeCatalog.itemById[CityLifeCatalog.DEFAULT_OUTFIT_ID]
            ?: return
        character.styleVariant = spec.outfitStyleOrdinal
        character.shirtColorVariant = spec.shirtColorVariant
        character.trouserColorVariant = spec.trouserColorVariant
    }

    fun resetToDefault() {
        moneyInr = STARTING_MONEY_INR
        energy = MAX_ENERGY
        inventoryMap.clear()
        ownedOutfits.clear()
        ownedOutfits.add(CityLifeCatalog.DEFAULT_OUTFIT_ID)
        equippedOutfitId = CityLifeCatalog.DEFAULT_OUTFIT_ID
    }

    fun toJson(): String {
        val root = JSONObject()
        root.put(KEY_MONEY, moneyInr)
        root.put(KEY_ENERGY, energy.toDouble())
        root.put(KEY_EQUIPPED, equippedOutfitId)

        val invObj = JSONObject()
        for ((k, v) in inventoryMap) {
            if (v > 0) invObj.put(k, v)
        }
        root.put(KEY_INVENTORY, invObj)

        val outfitsArr = JSONArray()
        for (id in ownedOutfits) {
            outfitsArr.put(id)
        }
        root.put(KEY_OWNED_OUTFITS, outfitsArr)
        return root.toString()
    }

    fun loadFromJson(raw: String) {
        if (raw.isBlank()) return
        runCatching {
            val root = JSONObject(raw)
            if (root.has(KEY_MONEY)) {
                moneyInr = root.optInt(KEY_MONEY, STARTING_MONEY_INR).coerceAtLeast(0)
            }
            if (root.has(KEY_ENERGY)) {
                energy = root.optDouble(KEY_ENERGY, MAX_ENERGY.toDouble()).toFloat().coerceIn(0f, MAX_ENERGY)
            }
            inventoryMap.clear()
            val invObj = root.optJSONObject(KEY_INVENTORY)
            if (invObj != null) {
                val keys = invObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val qty = invObj.optInt(key, 0)
                    if (qty > 0 && CityLifeCatalog.itemById.containsKey(key)) {
                        inventoryMap[key] = qty
                    }
                }
            }
            ownedOutfits.clear()
            ownedOutfits.add(CityLifeCatalog.DEFAULT_OUTFIT_ID)
            val outfitsArr = root.optJSONArray(KEY_OWNED_OUTFITS)
            if (outfitsArr != null) {
                for (i in 0 until outfitsArr.length()) {
                    val id = outfitsArr.optString(i)
                    val spec = CityLifeCatalog.itemById[id]
                    if (spec != null && spec.category == ItemCategory.CLOTHING) {
                        ownedOutfits.add(id)
                    }
                }
            }
            val savedEquip = root.optString(KEY_EQUIPPED, CityLifeCatalog.DEFAULT_OUTFIT_ID)
            equippedOutfitId = if (ownedOutfits.contains(savedEquip)) {
                savedEquip
            } else {
                CityLifeCatalog.DEFAULT_OUTFIT_ID
            }
        }
    }

    companion object {
        const val STARTING_MONEY_INR = 2500
        const val MAX_ENERGY = 100f
        const val SPRINT_DRAIN_PER_SEC = 1.8f
        const val FRIDGE_SNACK_ENERGY = 35f

        private const val KEY_MONEY = "moneyInr"
        private const val KEY_ENERGY = "energy"
        private const val KEY_EQUIPPED = "equippedOutfitId"
        private const val KEY_INVENTORY = "inventory"
        private const val KEY_OWNED_OUTFITS = "ownedOutfitIds"
    }
}
