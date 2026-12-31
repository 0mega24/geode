package dev.omega24.geode.data

/**
 * An item that a craft takes. [parts] are what the missing ones are made of; empty when nothing is missing. [coins] is
 * what the forge takes on top for all that has to be made.
 */
class Need(val id: String, val wanted: Long, val have: Long, val parts: List<Need>, val coins: Long = 0) {
    val missing get() = (wanted - have).coerceAtLeast(0)
}

/** Works out what you need for a craft, down to what cannot be crafted. [have] says how many you own of an id. */
class MissingIngredients(private val catalog: Catalog, private val have: (String) -> Long) {
    /** The way to make it, or null. Taking apart what is made of it, such as a block, is no way. */
    fun recipe(id: String) = catalog.recipesFor(id).firstOrNull { recipe ->
        val parts = inputs(recipe)
        (recipe.kind == Recipe.RecipeKind.CRAFTING || recipe.kind == Recipe.RecipeKind.FORGE) && parts.isNotEmpty() &&
            id !in parts && (made(recipe, id) <= parts.values.sum() || parts.keys.none { isMadeOf(it, id) })
    }

    private fun isMadeOf(id: String, part: String) =
        catalog.recipesFor(id).any { recipe -> recipe.inputs.any { it?.id == part } }

    private fun made(recipe: Recipe, id: String) = recipe.outputs.first { it.id == id }.count

    private fun coins(recipe: Recipe) = recipe.inputs
        .filterNotNull()
        .filter { it.id == Catalog.COINS }
        .sumOf { it.count }

    private fun inputs(recipe: Recipe) = recipe.inputs
        .filterNotNull()
        .filter { it.id != Catalog.COINS }
        .groupBy { it.id }
        .mapValues { (_, same) -> same.sumOf { it.count } }

    /**
     * For [amount] new ones; those that you have do not count. What one part uses is gone for the next, and what is over
     * of a craft that makes several is there for it.
     */
    fun plan(id: String, amount: Long): Need {
        val left = HashMap<String, Long>()

        fun need(id: String, wanted: Long, have: Long, above: Set<String>): Need {
            val count = wanted - have
            val recipe = recipe(id)?.takeIf { count > 0 && id !in above && above.size < DEEPEST }
                ?: return Need(id, wanted, have, emptyList())
            val made = made(recipe, id)
            val times = (count + made - 1) / made
            left.computeIfPresent(id) { _, more -> more + made * times - count }
            val parts = inputs(recipe).map { (part, each) ->
                val own = left.getOrPut(part) { have(part) }
                left[part] = (own - each * times).coerceAtLeast(0)
                need(part, each * times, own, above + id)
            }
            return Need(id, wanted, have, parts, coins(recipe) * times + parts.sumOf { it.coins })
        }
        return need(id, amount, 0, emptySet())
    }

    /** How many you can make now without making any part first. */
    fun most(id: String): Long {
        val recipe = recipe(id) ?: return 0
        return made(recipe, id) * inputs(recipe).minOf { (part, each) -> have(part) / each }
    }

    private companion object {
        /** As deep as the deepest drill; more would only be a mistake in the data. */
        const val DEEPEST = 12
    }
}
