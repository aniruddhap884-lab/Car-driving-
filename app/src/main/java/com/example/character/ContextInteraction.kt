package com.example.character

/**
 * Context-sensitive interaction targets detected dynamically near the playable character.
 */
sealed class ContextAction {
    abstract val label: String

    data object EnterVehicle : ContextAction() {
        override val label: String = "ENTER CAR"
    }

    data class EnterPlace(val placeId: String, val displayName: String) : ContextAction() {
        override val label: String = "ENTER $displayName"
    }

    data object ExitPlace : ContextAction() {
        override val label: String = "EXIT TO CITY"
    }

    data class ShopShelf(val placeId: String, val categoryTitle: String) : ContextAction() {
        override val label: String = "BROWSE $categoryTitle"
    }

    data object HomeBed : ContextAction() {
        override val label: String = "REST IN BED"
    }

    data object HomeWardrobe : ContextAction() {
        override val label: String = "WARDROBE"
    }

    data object HomeFridge : ContextAction() {
        override val label: String = "SNACK FRIDGE"
    }
}
