package dev.omega24.geode.game

import dev.omega24.geode.data.Recipe
import dev.omega24.geode.data.SkyItems

/** Hypixel's own page of a recipe, with the item chosen already, where you can craft it. */
object RecipePageOpener {
    /** Whether you want its button on the pages that show recipes. */
    var hasButton = true

    /** A forge, a shop or a person makes the others. */
    fun makes(recipe: Recipe) = hasButton && recipe.kind == Recipe.RecipeKind.CRAFTING && Boards.place.inSkyBlock

    fun makes(id: String) = SkyItems.catalog?.recipesFor(id)?.any(::makes) == true

    /** Only while you press something. */
    fun open(id: String) {
        Chats.send("/viewrecipe ${id.replace('-', ':')}")
    }
}
