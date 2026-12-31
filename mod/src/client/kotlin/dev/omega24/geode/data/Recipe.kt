package dev.omega24.geode.data

/** An item and how many of it. [note] stands in its tooltip, such as the chance of a drop. */
data class Amount(val id: String, val count: Long = 1, val note: String = "")

class Recipe(
    val kind: RecipeKind,
    /** For crafting always nine, row by row. */
    val inputs: List<Amount?>,
    val outputs: List<Amount>,
    val title: String = "",
    val note: String = "",
    /** Who sells or changes it. Looking at this one's uses also finds the recipe. */
    val by: String? = null,
) {
    enum class RecipeKind { CRAFTING, FORGE, SHOP, KAT, DROPS, STARS }
}
