package dev.omega24.geode.hud

/** The list of items that a recipe viewer such as REI puts beside the open menu. */
object RecipeViewer {
    /** Whether it stands at the right, where our right column would be. */
    var hasList: () -> Boolean = { false }

    /** Whether the item list or your favourites are at this point. */
    var isOnList: (Int, Int) -> Boolean = { _, _ -> false }
}
