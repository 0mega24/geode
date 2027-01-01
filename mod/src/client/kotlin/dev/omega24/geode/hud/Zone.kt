package dev.omega24.geode.hud

/** Fixed places on the screen. Parts in one zone stack and zones do not touch, so nothing can overlap. */
enum class Zone(val title: String) {
    /** Top to bottom in the top left corner, for things that come and go. There is room for three lines. */
    CORNER("top left corner"),

    /** Top to bottom at the left edge, below the corner. */
    LEFT("left column"),

    /** Bottom to top in the middle. */
    MIDDLE("middle, at the bottom"),

    /** Bottom to top at the right edge. */
    RIGHT("bottom right"),

    /** One line at the bottom left, under the chat. */
    LOW("bottom left"),

    /** Top to bottom at the right edge, down to what stands at the bottom right. */
    NOTES("right column"),

    /** Top to bottom in the middle, for boss bars. */
    TOP("top"),

    /** In the middle, well above the crosshair. */
    ALERT("middle"),

    /** One line over the full width, at the very bottom. */
    STRIP("bottom line"),

    /** Where the game has it, for what the game draws itself. */
    GAME("its place in the game"),

    /** The whole screen. While such a part shows, only it and the strip are drawn, unless it says otherwise. */
    OVER("whole screen"),
}
